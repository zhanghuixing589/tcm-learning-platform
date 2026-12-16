"""Manage only this project's two Redis services. Never print credentials."""
import argparse
import hashlib
import json
import re
import secrets
import socket
import subprocess
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ENV = ROOT / 'runtime/index-redis.env'
DIRECTORY = ROOT / 'runtime/index-redis'
SERVICES = ['qa-redis-cache', 'qa-redis-streams']


def configuration():
    values = {}
    if ENV.exists():
        values = dict(line.split('=', 1) for line in ENV.read_text(encoding='utf-8-sig').splitlines()
                      if '=' in line and not line.startswith('#'))
    defaults = {'AI_INDEX_NAMESPACE': 'tcm-rag', 'INDEX_REDIS_CACHE_ENABLED': 'true',
                'INDEX_REDIS_STREAMS_ENABLED': 'true'}
    for role, port in [('CACHE', 16379), ('STREAMS', 16380)]:
        defaults.update({f'INDEX_REDIS_{role}_HOST': '127.0.0.1', f'INDEX_REDIS_{role}_PORT': str(port),
                         f'INDEX_REDIS_{role}_USERNAME': 'index_' + role.lower(),
                         f'INDEX_REDIS_{role}_PASSWORD': secrets.token_hex(32),
                         f'INDEX_REDIS_{role}_SSL': 'false',
                         f'INDEX_REDIS_{role}_PROBE_PASSWORD': secrets.token_hex(32)})
    for key, value in defaults.items():
        if key not in values:
            values[key] = value
    if not re.fullmatch('[A-Za-z0-9_-]{1,64}', values['AI_INDEX_NAMESPACE']):
        raise ValueError('Invalid namespace')
    for role, port in [('CACHE', 16379), ('STREAMS', 16380)]:
        if values[f'INDEX_REDIS_{role}_HOST'] != '127.0.0.1' or values[f'INDEX_REDIS_{role}_PORT'] != str(port):
            raise ValueError('Local helper requires documented loopback ports')
        if (not re.fullmatch('[A-Za-z0-9_-]{1,64}', values[f'INDEX_REDIS_{role}_USERNAME'])
                or values[f'INDEX_REDIS_{role}_USERNAME'] in ('default', 'index_probe')):
            raise ValueError('Invalid username')
        if values[f'INDEX_REDIS_{role}_SSL'] != 'false':
            raise ValueError('Local helper does not configure TLS')
        for suffix in ('PASSWORD', 'PROBE_PASSWORD'):
            if len(values[f'INDEX_REDIS_{role}_{suffix}']) < 32:
                raise ValueError('Credential too short')
    return values


def provision(values):
    DIRECTORY.mkdir(parents=True, exist_ok=True)
    ENV.write_text(''.join(k + '=' + v + '\n' for k, v in values.items()), encoding='utf-8')
    namespace = values['AI_INDEX_NAMESPACE']
    for role in ('CACHE', 'STREAMS'):
        digest = hashlib.sha256(values[f'INDEX_REDIS_{role}_PASSWORD'].encode()).hexdigest()
        probe = hashlib.sha256(values[f'INDEX_REDIS_{role}_PROBE_PASSWORD'].encode()).hexdigest()
        commands = ('+get +set +del +expire +ttl +pttl' if role == 'CACHE' else
                    '+del +xadd +xreadgroup +xack +xpending +xautoclaim +xclaim +xgroup +xinfo +xlen +xrange +xtrim +eval +evalsha +script|load +time')
        scope = 'cache' if role == 'CACHE' else 'stream'
        acl = ('user default off\n'
               f'user {values[f"INDEX_REDIS_{role}_USERNAME"]} on #{digest} ~q1:{namespace}:{scope}:* '
               f'+ping +hello +client|setname +client|setinfo {commands}\n'
               f'user index_probe on #{probe} +ping +hello +info +config|get +client|setname +client|setinfo\n')
        (DIRECTORY / (role.lower() + '.acl')).write_text(acl, encoding='utf-8')


def command(*arguments):
    return subprocess.run(['docker', 'compose', '-p', 'tcm-learning-platform', '-f',
                           str(ROOT / 'infra/compose.infra.yml'), '--profile', 'qa-redis', *arguments],
                          cwd=ROOT, capture_output=True, text=True)


def redis_command(values, role, *arguments, probe=False):
    """Small RESP2 probe; credentials only cross the loopback socket, never argv."""
    with socket.create_connection(('127.0.0.1', int(values[f'INDEX_REDIS_{role}_PORT'])), timeout=2) as sock, sock.makefile('rb') as stream:
        def receive():
            prefix = stream.read(1); line = stream.readline().rstrip(b'\r\n')
            if prefix == b'-': raise RuntimeError('Redis command rejected')
            if prefix == b'+': return line.decode()
            if prefix == b':': return int(line)
            if prefix == b'$':
                n = int(line)
                if n == -1: return None
                if n < 0 or n > 1024 * 1024: raise ValueError('Probe response limit')
                data = stream.read(n); stream.read(2); return data.decode()
            if prefix == b'*': return [receive() for _ in range(int(line))]
            raise ValueError('Unexpected Redis response')
        def send(*parts):
            chunks = [str(p).encode() for p in parts]
            sock.sendall(b'*' + str(len(chunks)).encode() + b'\r\n' + b''.join(
                b'$' + str(len(x)).encode() + b'\r\n' + x + b'\r\n' for x in chunks))
            return receive()
        send('AUTH', 'index_probe' if probe else values[f'INDEX_REDIS_{role}_USERNAME'],
             values[f'INDEX_REDIS_{role}_PROBE_PASSWORD' if probe else f'INDEX_REDIS_{role}_PASSWORD'])
        return send(*arguments)


def main():
    parser = argparse.ArgumentParser(); parser.add_argument('action', choices=['start', 'status', 'stop'])
    action = parser.parse_args().action
    if action == 'stop':
        if command('stop', *SERVICES).returncode: raise RuntimeError('Stop failed')
        print('Redis services stopped; persistent volume retained'); return
    values = configuration()
    if action == 'start':
        provision(values)
        if command('up', '-d', '--no-deps', *SERVICES).returncode: raise RuntimeError('Redis startup failed; inspect Docker service state')
    deadline = time.monotonic() + (45 if action == 'start' else 2)
    while True:
        try:
            result = {role.lower(): redis_command(values, role, 'PING') for role in ('CACHE', 'STREAMS')}
            print(json.dumps(result)); return
        except (OSError, RuntimeError, ValueError):
            if time.monotonic() >= deadline: raise RuntimeError('Redis authentication/readiness failed') from None
            time.sleep(.5)


if __name__ == '__main__':
    try: main()
    except Exception as error:
        print('Redis helper failed:', type(error).__name__)
        raise SystemExit(1)
