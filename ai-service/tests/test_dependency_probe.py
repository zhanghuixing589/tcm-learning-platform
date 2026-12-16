import importlib,importlib.util
import threading
import time
from fastapi.testclient import TestClient
from app.main import create_app
from app.core.settings import Settings
import pytest

TOKEN='test-internal-credential-12345678901234567890'
HEADERS={'X-Internal-Token':TOKEN}
PROBE='1d782711-c684-4e6b-a267-c842a3d26a13'


def module():
    assert importlib.util.find_spec('app.dependency_probe'), 'Dependency probe is not implemented'
    return importlib.import_module('app.dependency_probe')


def test_probe_route_auth_version_size_and_missing_configuration():
    app=create_app(Settings(_env_file=None,internal_token=TOKEN));client=TestClient(app)
    body={'contractVersion':1,'components':['embedding'],'mode':'READ_ONLY','probeId':PROBE}
    assert client.post('/internal/v1/dependencies/probe',json=body).status_code==401
    assert client.post('/internal/v1/dependencies/probe',headers=HEADERS,json={**body,'contractVersion':2}).status_code==400
    assert client.post('/internal/v1/dependencies/probe',headers=HEADERS,content='x'*4097).status_code==400
    response=client.post('/internal/v1/dependencies/probe',headers=HEADERS,json=body)
    assert response.status_code==200
    assert response.json()['data']['embedding']['code']=='MODEL_NOT_CONFIGURED'
    assert TOKEN not in response.text
    assert client.get('/internal/v1/health/readiness',headers=HEADERS).status_code==200


def test_nonascii_service_credential_is_rejected_before_body_parsing():
    client=TestClient(create_app(Settings(_env_file=None,internal_token=TOKEN)))
    response=client.post('/internal/v1/dependencies/probe',headers=[(b'x-internal-token',b'\xff')],content=b'{}')
    assert response.status_code==401


def test_get_never_calls_providers_and_readonly_never_generates_or_writes():
    m=module();calls=[]
    config=Settings(_env_file=None,internal_token=TOKEN)
    engine=m.DependencyProbe(config,adapters={x:lambda mode,pid,x=x:calls.append((x,mode)) or {} for x in ('embedding','generation','chroma','graph')})
    assert not engine.capabilities()['generation']['available']
    assert calls==[]
    engine.run(['embedding','generation'],'READ_ONLY',PROBE)
    assert calls==[]


def test_probe_success_does_not_claim_business_generation_available_and_expires():
    m=module();clock=[0.0]
    config=Settings(_env_file=None,internal_token=TOKEN,model_api_key='test',model_base_url='https://provider.example/v1')
    engine=m.DependencyProbe(config,adapters={'generation':lambda mode,pid:{'model':'actual','responded':True}},clock=lambda:clock[0])
    assert engine.run(['generation'],'ISOLATED_SMOKE',PROBE)['generation']['dependencyStatus']=='READY'
    assert engine.capabilities()['generation']['available'] is False
    clock[0]=61
    assert engine.capabilities()['generation']['dependencyStatus']=='STALE'


def test_duplicate_components_arbitrary_text_and_probe_id_rejected():
    client=TestClient(create_app(Settings(_env_file=None,internal_token=TOKEN)))
    base={'contractVersion':1,'components':['embedding'],'mode':'READ_ONLY','probeId':PROBE}
    for changes in [{'components':['graph','graph']},{'text':'private input'},{'probeId':'../../collection'},{'mode':'DELETE_ALL'}]:
        assert client.post('/internal/v1/dependencies/probe',headers=HEADERS,json={**base,**changes}).status_code==400


def test_probe_lock_rejects_concurrent_run_without_duplicate_call():
    m=module();entered=threading.Event();release=threading.Event()
    config=Settings(_env_file=None,internal_token=TOKEN,chroma_host='127.0.0.1')
    def slow(mode,pid):entered.set();release.wait(3);return {}
    engine=m.DependencyProbe(config,adapters={'chroma':slow})
    worker=threading.Thread(target=lambda:engine.run(['chroma'],'READ_ONLY',PROBE));worker.start();assert entered.wait(2)
    try:
        with pytest.raises(m.ProbeBusy): engine.run(['chroma'],'READ_ONLY',PROBE)
    finally:release.set();worker.join()
