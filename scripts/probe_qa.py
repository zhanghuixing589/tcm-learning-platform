"""Explicit dependency acceptance CLI. Reports status, never credentials or provider bodies."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import uuid

ROOT=Path(__file__).resolve().parents[1]
QA_KEYS={
 'AI_MODEL_BASE_URL','AI_MODEL_API_KEY','AI_MODEL_NAME','AI_EMBEDDING_BASE_URL','AI_EMBEDDING_API_KEY',
 'AI_EMBEDDING_MODEL','AI_EMBEDDING_DIMENSIONS','AI_EMBEDDING_DISTANCE','AI_CHROMA_HOST','AI_CHROMA_PORT',
 'AI_CHROMA_SSL','AI_CHROMA_TENANT','AI_CHROMA_DATABASE','AI_CHROMA_TOKEN','AI_NEO4J_URI','AI_NEO4J_USER',
 'AI_NEO4J_PASSWORD','AI_NEO4J_DATABASE','AI_INDEX_GENERATION','AI_CHUNK_VERSION','AI_GRAPH_PROJECTION_VERSION',
 'AI_PROBE_TIMEOUT_SECONDS','AI_PROBE_TTL_SECONDS'}


def load_environment(path,original):
    result=dict(original)
    if path.exists():
        for line in path.read_text(encoding='utf-8-sig').splitlines():
            if '=' not in line or line.lstrip().startswith('#'):continue
            key,value=line.split('=',1)
            if key in QA_KEYS and not result.get(key):result[key]=value
    return result


def config_summary(env):
    # Presence only: URLs can contain user info, and even model fields are untrusted until validated.
    return {key:'configured' if env.get(key) else 'missing' for key in sorted(QA_KEYS)}


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--mode',choices=['READ_ONLY','ISOLATED_SMOKE'],default='READ_ONLY')
    parser.add_argument('--components',nargs='+',choices=['embedding','chroma','graph','generation'],default=['embedding','chroma','graph','generation'])
    args=parser.parse_args()
    resolved=load_environment(ROOT/'runtime/qa.env',os.environ)
    for key in QA_KEYS:
        if resolved.get(key) and not os.environ.get(key):os.environ[key]=resolved[key]
    sys.path.insert(0,str(ROOT/'ai-service'))
    from app.core.settings import Settings
    from app.dependency_probe import DependencyProbe
    if not os.environ.get('AI_INTERNAL_TOKEN'):
        secret_path=ROOT/'runtime/dev-secrets.json'
        if secret_path.exists():os.environ['AI_INTERNAL_TOKEN']=json.loads(secret_path.read_text(encoding='utf-8-sig'))['internal']
    run_id=str(uuid.uuid4());output=ROOT/'runtime/qa-q0'/run_id;output.mkdir(parents=True)
    report={'runId':run_id,'mode':args.mode,'head':subprocess.check_output(['git','rev-parse','HEAD'],cwd=ROOT,text=True,env=dict(os.environ)).strip(),
            'python':sys.version.split()[0],'configuration':config_summary(os.environ),
            'lockSha256':hashlib.sha256((ROOT/'ai-service/requirements.lock').read_bytes()).hexdigest()}
    try:
        config=Settings(_env_file=None)
        report['components']=DependencyProbe(config).run(args.components,args.mode,run_id)
        passed=all(x['dependencyStatus']=='READY' for x in report['components'].values())
        report['result']='passed' if passed else 'incomplete'
    except Exception as e:
        # Pydantic validation details include input values: do not serialize the exception.
        report.update(result='configuration-failed',error=type(e).__name__);passed=False
    (output/'probe.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
    for component,status in report.get('components',{}).items():print(component,status['dependencyStatus'],status['code'])
    print('Evidence:',output.relative_to(ROOT))
    return 0 if passed else 1


if __name__=='__main__':sys.exit(main())
