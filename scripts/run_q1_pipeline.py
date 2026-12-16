"""Run Q1 store tests in disposable loopback containers. No shared volumes or account changes."""
import os
import secrets
import subprocess
import sys
import time
import uuid
from contextlib import contextmanager
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
NEO = 'neo4j@sha256:11840c0d05d796e092205eea604aec64d447e3f259fb7bde105d0adc14c8dd4f'
CHROMA = 'chromadb/chroma@sha256:1e0b73a187a28757c572acba508c46f48c9e8b0acaf5c20e6d95cdedce1acdf6'


def docker(*args,env=None):
    return subprocess.check_output(['docker',*args],env=env,text=True,timeout=90).strip()


@contextmanager
def container(run,name,image,port,env,*args):
    label='tcm.q1.run'
    cid=docker('run','-d','--name',f'q1-{name}-{run}','--label',label+'='+run,
               '-p',f'127.0.0.1::{port}',*args,image,env=env)
    try:
        yield docker('port',cid,str(port)).split(':')[-1]
    finally:
        if docker('inspect','-f','{{index .Config.Labels "tcm.q1.run"}}',cid)!=run:
            raise RuntimeError('Ownership changed')
        docker('rm','-f','-v',cid)


REDIS='redis@sha256:b1addbe72465a718643cff9e60a58e6df1841e29d6d7d60c9a85d8d72f08d1a7'


def free_port():
    import socket
    with socket.socket() as s:
        s.bind(('127.0.0.1',0))
        return str(s.getsockname()[1])


def pipeline(run,env):
    import httpx
    from dotenv import dotenv_values
    config=dotenv_values(ROOT/'runtime'/'qa.env')
    if config.get('AI_EMBEDDING_MODEL')!='text-embedding-v4' or config.get('AI_EMBEDDING_DIMENSIONS')!='1024':
        raise RuntimeError('Q1 model not configured')
    env.update(Q1_REDIS_PASS=secrets.token_hex(24),Q1_TOKEN=secrets.token_hex(32),Q1_BACKEND_PORT=free_port(),Q1_AI_PORT=free_port(),
               TCM_Q1_REAL_MODELS='1',TCM_Q1_REDIS_TESTS='1')
    with container(run,'cache',REDIS,6379,env) as cache, container(run,'streams',REDIS,6379,env) as streams:
        for name in ('cache','streams'):
            cid='q1-'+name+'-'+run
            if docker('inspect','-f','{{index .Config.Labels "tcm.q1.run"}}',cid)!=run:
                raise RuntimeError('Redis ownership changed')
            subprocess.run(['docker','exec','-i',cid,'redis-cli','-x','CONFIG','SET','requirepass'],
                           input=env['Q1_REDIS_PASS'],text=True,check=True)
        env.update(Q1_CACHE_PORT=cache,Q1_STREAMS_PORT=streams)
        ai={k:v for k,v in os.environ.items() if not k.startswith('AI_')}
        ai.update({k:v for k,v in config.items() if k.startswith('AI_EMBEDDING_') and v})
        ai.update(AI_INTERNAL_TOKEN=env['Q1_TOKEN'],BACKEND_URL='http://127.0.0.1:'+env['Q1_BACKEND_PORT'],
                  AI_INDEX_NAMESPACE=env['TCM_Q1_TEST_NAMESPACE'],AI_CHROMA_HOST='127.0.0.1',AI_CHROMA_PORT=env['TCM_Q1_CHROMA_PORT'],
                  AI_NEO4J_URI=env['Q1_TEST_BOLT'],AI_NEO4J_USER='neo4j',AI_NEO4J_PASSWORD=env['Q1_TEST_PASS'],AI_PROBE_TIMEOUT_SECONDS='30')
        proc=subprocess.Popen([sys.executable,'-m','uvicorn','app.main:create_app','--factory','--host','127.0.0.1','--port',env['Q1_AI_PORT'],
                               '--no-access-log'],env=ai,cwd=ROOT/'ai-service')
        try:
            with httpx.Client(timeout=3,trust_env=False) as client:
                for _ in range(120):
                    if proc.poll() is not None:
                        raise RuntimeError('AI failed to start')
                    try:
                        r=client.get('http://127.0.0.1:'+env['Q1_AI_PORT']+'/internal/v2/indexes/config',headers={'X-Internal-Token':env['Q1_TOKEN']})
                        if r.status_code==200 and r.json()['data']['configured']:
                            break
                    except httpx.HTTPError:
                        pass
                    time.sleep(1)
                else:
                    raise RuntimeError('AI not ready')
            subprocess.run(['pwsh','-NoProfile','-File','scripts/test-qa-isolated.ps1','-TestPattern','cn.tcm.platform.qa.IndexRealPipelineIntegrationTest'],
                           cwd=ROOT,env=env,check=True)
        finally:
            proc.terminate()
            proc.wait(timeout=15)


def main():
    from neo4j import GraphDatabase
    run=uuid.uuid4().hex
    env=dict(os.environ,TCM_Q1_TEST_NAMESPACE='q1test_'+run,TCM_Q1_STORE_TESTS='1',Q1_TEST_PASS=secrets.token_hex(20))
    env['NEO4J_AUTH']='neo4j/'+env['Q1_TEST_PASS']
    print('run',run,flush=True)
    with container(run,'graph',NEO,7687,env,'-e','NEO4J_AUTH','-e','NEO4J_server_memory_heap_initial__size=128m','-e','NEO4J_server_memory_heap_max__size=320m',
                   '-e','NEO4J_server_memory_pagecache_size=128m') as port, container(run,'vector',CHROMA,8000,env) as chroma:
        env.update(Q1_TEST_BOLT='bolt://127.0.0.1:'+port,TCM_Q1_CHROMA_PORT=chroma)
        with GraphDatabase.driver(env['Q1_TEST_BOLT'],auth=('neo4j',env['Q1_TEST_PASS']),connection_timeout=2) as driver:
            for _ in range(120):
                try:
                    driver.verify_connectivity()
                    break
                except Exception:
                    time.sleep(2)
            else:
                raise TimeoutError('Neo4j readiness')
        if '--real-model' in sys.argv:
            return pipeline(run,env)
        subprocess.run([sys.executable,'-m','pytest' ,'-q','ai-service/tests/test_graph_projection.py',
                        'ai-service/tests/test_vector_projection.py'],env=env,cwd=ROOT,check=True)


if __name__=='__main__':
    main()
