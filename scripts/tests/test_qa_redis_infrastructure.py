import contextlib
import importlib.util
import io
import json
import os
import subprocess
from pathlib import Path
import tempfile
import time
import unittest
from unittest.mock import patch
import uuid

spec=importlib.util.spec_from_file_location('dev_redis',Path(__file__).resolve().parents[1]/'dev_redis.py')
module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)


class RedisHelperTest(unittest.TestCase):
    def test_generated_credentials_are_preserved_and_acl_has_only_hashes(self):
        with tempfile.TemporaryDirectory() as directory,patch.object(module,'ENV',Path(directory)/'redis.env'),patch.object(module,'DIRECTORY',Path(directory)/'acl'):
            values=module.configuration();module.provision(values)
            self.assertEqual(values,module.configuration())
            for role in ('CACHE','STREAMS'):
                acl=(module.DIRECTORY/(role.lower()+'.acl')).read_text()
                self.assertNotIn(values[f'INDEX_REDIS_{role}_PASSWORD'],acl)
                self.assertNotIn(values[f'INDEX_REDIS_{role}_PROBE_PASSWORD'],acl)
                self.assertIn('user default off',acl)
                self.assertIn('~q1:tcm-rag:',acl)
                self.assertNotIn('+@all',acl)

    def test_invalid_namespace_ports_or_reserved_user_cannot_be_provisioned(self):
        for invalid in ('AI_INDEX_NAMESPACE=bad:*','INDEX_REDIS_CACHE_PORT=6379','INDEX_REDIS_STREAMS_USERNAME=index_probe','INDEX_REDIS_CACHE_SSL=true'):
            with tempfile.TemporaryDirectory() as directory,patch.object(module,'ENV',Path(directory)/'redis.env'):
                module.ENV.write_text(invalid)
                with self.assertRaises(ValueError):module.configuration()

    def test_compose_mutations_name_only_owned_services(self):
        with patch.object(module.subprocess,'run') as run:
            module.command('stop',*module.SERVICES)
            args=run.call_args.args[0]
            self.assertEqual(args[-3:],['stop','qa-redis-cache','qa-redis-streams'])
            self.assertIn('tcm-learning-platform',args)
            self.assertNotIn('down',args)


@unittest.skipUnless(os.environ.get('TCM_Q1_REDIS_TESTS')=='1','Explicit real Redis acceptance only')
class RealRedisInfrastructureTest(unittest.TestCase):
    def setUp(self):
        self.project='tcm-q1-redis-test-'+uuid.uuid4().hex[:12]
        self.directory=module.ROOT/'runtime/q1-redis-infrastructure'/self.project
        self.directory.mkdir(parents=True)
        self.assertTrue(self.directory.resolve().is_relative_to((module.ROOT/'runtime').resolve()))
        with patch.object(module,'ENV',self.directory/'redis.env'),patch.object(module,'DIRECTORY',self.directory/'acl'):
            self.values=module.configuration();self.values['AI_INDEX_NAMESPACE']=self.project
            module.provision(self.values)
        services={}
        for role in ('cache','streams'):
            services['qa-redis-'+role]={
                'image':'redis@sha256:b1addbe72465a718643cff9e60a58e6df1841e29d6d7d60c9a85d8d72f08d1a7',
                'command':['redis-server','/usr/local/etc/redis/redis.conf'],
                'ports':['127.0.0.1:0:6379'],
                'volumes':[(module.ROOT/'infra/redis'/(role+'.conf')).as_posix()+':/usr/local/etc/redis/redis.conf:ro',
                           (self.directory/'acl'/(role+'.acl')).as_posix()+':/run/secrets/users.acl:ro'],
                'mem_limit':'384m'}
        services['qa-redis-streams']['volumes'].append('test-streams:/data')
        self.compose=self.directory/'compose.json';self.compose.write_text(json.dumps({'services':services,'volumes':{'test-streams':{}}}),encoding='utf-8')
        self.addCleanup(self.cleanup)
        self.assertEqual(self.command('up','-d').returncode,0)
        for role in ('CACHE','STREAMS'):
            result=self.command('port','qa-redis-'+role.lower(),'6379');self.assertEqual(result.returncode,0)
            self.values[f'INDEX_REDIS_{role}_PORT']=result.stdout.strip().rsplit(':',1)[1]
        deadline=time.monotonic()+30
        while True:
            try:
                if all(module.redis_command(self.values,role,'PING')=='PONG' for role in ('CACHE','STREAMS')):break
            except (OSError,RuntimeError):pass
            if time.monotonic()>deadline:self.fail('Isolated Redis startup timeout')
            time.sleep(.2)

    def command(self,*args):
        return subprocess.run(['docker','compose','-p',self.project,'-f',str(self.compose),*args],capture_output=True,text=True)

    def cleanup(self):
        # Only this test's generated UUID project and its private volume.
        self.assertRegex(self.project,r'^tcm-q1-redis-test-[a-f0-9]{12}$')
        self.assertEqual(self.command('down','--volumes').returncode,0)

    def test_auth_policies_two_processes_and_aof_restart(self):
        values=self.values;report={'project':self.project,'isolated':True,'services':{},'aofRestart':False,'cleaned':False}
        key='q1:'+values['AI_INDEX_NAMESPACE']+':stream:batch1:'+uuid.uuid4().hex
        runs=[]
        try:
            for role in ('CACHE','STREAMS'):
                self.assertEqual(module.redis_command(values,role,'PING'),'PONG')
                policy=module.redis_command(values,role,'CONFIG','GET','maxmemory-policy',probe=True)[1]
                aof=module.redis_command(values,role,'CONFIG','GET','appendonly',probe=True)[1]
                self.assertEqual(policy,'allkeys-lru' if role=='CACHE' else 'noeviction')
                self.assertEqual(aof,'no' if role=='CACHE' else 'yes')
                info=module.redis_command(values,role,'INFO','server',probe=True)
                runs.append(next(x.split(':',1)[1] for x in info.splitlines() if x.startswith('run_id:')))
                report['services'][role.lower()]={'policy':policy,'aof':aof,'authenticated':True,
                    'version':next(x.split(':',1)[1] for x in info.splitlines() if x.startswith('redis_version:'))}
                with self.assertRaises(RuntimeError):module.redis_command(values,role,'FLUSHALL')
                wrong=dict(values);wrong[f'INDEX_REDIS_{role}_PASSWORD']='wrong-test-password'
                with self.assertRaises(RuntimeError):module.redis_command(wrong,role,'PING')
            self.assertNotEqual(runs[0],runs[1])
            message=module.redis_command(values,'STREAMS','XADD',key,'*','kind','synthetic')
            module.redis_command(values,'STREAMS','XGROUP','CREATE',key,'batch1','0')
            self.assertIsNotNone(module.redis_command(values,'STREAMS','XREADGROUP','GROUP','batch1','one','COUNT','1','STREAMS',key,'>'))
            claim=module.redis_command(values,'STREAMS','XAUTOCLAIM',key,'batch1','two','0','0-0','COUNT','1')
            self.assertEqual(claim[1][0][0],message)
            self.assertEqual(module.redis_command(values,'STREAMS','XACK',key,'batch1',message),1)
            self.assertEqual(module.redis_command(values,'STREAMS','XPENDING',key,'batch1')[0],0)
            # Redis 7 exact MINID syntax compatibility only; business trim fencing is later Q1.
            self.assertEqual(module.redis_command(values,'STREAMS','XTRIM',key,'MINID',message),0)
            report['exactMinIdSupported']=True
            self.assertEqual(self.command('restart','qa-redis-streams').returncode,0)
            # Docker may allocate a new host port on restart when published=0.
            result=self.command('port','qa-redis-streams','6379');self.assertEqual(result.returncode,0)
            values['INDEX_REDIS_STREAMS_PORT']=result.stdout.strip().rsplit(':',1)[1]
            deadline=time.monotonic()+30
            while True:
                try:
                    if module.redis_command(values,'STREAMS','PING')=='PONG':break
                except (OSError,RuntimeError):pass
                if time.monotonic()>deadline:self.fail('Streams restart timeout')
                time.sleep(.2)
            self.assertEqual(module.redis_command(values,'STREAMS','XRANGE',key,'-','+')[0][0],message)
            report['aofRestart']=True
        finally:
            try:
                module.redis_command(values,'STREAMS','DEL',key);report['cleaned']=True
            except (OSError,RuntimeError):
                report['cleanup']='Dedicated UUID project cleanup will remove its private volume'
            output=module.ROOT/'runtime/q1-redis-infrastructure';output.mkdir(exist_ok=True)
            (output/'real-infra.json').write_text(json.dumps(report,indent=2),encoding='utf-8')


if __name__=='__main__':unittest.main()
