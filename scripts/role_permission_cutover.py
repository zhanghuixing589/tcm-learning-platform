"""Explicit P6 development-test cutover. CLI supports only checkout-owned tcm_stage_one."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import socket
import uuid
from role_permission_audit import ROOT, evidence_path, save_report

SCHEMA = 'tcm_stage_one'
ROLE_SQL = "(SELECT GROUP_CONCAT(r.code ORDER BY r.code) FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=u.id)"
ROLE_HASH = "(SELECT SHA2(COALESCE(GROUP_CONCAT(CONCAT_WS(':',ur.id,ur.role_id,COALESCE(ur.granted_by,0),ur.created_at,ur.updated_at) ORDER BY ur.id),''),256) FROM sys_user_roles ur WHERE ur.user_id=u.id)"
SCOPE_HASH = "(SELECT SHA2(COALESCE(GROUP_CONCAT(SHA2(CAST(JSON_ARRAY(g.id,g.domain_id,g.operation,g.starts_at,g.expires_at,g.status,g.evidence,g.verified_by,g.reason,g.lock_version,d.active) AS CHAR),256) ORDER BY g.id),''),256) FROM professional_authorizations g JOIN professional_domains d ON d.id=g.domain_id WHERE g.user_id=u.id)"
QUALIFIED = "EXISTS(SELECT 1 FROM professional_authorizations g JOIN professional_domains d ON d.id=g.domain_id WHERE g.user_id=u.id AND g.status='ACTIVE' AND d.active=1 AND g.starts_at<=UTC_TIMESTAMP(3) AND g.expires_at>UTC_TIMESTAMP(3))"


def digest(value):
    return hashlib.sha256(json.dumps(value,sort_keys=True,separators=(',',':')).encode()).hexdigest()


def target_roles(row):
    roles=set(row['roles'])
    if 'REVIEWER' in roles:
        roles.add('CONTENT_OPERATOR')
        if row['qualified']:roles.add('PROFESSIONAL_REVIEWER')
    return sorted(roles)


def seal(plan):
    plan=dict(plan);plan.pop('sha256',None);plan['sha256']=digest(plan);return plan


def validate_plan(plan):
    if seal(plan)!=plan or plan.get('version')!=1 or plan.get('schema')!=SCHEMA or not re.fullmatch(r'p6-[a-f0-9]{32}',plan.get('batch','')):
        raise ValueError('Invalid or edited P6 plan')
    ids=[r['id'] for r in plan['accounts']]
    if len(ids)!=len(set(ids)) or any(type(i)!=int or i<=0 for i in ids):raise ValueError('Invalid account IDs')
    if any(r['target']!=target_roles(r) for r in plan['accounts']):raise ValueError('Role expansion outside test-data policy')
    if any(s['use']!='SOURCE' or type(s['id'])!=int or s['id']<=0 for s in plan['sources']):raise ValueError('Automatic publication is forbidden')


def connection():
    from dev_mysql import sql
    state=json.loads((ROOT/'runtime/dev-mysql.json').read_text(encoding='utf-8-sig'))
    if (ROOT/'runtime').resolve() not in Path(state['scratch']).resolve().parents:raise ValueError('Not checkout-owned MySQL')
    def query(statement):
        return sql(Path('D:/develop/mysql8.0/bin'),state,"USE tcm_stage_one; SET time_zone='+00:00'; SET SESSION group_concat_max_len=16777216;"+statement)
    return query


def inventory(query):
    rows=query("SELECT JSON_OBJECT('id',u.id,'status',u.status,'roles',"+ROLE_SQL+",'roleHash',"+ROLE_HASH+",'scopeHash',"+SCOPE_HASH+",'qualified',"+QUALIFIED+") FROM sys_users u ORDER BY u.id;")
    accounts=[]
    for line in rows.splitlines():
        row=json.loads(line);row['roles']=sorted(filter(None,(row['roles'] or '').split(',')));row['qualified']=bool(row['qualified']);row['target']=target_roles(row);accounts.append(row)
    sources=[{'id':int(i),'use':'SOURCE'} for i in query('SELECT id FROM source_documents ORDER BY id;').splitlines()]
    return accounts,sources


def guard(condition):
    return 'INSERT INTO p6_guard VALUES(IF(('+condition+'),1,0));'


def mutate(query,plan,actor,rollback=False):
    validate_plan(plan)
    if type(actor)!=int or actor<=0:raise ValueError('A retained active ADMIN is required')
    batch=plan['batch'];action='P6_TEST_ROLLBACK' if rollback else 'P6_TEST_CUTOVER'
    marker=query(f"SELECT JSON_OBJECT('action',action,'plan',JSON_UNQUOTE(JSON_EXTRACT(summary,'$.plan'))) FROM sys_audit_logs WHERE trace_id='{batch}' AND object_type='P6_BATCH' ORDER BY id DESC LIMIT 1;")
    marker=json.loads(marker) if marker else None
    if marker and marker['plan']!=plan['sha256']:raise ValueError('Batch already belongs to a different reviewed plan')
    prior=marker['action'] if marker else ''
    if prior==action:return {'action':action,'repeated':True,'changed':0}
    if prior and not rollback:raise ValueError('Rolled-back plans cannot be reapplied; generate a fresh plan')
    if rollback and prior!='P6_TEST_CUTOVER':raise ValueError('No applied batch to roll back')
    changed=[r for r in plan['accounts'] if r['target']!=r['roles']]
    if any(r['id']==actor for r in changed):raise ValueError('Actor cannot map their own roles; use an unchanged ADMIN')
    # Temporary DDL is connection-scoped. Any failed CHECK aborts mysql before COMMIT.
    statements=['CREATE TEMPORARY TABLE p6_guard(ok INT NOT NULL CHECK(ok=1))','START TRANSACTION',
        'SELECT id FROM sys_users ORDER BY id FOR UPDATE',
        guard(f"COALESCE((SELECT action FROM sys_audit_logs WHERE trace_id='{batch}' AND object_type='P6_BATCH' ORDER BY id DESC LIMIT 1),'')='{prior}'"),
        guard(f"EXISTS(SELECT 1 FROM sys_users u JOIN sys_user_roles ur ON ur.user_id=u.id JOIN sys_roles r ON r.id=ur.role_id WHERE u.id={actor} AND u.status='ACTIVE' AND r.code='ADMIN')"),
        guard("EXISTS(SELECT 1 FROM flyway_schema_history WHERE version='26' AND success=1)"),
        guard("NOT EXISTS(SELECT 1 FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id WHERE r.code='REVIEWER')")]
    for row in changed:
        uid=row['id'];status=row['status']
        if status not in ('ACTIVE','DISABLED'):raise ValueError('Unexpected account status')
        if rollback:
            expected=f"(SELECT JSON_UNQUOTE(JSON_EXTRACT(summary,'$.roleHash')) FROM sys_audit_logs WHERE trace_id='{batch}' AND action='P6_TEST_ROLE_MAP' AND object_key='{uid}' ORDER BY id DESC LIMIT 1)"
        else:expected="'"+row['roleHash']+"'"
        for fingerprint in (row['roleHash'],row['scopeHash']):
            if not re.fullmatch('[a-f0-9]{64}',fingerprint):raise ValueError('Invalid fingerprint')
        statements.append(guard(f"EXISTS(SELECT 1 FROM sys_users u WHERE u.id={uid} AND u.status='{status}' AND {ROLE_HASH}={expected} AND {SCOPE_HASH}='{row['scopeHash']}'"+('' if rollback else f" AND {QUALIFIED}={int(row['qualified'])}")+")"))
        additions=sorted(set(row['target'])-set(row['roles']))
        for role in additions:
            statements.append(guard(f"(SELECT COUNT(*) FROM sys_roles WHERE code='{role}')=1"))
            if rollback:
                statements.append(f"DELETE ur FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id={uid} AND r.code='{role}'")
            else:
                statements.append(f"INSERT INTO sys_user_roles(user_id,role_id,granted_by) SELECT {uid},id,{actor} FROM sys_roles WHERE code='{role}'")
        event='P6_TEST_ROLE_RESTORE' if rollback else 'P6_TEST_ROLE_MAP'
        statements.append(f"INSERT INTO sys_audit_logs(actor_id,trace_id,action,object_type,object_key,summary) SELECT {actor},'{batch}','{event}','USER','{uid}',JSON_OBJECT('plan','{plan['sha256']}','roleHash',{ROLE_HASH}) FROM sys_users u WHERE u.id={uid}")
    statements.append(f"INSERT INTO sys_audit_logs(actor_id,trace_id,action,object_type,object_key,summary) VALUES({actor},'{batch}','{action}','P6_BATCH','{batch}',JSON_OBJECT('plan','{plan['sha256']}','accounts',{len(changed)},'sourcePolicy','SOURCE','legacyTemplatesRestored',false))")
    statements.append('COMMIT')
    query(';\n'.join(statements)+';')
    return {'action':action,'repeated':False,'changed':len(changed),'batch':batch}


def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('command',choices=['plan','apply','rollback']);parser.add_argument('--plan',required=True);parser.add_argument('--actor',type=int);parser.add_argument('--confirm-test-data',action='store_true');args=parser.parse_args()
    path=evidence_path(args.plan);query=connection()
    if args.command=='plan':
        accounts,sources=inventory(query);plan=seal({'version':1,'schema':SCHEMA,'batch':'p6-'+uuid.uuid4().hex,'accounts':accounts,'sources':sources});save_report(path,plan)
        print(json.dumps({'plan':str(path),'accounts':len(accounts),'mapped':sum(r['target']!=r['roles'] for r in accounts),'sourcesRetained':len(sources),'sha256':plan['sha256']}));return
    if not args.confirm_test_data:raise ValueError('Explicit --confirm-test-data required')
    if (ROOT/'runtime/dev-services.json').exists():raise ValueError('Close project writers using scripts/dev.ps1 stop before cutover/rollback')
    ports=json.loads((ROOT/'runtime/dev-ports.json').read_text(encoding='utf-8-sig'))
    with socket.socket() as probe:
        probe.settimeout(1)
        if probe.connect_ex(('127.0.0.1',int(ports['BackendPort'])))==0:raise ValueError('Backend is still listening; close writers before cutover/rollback')
    result=mutate(query,json.loads(path.read_text(encoding='utf-8-sig')),args.actor,args.command=='rollback');print(json.dumps(result))


if __name__=='__main__':main()
