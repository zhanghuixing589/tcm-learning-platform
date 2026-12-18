import json
import os
from pathlib import Path
import pytest
from app.index_manifest import batch_digest, digest, fact_digest
from app.indexes.vector_projection import config_manifest
from app.indexes.graph_projection import GraphProjection, project
from app.core.settings import Settings
from app.providers.http import ProviderError


def sample(relation='HAS_EFFECT', artifact='1'):
    cases = json.loads((Path(__file__).resolve().parents[2]/'contracts/fixtures/qa-index-v2/wire.json').read_text(encoding='utf8'))
    b = next(x['input'] for x in cases if x['valid'] and x['kind']=='upsert' and bool(x['input']['facts'])==bool(relation))
    c = Settings(_env_file=None, internal_token='x'*40, index_namespace=os.getenv('TCM_Q1_TEST_NAMESPACE','test_graph'),
                 neo4j_user='neo4j', neo4j_uri=os.getenv('Q1_TEST_BOLT','bolt://localhost:7687'), neo4j_password=os.getenv('Q1_TEST_PASS','synthetic'))
    if relation:
        b['facts'][0]['relationType']=relation
    b.update(channel='GRAPH',configHash=digest(config_manifest(c)),artifactId=artifact,batchNo=1,batchCount=1,factHash=fact_digest(b))
    b['batchHash']=batch_digest(b)
    auth={**b,'storageKey':c.index_namespace+'/g1/a'+artifact*32+'/GRAPH'}
    return c,b,auth


@pytest.mark.parametrize('rel',['CONTAINS','HAS_EFFECT','INDICATED_FOR','ENTERS_MERIDIAN','COMPATIBLE_WITH','RELATED_TO',None])
def test_graph_inventory(rel):
    c,b,a=sample(rel)
    nodes,edges=project([b],a['storageKey'])
    assert len(edges)==(3 if rel else 0)
    assert len(nodes)==len(b['nodes'])+1+len(b['facts'])
    assert project([b],sample(rel,'2')[2]['storageKey'])[0].keys().isdisjoint(nodes)
    if rel:
        with pytest.raises(ProviderError):
            project([b,b],a['storageKey'])


def test_invalid_or_foreign():
    c,b,a=sample()
    with pytest.raises(ValueError):
        GraphProjection(c,None).upsert(sample('X DELETE n')[1],a)
    with pytest.raises((ValueError,ProviderError)):
        GraphProjection(c,None).upsert(b,sample(artifact='2')[2])


def test_missing_endpoint_and_conflicting_parent():
    c,b,a=sample()
    b['nodes']=[]
    b['batchHash']=batch_digest(b)
    with pytest.raises((ValueError,ProviderError)):
        GraphProjection(c,None).upsert(b,a)
    _,b,a=sample()
    b['chunks'][-1]['parentQuoteHash']='0'*64
    with pytest.raises(ProviderError):
        project([b],a['storageKey'])


def late_graph_attempt(started, release):
    started.set()
    assert release.wait(90)
    return write_attempt('1')


def write_attempt(i):
    # A separate process, connection pool and transaction per attempt.
    from neo4j import GraphDatabase
    c,b,a=sample(artifact=i)
    with GraphDatabase.driver(c.neo4j_uri,auth=(c.neo4j_user,c.neo4j_password.get_secret_value())) as driver:
        g=GraphProjection(c,driver)
        assert g.upsert(b,a)==g.upsert(b,a)
        seal={k:v for k,v in b.items() if k not in ('batchNo','batchHash','nodes','chunks','facts')}
        assert g.seal(seal,a,[b])['counts']['sourceEdges']==1
        return seal


@pytest.mark.skipif(not os.getenv('Q1_TEST_BOLT') or os.getenv('TCM_Q1_STORE_TESTS')!='1',reason='isolated Neo4j')
def test_real_graph():
    from neo4j import GraphDatabase
    c,b,a=sample()
    assert c.index_namespace.startswith('q1test_')
    with GraphDatabase.driver(c.neo4j_uri,auth=(c.neo4j_user,c.neo4j_password.get_secret_value())) as driver:
        g=GraphProjection(c,driver)
        g.initialize()
        g.initialize()
        from concurrent.futures import ProcessPoolExecutor
        with ProcessPoolExecutor(2) as pool:
            first,_=pool.map(write_attempt,['1','2'])
        from app.retrieval import Query,search
        def lookup(request, auth, template):
            return search(c,Query(contractVersion=1,generation=request['generation'],configHash=request['configHash'],
                question='synthetic',channels=['GRAPH'],topK=5,templateId=template,
                parameters={'resourceId':request['facts'][0]['sourceResourceId']},
                bindings=[{'artifactId':request['artifactId'],'storageKey':auth['storageKey']}])).hits
        assert lookup(b,a,'RELATED_KNOWLEDGE')[0].text==b['facts'][0]['factKey']
        assert not lookup(b,a,'FORMULA_INGREDIENTS')
        _,formula,owner=sample('CONTAINS','4')
        for node in formula['nodes']:
            node['knowledgeType']='FORMULA' if node['revisionId']==formula['facts'][0]['sourceRevisionId'] else 'HERB'
        formula['factHash']=fact_digest(formula)
        formula['batchHash']=batch_digest(formula)
        owner.update(formula)
        g.upsert(formula,owner)
        assert lookup(formula,owner,'FORMULA_INGREDIENTS')[0].artifactId=='4'
        g.remove(formula['generation'],owner['storageKey'])
        # A successful first MERGE followed by a property conflict must roll back the entire transaction.
        _,other,auth=sample(artifact='3')
        atoms,_=project([other],auth['storageKey'])
        key=next(k for k,(label,_) in atoms.items() if label=='KnowledgeFactProjection')
        with driver.session(database=c.neo4j_database) as session:
            session.run('CREATE (:KnowledgeFactProjection {projectionKey:$key,scope:$scope,generation:$generation})',
                        key=key,scope=auth['storageKey'],generation=b['generation']).consume()
            with pytest.raises(ProviderError):
                g.upsert(other,auth)
            assert session.run('MATCH (n {scope:$scope}) RETURN count(n) AS total',scope=auth['storageKey']).single()['total']==1
        g.remove(b['generation'],auth['storageKey'])
        with driver.session(database=c.neo4j_database) as session:
            session.run('MATCH (n:KnowledgeFactProjection {scope:$scope})-[r:SOURCE]->() DELETE r',scope=a['storageKey']).consume()
        with pytest.raises(ProviderError):
            g.seal(first,a,[b])
        assert g.remove(b['generation'],a['storageKey'])=='DELETED'
        assert g.remove(b['generation'],a['storageKey'])=='ABSENT'
        # The old process resumes after B sealed, then cleanup A must preserve B.
        from multiprocessing import Manager
        with Manager() as signals, ProcessPoolExecutor(2) as pool:
            started,release=signals.Event(),signals.Event()
            old=pool.submit(late_graph_attempt,started,release)
            try:
                assert started.wait(90)
                current=pool.submit(write_attempt,'2').result(timeout=90)
            finally:
                release.set()
            old.result(timeout=90)
        _,second,scope=sample(artifact='2')
        assert g.remove(b['generation'],a['storageKey'])=='DELETED'
        assert g.seal(current,scope,[second])['counts']['sourceEdges']==1
        g.remove(b['generation'],scope['storageKey'])
