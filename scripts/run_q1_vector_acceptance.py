"""Explicit real Chroma component acceptance, with only owned UUID container/volume cleanup."""
import json
import os
from pathlib import Path
import subprocess
import sys
import time
import uuid
import httpx

ROOT=Path(__file__).resolve().parents[1]
IMAGE='chromadb/chroma@sha256:1e0b73a187a28757c572acba508c46f48c9e8b0acaf5c20e6d95cdedce1acdf6'


def main():
    run=uuid.uuid4().hex;name='q1-vector-test-'+run;namespace='q1test_'+run
    report={'runId':run,'namespace':namespace,'image':IMAGE,'created':False,'cleaned':False};code=1
    def docker(*args):return subprocess.run(['docker',*args],capture_output=True,text=True,timeout=90)
    try:
        created=docker('run','-d','--name',name,'--label','tcm.q1.vector.run='+run,'-p','127.0.0.1::8000','-e','ANONYMIZED_TELEMETRY=False',IMAGE)
        if created.returncode:raise RuntimeError('Isolated Chroma startup failed')
        report['created']=True
        port=docker('port',name,'8000').stdout.strip().rsplit(':',1)[-1]
        if not port.isdigit():raise RuntimeError('Isolated Chroma port unavailable')
        deadline=time.monotonic()+60
        with httpx.Client(trust_env=False,timeout=2) as client:
            while True:
                try:
                    if client.get('http://127.0.0.1:'+port+'/api/v2/heartbeat').status_code==200:break
                except httpx.HTTPError:pass
                if time.monotonic()>deadline:raise RuntimeError('Chroma readiness timeout')
                time.sleep(.25)
        env={**os.environ,'TCM_Q1_STORE_TESTS':'1','TCM_Q1_TEST_NAMESPACE':namespace,'TCM_Q1_CHROMA_PORT':port}
        code=subprocess.run([sys.executable,'-m','pytest','tests/test_vector_projection.py','-q'],cwd=ROOT/'ai-service',env=env).returncode
        report['exitCode']=code
    finally:
        if report['created']:
            identity=docker('inspect','--format','{{index .Config.Labels "tcm.q1.vector.run"}}',name)
            if identity.returncode==0 and identity.stdout.strip()==run:
                report['cleaned']=docker('rm','-f','-v',name).returncode==0
        out=ROOT/'runtime/q1-batch-five';out.mkdir(parents=True,exist_ok=True)
        (out/('chroma-'+run+'.json')).write_text(json.dumps(report,indent=2),encoding='utf-8')
        if report['created'] and not report['cleaned']:raise RuntimeError('Owned Chroma cleanup failed')
    return code


if __name__=='__main__':
    try:sys.exit(main())
    except Exception as error:
        print('Vector acceptance failed: '+type(error).__name__,file=sys.stderr);sys.exit(1)
