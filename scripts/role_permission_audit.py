"""Read-only P6 inventory for this checkout's isolated MySQL. No apply/rollback mode."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re

ROOT=Path(__file__).resolve().parents[1]
SCHEMA='tcm_stage_one'
TABLES=tuple('''sys_users sys_roles sys_permissions sys_user_roles sys_role_permissions
professional_domains professional_authorizations auth_refresh_tokens
file_objects file_upload_grants source_documents document_parse_runs document_segments
source_reading_editions source_reading_units source_reading_blocks source_reading_toc_nodes
source_reading_assets source_reading_progress source_reading_excerpts source_rights_events
source_confirmation_requests content_resources content_revisions revision_evidence review_tasks
review_events knowledge_revision_proposals knowledge_proposal_evidence science_resources
science_revisions science_revision_processing science_reading_progress file_processing_products
file_risk_impacts science_publication_events science_cases science_professional_opinions
sys_audit_logs user_notifications flyway_schema_history'''.split())


def table_snapshot(columns,primary_key,entries):
    if not columns or len(set(columns))!=len(columns) or not primary_key or not set(primary_key)<=set(columns):
        raise ValueError('Invalid column or primary-key metadata')
    rows={}
    for key,value in entries:
        if not isinstance(key,str) or not isinstance(value,str) or not re.fullmatch('[a-f0-9]{64}',key) or not re.fullmatch('[a-f0-9]{64}',value):
            raise ValueError('Expected opaque SHA256 row fingerprints')
        if key in rows:raise ValueError('Duplicate primary-key fingerprint')
        rows[key]=value
    rows=dict(sorted(rows.items()))
    payload={'columns':list(columns),'primaryKey':list(primary_key),'rows':rows}
    fingerprint=hashlib.sha256(json.dumps(payload,sort_keys=True,separators=(',',':')).encode()).hexdigest()
    return {**payload,'count':len(rows),'sha256':fingerprint}


def validate_snapshot(snapshot):
    if snapshot.get('formatVersion')!=1 or not isinstance(snapshot.get('tables'),dict):
        raise ValueError('Unsupported audit snapshot')
    for table in snapshot['tables'].values():
        rebuilt=table_snapshot(table['columns'],table['primaryKey'],table['rows'].items())
        if rebuilt!=table:raise ValueError('Snapshot count or digest does not match its rows')


def compare_snapshots(before,after,required_tables=None):
    validate_snapshot(before);validate_snapshot(after)
    if required_tables is not None and (set(before['tables'])!=set(required_tables) or set(after['tables'])!=set(required_tables)):
        raise ValueError('Required P6 table coverage is incomplete')
    changes={}
    for name in sorted(set(before['tables'])|set(after['tables'])):
        old=before['tables'].get(name);new=after['tables'].get(name)
        if old==new:continue
        a=old['rows'] if old else {};b=new['rows'] if new else {}
        changes[name]={'beforeCount':len(a),'afterCount':len(b),
                       'added':len(b.keys()-a.keys()),'removed':len(a.keys()-b.keys()),
                       'changed':sum(a[key]!=b[key] for key in a.keys()&b.keys()),
                       'schemaChanged':old is None or new is None or old['columns']!=new['columns'] or old['primaryKey']!=new['primaryKey']}
    schema_changed=before.get('schema')!=after.get('schema')
    return {'equal':not changes and not schema_changed,'schemaChanged':schema_changed,'changes':changes}


def evidence_path(path,root=ROOT):
    path=Path(path)
    target=(path if path.is_absolute() else root/path).resolve()
    if (root/'runtime').resolve() not in target.parents:raise ValueError('Audit evidence must stay under this checkout runtime')
    return target


def save_report(path,value):
    path.parent.mkdir(parents=True,exist_ok=True)
    with path.open('x',encoding='utf-8') as output:json.dump(value,output,ensure_ascii=False,indent=2)


def identifier(value):
    if not re.fullmatch('[a-z_][a-z0-9_]*',value):raise ValueError('Unexpected database identifier')
    return '`'+value+'`'


def capture_snapshot():
    from dev_mysql import sql
    state=json.loads((ROOT/'runtime/dev-mysql.json').read_text(encoding='utf-8-sig'))
    if (ROOT/'runtime').resolve() not in Path(state['scratch']).resolve().parents:
        raise ValueError('MySQL must belong to this checkout runtime')
    binary=Path('D:/develop/mysql8.0/bin')
    names=','.join("'"+name+"'" for name in TABLES)
    metadata=sql(binary,state,"SELECT JSON_OBJECT('table',TABLE_NAME,'column',COLUMN_NAME,'pk',COLUMN_KEY='PRI','binary',DATA_TYPE IN ('binary','varbinary','bit','blob','tinyblob','mediumblob','longblob')) FROM information_schema.columns WHERE table_schema='"+SCHEMA+"' AND table_name IN ("+names+") ORDER BY TABLE_NAME,ORDINAL_POSITION")
    columns={name:[] for name in TABLES};keys={name:[] for name in TABLES}
    expressions={name:{} for name in TABLES}
    for line in metadata.splitlines():
        row=json.loads(line);columns[row['table']].append(row['column'])
        column=identifier(row['column']);expressions[row['table']][row['column']]='HEX('+column+')' if row['binary'] else column
        if row['pk']:keys[row['table']].append(row['column'])
    if any(not columns[name] or not keys[name] for name in TABLES):raise ValueError('Required P6 table or primary key is missing')
    statements=["USE "+identifier(SCHEMA),"SET time_zone = '+00:00'","SET TRANSACTION ISOLATION LEVEL REPEATABLE READ","START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY"]
    for name in TABLES:
        key='JSON_ARRAY('+','.join(expressions[name][column] for column in keys[name])+')'
        body='JSON_ARRAY('+','.join(expressions[name][column] for column in columns[name])+')'
        # MySQL returns only fingerprints. Tokens, passwords and private bodies never leave the DB.
        statements.append("SELECT JSON_OBJECT('t','"+name+"','k',SHA2(CAST("+key+" AS CHAR),256),'h',SHA2(CAST("+body+" AS CHAR),256)) FROM "+identifier(name))
    statements.append('COMMIT')
    rows={name:[] for name in TABLES}
    for line in sql(binary,state,';\n'.join(statements)+';').splitlines():
        row=json.loads(line);rows[row['t']].append((row['k'],row['h']))
    return {'formatVersion':1,'schema':SCHEMA,'capturedAtUtc':datetime.now(timezone.utc).isoformat(),
            'scope':'All rows of the listed P6 tables in this checkout isolated MySQL; key and content fingerprints only.',
            'tables':{name:table_snapshot(columns[name],keys[name],rows[name]) for name in TABLES}}


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    sub=parser.add_subparsers(dest='command',required=True)
    snap=sub.add_parser('snapshot');snap.add_argument('--output',required=True)
    compare=sub.add_parser('compare');compare.add_argument('--before',required=True);compare.add_argument('--after',required=True);compare.add_argument('--output',required=True)
    args=parser.parse_args()
    target=evidence_path(args.output)
    if target.exists():raise FileExistsError('Refusing to overwrite existing audit evidence')
    if args.command=='snapshot':
        result=capture_snapshot();save_report(target,result)
        print(json.dumps({'tables':len(result['tables']),'rows':sum(t['count'] for t in result['tables'].values()),'output':str(target)}))
        return 0
    before=json.loads(Path(args.before).read_text(encoding='utf-8-sig'));after=json.loads(Path(args.after).read_text(encoding='utf-8-sig'))
    if before.get('schema')!=SCHEMA or after.get('schema')!=SCHEMA:raise ValueError('Unexpected audit schema')
    result=compare_snapshots(before,after,required_tables=TABLES);save_report(target,result)
    print(json.dumps(result));return 0 if result['equal'] else 1


if __name__=='__main__':raise SystemExit(main())
