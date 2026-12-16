"""Run Java transport acceptance with a UUID Redis project and guarded UUID MySQL.

No credentials in argv or output. Reuse the existing infrastructure fixture; only
its private probe role gains CONFIG SET for bounded noeviction fault injection.
"""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import uuid

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'scripts/tests'))
from test_qa_redis_infrastructure import RealRedisInfrastructureTest, module


def run(pattern,changed=False,python=None):
    fixture=RealRedisInfrastructureTest('test_auth_policies_two_processes_and_aof_restart')
    report={'isolatedRedis':True,'cleaned':False,'runId':uuid.uuid4().hex}
    result=1
    try:
        fixture.setUp()
        if not re.fullmatch(r'tcm-q1-redis-test-[a-f0-9]{12}',fixture.project):raise ValueError('Invalid test project')
        if not fixture.directory.resolve().is_relative_to((ROOT/'runtime').resolve()):raise ValueError('Test files must remain inside runtime')
        # This is the generated UUID fixture, never the local application ACL.
        for role in ('cache','streams'):
            acl=fixture.directory/('acl/'+role+'.acl')
            acl.write_text(acl.read_text(encoding='utf-8').replace('+config|get','+config|get +config|set'),encoding='utf-8')
            if fixture.command('restart','qa-redis-'+role).returncode:raise RuntimeError('Fixture restart failed')
            port=fixture.command('port','qa-redis-'+role,'6379')
            if port.returncode:raise RuntimeError('Fixture port unavailable')
            fixture.values['INDEX_REDIS_'+role.upper()+'_PORT']=port.stdout.strip().rsplit(':',1)[1]
        deadline=time.monotonic()+30
        while True:
            try:
                if all(module.redis_command(fixture.values,role,'PING')=='PONG' for role in ('CACHE','STREAMS')):break
            except (OSError,RuntimeError):pass
            if time.monotonic()>deadline:raise RuntimeError('Fixture readiness timeout')
            time.sleep(.2)
        env_file=fixture.directory/'java.env'
        env_file.write_text(''.join(k+'='+v+'\n' for k,v in fixture.values.items()),encoding='utf-8')
        env={**os.environ,'TCM_Q1_REDIS_TESTS':'1','TCM_Q1_REDIS_ENV_FILE':str(env_file),
             'TCM_Q1_REDIS_PROJECT':fixture.project,'TCM_Q1_REDIS_COMPOSE':str(fixture.compose)}
        command=['pwsh','-NoProfile','-File',str(ROOT/'scripts/test-qa-isolated.ps1')]
        if changed:
            command+=['-Changed']
            if python:command+=['-Python',python]
        else:command+=['-TestPattern',pattern]
        report['project']=fixture.project
        result=subprocess.run(command,cwd=ROOT,env=env).returncode
        report['exitCode']=result
    finally:
        # unittest doCleanups stores failures on the test object; inspect its result.
        report['cleaned']=fixture.doCleanups()
        output=ROOT/'runtime/q1-batch-two';output.mkdir(parents=True,exist_ok=True)
        (output/('redis-isolation-'+report['runId']+'.json')).write_text(json.dumps(report,indent=2),encoding='utf-8')
        (output/('redis-full-isolation.json' if changed or pattern=='*' else 'redis-isolation.json')).write_text(json.dumps(report,indent=2),encoding='utf-8')
        if not report['cleaned']:raise RuntimeError('Redis fixture cleanup failed')
    return result


if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--test-pattern',default='cn.tcm.platform.qa.IndexDispatchIntegrationTest');parser.add_argument('--changed',action='store_true');parser.add_argument('--python')
    args=parser.parse_args()
    try:sys.exit(run(args.test_pattern,args.changed,args.python))
    except Exception as error:
        print('Q1 isolated acceptance failed: '+type(error).__name__,file=sys.stderr);sys.exit(1)
