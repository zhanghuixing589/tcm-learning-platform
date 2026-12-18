import pytest
from fastapi.testclient import TestClient
from app.core.settings import Settings
from app.main import create_app
from app.retrieval import Query, graph_query, search, digest, config_manifest, ContextChanged
from app.qa_contracts import RetrievalHit

C = Settings(_env_file=None, internal_token='t'*40, index_namespace='test_q2',
             embedding_model='synthetic',embedding_dimensions=1024,
             embedding_api_key='test',embedding_base_url='https://example.invalid')
PATH = '/internal/v1/retrieve'
HEADERS = {'X-Internal-Token':'t'*40}
BASE = dict(contractVersion=1,generation='g1',configHash=digest(config_manifest(C)),
            question='合成',channels=['GRAPH'],topK=5,templateId='NAME_LOOKUP',
            parameters={'canonicalName':"x') MATCH (n) RETURN n //"})
KEY = 'test_q2/g1/a'+'a'*32
BIND = dict(storageKey=KEY+'/GRAPH',artifactId='2')


def test_templates_are_closed():
    assert '$name' in graph_query('NAME_LOOKUP')
    assert '$resource' in graph_query('RELATED_KNOWLEDGE')
    assert 'CONTAINS' in graph_query('FORMULA_INGREDIENTS')
    with pytest.raises(KeyError):
        graph_query('MATCH (n)')


def test_auth_size_validation_and_empty_allowlist():
    with TestClient(create_app(C)) as client:
        assert client.post(PATH,content=b'{').status_code==401
        assert client.post(PATH,headers=HEADERS,content=b'x'*(2*1024*1024+1)).status_code==400
        for invalid in [dict(topK=True),dict(templateId='MATCH'),dict(parameters={'cypher':'x'}),
                        dict(question=' '),dict(channels=['GRAPH','GRAPH']),dict(channels=['X'])]:
            r=client.post(PATH,headers=HEADERS,json={**BASE,**invalid})
            assert r.status_code==400 and 'MATCH (n)' not in r.text
        assert client.post(PATH,headers=HEADERS,json=BASE).json()['data']['hits']==[]
        assert client.post(PATH,headers=HEADERS,json={**BASE,'configHash':'b'*64}).status_code==409


def test_untrusted_scopes_do_not_reach_provider(monkeypatch):
    monkeypatch.setattr('app.retrieval.graph',lambda *args:pytest.fail('foreign scope'))
    for bindings in [[BIND,BIND],[dict(BIND,storageKey=KEY+'/VECTOR')],
                     [dict(BIND,storageKey='foreign/g1/a'+'a'*32+'/GRAPH')]]:
        with pytest.raises(ValueError):
            search(C,Query(**BASE,bindings=bindings))
    with pytest.raises(ContextChanged):
        search(C,Query(**{**BASE,'configHash':'f'*64}))


def test_template_parameter_never_enters_cypher_and_failure_is_redacted(monkeypatch):
    def fail(c,q,scopes):
        assert q.parameters['canonicalName'] not in graph_query(q.templateId)
        assert scopes=={KEY+'/GRAPH':'2'}
        raise RuntimeError('internal-diagnostic')
    monkeypatch.setattr('app.retrieval.graph',fail)
    with TestClient(create_app(C)) as client:
        r=client.post(PATH,headers=HEADERS,json={**BASE,'bindings':[BIND]})
        assert r.status_code==503 and 'internal-diagnostic' not in r.text


def test_two_channels_keep_their_own_metrics(monkeypatch):
    def hits(channel):
        def fetch(c,q,scopes):
            return [RetrievalHit(artifactId=next(iter(scopes.values())),revisionId='1',evidenceId='3',
                segmentId=None,channel=channel,metricName='cosine_distance' if channel=='VECTOR' else 'NAME_LOOKUP',
                rawMetric=0.15 if channel=='VECTOR' else None,quoteHash='a'*64,text='fixture')]
        return fetch
    monkeypatch.setattr('app.retrieval.vector',hits('VECTOR'))
    monkeypatch.setattr('app.retrieval.graph',hits('GRAPH'))
    q=Query(**{**BASE,'channels':['GRAPH','VECTOR'],'topK':2},
            bindings=[BIND,dict(storageKey=KEY+'/VECTOR',artifactId='1')])
    assert [(h.artifactId,h.rawMetric) for h in search(C,q).hits]==[('1',0.15),('2',None)]
