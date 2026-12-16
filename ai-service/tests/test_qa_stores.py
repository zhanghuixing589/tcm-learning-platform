import importlib,importlib.util
from types import SimpleNamespace
import pytest
from app.core.settings import Settings

TOKEN='test-internal-credential-12345678901234567890'
PID='1d782711-c684-4e6b-a267-c842a3d26a13'


def chroma_module():
    assert importlib.util.find_spec('app.indexes'), 'Store adapters not implemented'
    return importlib.import_module('app.indexes.chroma_store')


class Collection:
    def __init__(self,fail=False):self.fail=fail
    def add(self,**kw):
        assert 'embeddings' in kw and len(kw['ids'])==1
        if self.fail:raise RuntimeError('remote-failure')
    def query(self,**kw):return {'ids':[['q0-synthetic']], 'distances':[[0.0]]}


class Client:
    def __init__(self,fail=False):self.created=[];self.deleted=[];self.fail=fail
    def heartbeat(self):return 1
    def get_version(self):return 'test-version'
    def create_collection(self,name,**kw):
        assert kw['embedding_function'] is None
        assert kw['configuration']['hnsw']['space']=='cosine'
        self.created.append(name);return Collection(self.fail)
    def delete_collection(self,name):self.deleted.append(name)


def test_chroma_readonly_has_no_writes_and_smoke_always_cleans_exact_collection():
    m=chroma_module();config=Settings(_env_file=None,internal_token=TOKEN,chroma_host='127.0.0.1')
    c=Client();store=m.ChromaStore(config,c)
    store.probe('READ_ONLY',PID);assert c.created==[]
    store.probe('ISOLATED_SMOKE',PID)
    assert c.created==c.deleted and c.created[0].startswith('q0_probe_')
    c=Client(True)
    with pytest.raises(Exception):m.ChromaStore(config,c).probe('ISOLATED_SMOKE',PID)
    assert c.created==c.deleted


def test_unsafe_probe_id_cannot_choose_a_collection():
    m=chroma_module();config=Settings(_env_file=None,internal_token=TOKEN,chroma_host='127.0.0.1');c=Client()
    with pytest.raises(ValueError):m.ChromaStore(config,c).probe('ISOLATED_SMOKE','production')
    assert not c.created and not c.deleted


def test_uncertain_create_reports_residual_and_never_deletes_an_existing_collection():
    m=chroma_module();config=Settings(_env_file=None,internal_token=TOKEN,chroma_host='127.0.0.1')
    class Uncertain(Client):
        def create_collection(self,*args,**kwargs):raise RuntimeError('request timed out after remote create')
    client=Uncertain()
    with pytest.raises(m.ProviderError) as error:m.ChromaStore(config,client).probe('ISOLATED_SMOKE',PID)
    assert error.value.code=='PROBE_WRITE_UNCERTAIN'
    assert error.value.residual.startswith('q0_probe_') and client.deleted==[]


def test_http_client_applies_timeout_to_every_request_without_sdk_side_effects():
    import httpx
    assert importlib.util.find_spec('app.indexes.chroma_http'), 'Bounded HTTP adapter is not implemented'
    cls=importlib.import_module('app.indexes.chroma_http').ChromaHttpClient
    calls=[]
    def respond(request):
        calls.append(request)
        assert request.extensions['timeout']['read']==3.0
        return httpx.Response(200,json=123)
    config=Settings(_env_file=None,internal_token=TOKEN,chroma_host='127.0.0.1',probe_timeout_seconds=3)
    with httpx.Client(transport=httpx.MockTransport(respond)) as client:
        cls(config,client).heartbeat()
    assert str(calls[0].url).endswith('/api/v2/heartbeat')


def test_internal_store_credentials_never_follow_environment_proxy(monkeypatch):
    import threading
    from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
    cls=importlib.import_module('app.indexes.chroma_http').ChromaHttpClient
    seen=[]
    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            seen.append(self.headers.get('Authorization'));self.send_response(200);self.end_headers();self.wfile.write(b'123')
        def log_message(self,*args):pass
    server=ThreadingHTTPServer(('127.0.0.1',0),Handler);worker=threading.Thread(target=server.serve_forever,daemon=True);worker.start()
    monkeypatch.setenv('HTTP_PROXY','http://127.0.0.1:1');monkeypatch.setenv('ALL_PROXY','http://127.0.0.1:1');monkeypatch.setenv('NO_PROXY','')
    config=Settings(_env_file=None,internal_token=TOKEN,chroma_host='127.0.0.1',chroma_port=server.server_port,chroma_token='test-store-credential')
    client=cls(config)
    try:assert client.heartbeat()==123
    finally:client.close();server.shutdown();server.server_close();worker.join()
    assert seen==['Bearer test-store-credential']
