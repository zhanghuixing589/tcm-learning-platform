"""Run existing test entry points with a disposable, restricted MySQL identity."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import uuid
from dev_mysql import sql

ROOT = Path(__file__).resolve().parents[1]


def owned_schema(value):
    if not re.fullmatch(r'qa_q0_[a-f0-9]{32}', value):
        raise ValueError('Refusing non-owned QA schema')
    return value


def schema_absent(binary, state, schema):
    """A client timeout can outlive a completed DROP. Only an explicit zero is proof."""
    name = owned_schema(schema)
    try:
        return sql(binary, state, f"SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name='{name}'") == "0"
    except Exception:
        return False


def validate_state(runtime, state):
    runtime = Path(runtime).resolve(strict=True)
    scratch = Path(state['scratch']).resolve(strict=True)
    if runtime not in scratch.parents or not 1024 <= int(state['port']) <= 65535:
        raise ValueError('MySQL instance must belong to this workspace runtime')


def child_environment(original, port, schema, user, password):
    owned_schema(schema)
    if original.get('SPRING_APPLICATION_JSON'):
        raise ValueError('Remove SPRING_APPLICATION_JSON overrides before isolated tests')
    if any(original.get(k) for k in ('SPRING_FLYWAY_URL','SPRING_FLYWAY_USER','SPRING_FLYWAY_PASSWORD')):
        raise ValueError('Flyway must follow the isolated application/test datasource')
    for key in ('JAVA_TOOL_OPTIONS','_JAVA_OPTIONS','JDK_JAVA_OPTIONS','MAVEN_OPTS','MAVEN_ARGS'):
        value=original.get(key,'').lower()
        if any(x in value for x in ('spring.datasource','spring.flyway','spring.config','spring.application.json')):
            raise ValueError('Remove Java database/configuration overrides before isolated tests')
    env = dict(original)
    env.update(SPRING_DATASOURCE_URL=f'jdbc:mysql://127.0.0.1:{port}/{schema}?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8',
               SPRING_DATASOURCE_USERNAME=user, SPRING_DATASOURCE_PASSWORD=password,
               TCM_QA_TEST_SCHEMA=schema, PYTHONIOENCODING='utf-8')
    # Spring caches contexts (and their pools) across classes. Bound only this test process;
    # never raise the shared server's max_connections or change the running application.
    env['JAVA_TOOL_OPTIONS']=(env.get('JAVA_TOOL_OPTIONS','')+' -Dspring.test.context.cache.maxSize=4').strip()
    return env


def main_fingerprint(binary, state):
    """One read-only snapshot. Missing output must never be hashed as an empty table."""
    tables = sql(binary, state, "SELECT table_name FROM information_schema.tables WHERE table_schema='tcm_stage_one' ORDER BY table_name").splitlines()
    if not tables or len(set(tables)) != len(tables) or not all(re.fullmatch(r'[A-Za-z0-9_]+', t) for t in tables):
        raise ValueError('Invalid main schema inventory')
    marker = secrets.token_hex(32)
    commands = ['START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY;']
    for table in tables:
        commands.append(f"SELECT CONCAT('{marker}',COUNT(*),'{marker}') FROM tcm_stage_one.`{table}`;")
        commands.append(f"SELECT * FROM tcm_stage_one.`{table}`;")
    commands.append("COMMIT;")
    # BLOBs and binary digests are not UTF-8. Let mysql encode only binary
    # columns losslessly before decoding its batch output as text.
    parts = sql(binary, state, ''.join(commands), binary_as_hex=True).split(marker)
    if len(parts) != 1 + len(tables)*2 or parts[0]:
        raise RuntimeError('Incomplete main fingerprint')
    digests = []
    for i, table in enumerate(tables):
        count, body = parts[2*i+1:2*i+3]
        # Only the batch line terminator separates records. Unicode separators
        # inside ordinary text (e.g. U+2028) belong to the original field.
        data = body.replace('\r\n', '\n').strip('\n')
        rows = data.split('\n') if data else []
        if not count.isdecimal() or len(rows) != int(count):
            raise RuntimeError('Inconsistent main fingerprint row count')
        # Preserve the historical sorted-row SHA algorithm. Never persist source data.
        digests.append((table, hashlib.sha256('\n'.join(sorted(rows)).encode()).hexdigest()))
    return hashlib.sha256(json.dumps(digests).encode()).hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--test-pattern')
    parser.add_argument('--changed', action='store_true')
    parser.add_argument('--shell', default='pwsh')
    parser.add_argument('--python')
    args = parser.parse_args()
    if bool(args.test_pattern) == args.changed:
        parser.error('Specify exactly one of --test-pattern or --changed')
    state = json.loads((ROOT/'runtime/dev-mysql.json').read_text(encoding='utf-8-sig'))
    validate_state(ROOT/'runtime', state)
    binary = Path(r'D:\develop\mysql8.0\bin')
    def fingerprint():
        # A transient local client read may omit a row set. Never compare partial results.
        previous = None
        for _ in range(4):
            try:
                current = main_fingerprint(binary, state)
            except (RuntimeError, subprocess.TimeoutExpired):
                print('QA fingerprint read incomplete; repeating read-only snapshot', file=sys.stderr)
                previous = None
                continue
            if previous == current:
                return current
            previous = current
        raise RuntimeError('No stable main fingerprint')
    before = fingerprint()
    schema = owned_schema('qa_q0_'+uuid.uuid4().hex)
    user = 'qa_'+uuid.uuid4().hex[:24]
    password = secrets.token_hex(24)
    env = child_environment(os.environ, state['port'], schema, user, password)
    created = False
    result = 1
    try:
        sql(binary, state, f"CREATE DATABASE `{schema}` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;")
        created = True
        sql(binary, state, f"CREATE USER '{user}'@'127.0.0.1' IDENTIFIED BY '{password}'; GRANT ALL ON `{schema}`.* TO '{user}'@'127.0.0.1';")
        # Validate restricted identity against the real server before Spring/Flyway can run.
        check = subprocess.run([str(binary/'mysql.exe'), '--no-defaults', '--protocol=TCP', '--host=127.0.0.1', f"--port={state['port']}", f'--user={user}', f'--database={schema}', '--batch', '--skip-column-names'],
            input='SELECT DATABASE();', text=True, capture_output=True, env={**os.environ, 'MYSQL_PWD': password}, timeout=15)
        if check.returncode or check.stdout.strip() != schema: raise RuntimeError('Restricted QA identity verification failed')
        forbidden = subprocess.run([str(binary/'mysql.exe'), '--no-defaults', '--protocol=TCP', '--host=127.0.0.1', f"--port={state['port']}", f'--user={user}', '--batch'],
            input='SELECT COUNT(*) FROM tcm_stage_one.sys_users;', text=True, capture_output=True, env={**os.environ,'MYSQL_PWD':password},timeout=15)
        if forbidden.returncode==0:raise RuntimeError('QA identity can access the main schema')
        entry = 'test-changed.ps1' if args.changed else 'test-backend.ps1'
        command = [args.shell, '-NoProfile', '-File', str(ROOT/'scripts'/entry)]
        if args.test_pattern: command += ['-TestPattern', args.test_pattern]
        if args.changed and args.python:command += ['-Python',str(Path(args.python).resolve())]
        print(f'Isolated QA schema: {schema}', flush=True)
        result = subprocess.run(command, cwd=ROOT, env=env).returncode
    finally:
        cleanup_failed = []
        if created:
            for label,statement in [('schema',f"DROP DATABASE `{owned_schema(schema)}`"),('user',f"DROP USER IF EXISTS '{user}'@'127.0.0.1'")]:
                try: sql(binary,state,statement)
                except Exception:
                    if label != 'schema' or not schema_absent(binary, state, schema):
                        cleanup_failed.append(label)
        after = fingerprint()
        evidence = ROOT/'runtime/qa-q0'; evidence.mkdir(exist_ok=True)
        (evidence/f'{schema}-isolation.json').write_text(json.dumps({'schema':schema,'mainBefore':before,'mainAfter':after,'mainUnchanged':before==after,'exitCode':result,'cleaned':created and not cleanup_failed,'cleanupFailed':cleanup_failed}, indent=2))
        if cleanup_failed: raise RuntimeError('QA cleanup incomplete; see isolation evidence')
        if before != after: raise RuntimeError('Main database changed during tests; inspect concurrent writers')
    return result


if __name__ == '__main__':
    try: sys.exit(main())
    except Exception as error:
        # SQL failures can contain credentials in statements; never echo exception contents.
        reason = str(error) if str(error) in ('No stable main fingerprint','QA cleanup incomplete; see isolation evidence',
            'Main database changed during tests; inspect concurrent writers','Restricted QA identity verification failed',
            'QA identity can access the main schema') else type(error).__name__
        print(f'QA isolation failed: {reason}', file=sys.stderr)
        sys.exit(1)
