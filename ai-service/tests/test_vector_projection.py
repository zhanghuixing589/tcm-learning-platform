import copy,json,os,uuid
from pathlib import Path
import pytest
from app.core.settings import Settings
from app.index_manifest import digest,batch_digest
from app.indexes.vector_projection import VectorProjection,config_manifest,collection_name
from app.providers.http import ProviderError

def cfg(**kw):return Settings(_env_file=None,internal_token='synthetic-token-123456789012345678901234',embedding_base_url='https://example.invalid',embedding_api_key='test',embedding_model='synthetic',embedding_dimensions=1024,chroma_host='127.0.0.1',**kw)
def batch(c,artifact='1',attempt=1):
 cases=json.loads((Path(__file__).resolve().parents[2]/'contracts/fixtures/qa-index-v2/wire.json').read_text(encoding='utf-8'))
 b=copy.deepcopy(next(x['input'] for x in cases if x['kind']=='upsert' and x['valid']));b.update(channel='VECTOR',configHash=digest(config_manifest(c)),artifactId=artifact,attemptNo=attempt,batchNo=1,batchCount=1);b['batchHash']=batch_digest(b);return b
def auth(b,ns='tcm-rag'):return {**b,'storageKey':ns+'/g1/a'+('a' if b['artifactId']=='1' else 'b')*32+'/VECTOR'}
def seal(b):return {k:v for k,v in b.items() if k not in ('chunks','facts','nodes','batchNo','batchHash')}
class Embed:
 def __init__(self):self.calls=0;self.vector=[.1]*1024;self.model='synthetic'
 def embed(self,text):self.calls+=1;return dict(vector=self.vector,model=self.model,dimensions=1024)
class Col:
 def __init__(self,metadata):self.metadata=metadata;self.configuration={'hnsw':{'space':'cosine'}};self.rows={};self.uncertain=False;self.pages=[]
 def upsert(self,ids,documents,metadatas,embeddings):
  for i,k in enumerate(ids):self.rows[k]=(documents[i],copy.deepcopy(metadatas[i]),embeddings[i][:])
  if self.uncertain:self.uncertain=False;raise ProviderError('UPSTREAM_TIMEOUT')
 def get(self,ids=None,where=None,limit=None,offset=0,include=None):
  if include and 'embeddings' in include:assert (limit if limit is not None else len(ids))<=16
  def match(m,w):return all(match(m,x) for x in w['$and']) if '$and' in w else all(m.get(k)==v for k,v in w.items())
  keys=sorted(self.rows) if ids is None else [x for x in ids if x in self.rows]
  if where:keys=[x for x in keys if match(self.rows[x][1],where)]
  self.pages.append(limit if limit is not None else len(ids))
  if limit is not None:keys=keys[offset:offset+limit]
  return dict(ids=keys,documents=[self.rows[x][0] for x in keys],metadatas=[copy.deepcopy(self.rows[x][1]) for x in keys],embeddings=[self.rows[x][2][:] for x in keys])
 def delete(self,where):
  for k in list(self.rows):
   if all(self.rows[k][1].get(a)==b for a,b in where.items()):del self.rows[k]
class Client:
 def __init__(self):self.collections={}
 def create_collection(self,name,metadata,embedding_function,configuration,get_or_create):
  assert embedding_function is None and get_or_create and configuration=={'hnsw':{'space':'cosine'}}
  return self.collections.setdefault(name,Col(metadata))
 def get_collection(self,name):
  if name not in self.collections:raise ProviderError('STORE_NOT_FOUND')
  return self.collections[name]
def setup():
 c=cfg();b=batch(c);client=Client();e=Embed();return c,b,client,e,VectorProjection(c,client,e)
def test_replay_new_executor_and_seal():
 c,b,client,e,v=setup();receipt=v.upsert(b,auth(b));calls=e.calls
 assert VectorProjection(c,client,e).upsert(b,auth(b))==receipt and calls==e.calls
 assert v.seal(seal(b),auth(b),[b])['actualCount']==len(b['chunks'])
 assert max(v._collection(b['generation']).pages)<=128
def test_multiple_vector_pages_and_missing_batch():
 c,b,client,e,v=setup();b['chunks']=[{**b['chunks'][0],'chunkKey':'page_'+str(i)} for i in range(33)];b['batchHash']=batch_digest(b)
 v.upsert(b,auth(b));assert v.seal(seal(b),auth(b),[b])['actualCount']==33
 assert max(v._collection(b['generation']).pages)<=128
 with pytest.raises(ProviderError):v.seal(seal(b),auth(b),[])
def test_actual_distance_configuration_is_checked():
 c,b,client,e,v=setup();col=v._collection(b['generation']);col.configuration={'hnsw':{'space':'l2'}}
 with pytest.raises(ProviderError,match='VECTOR_COLLECTION_CONFLICT'):v.upsert(b,auth(b))
def test_two_batch_root_is_reconstructible_from_receipts_and_order_independent():
 c,a,client,e,v=setup();a['batchCount']=2;a['batchHash']=batch_digest(a);b=copy.deepcopy(a);b['batchNo']=2;b['chunks'][0]['chunkKey']='second';b['batchHash']=batch_digest(b)
 receipts=[v.upsert(x,auth(x)) for x in (a,b)]
 expected=digest([{k:x[k] for k in ('batchNo','batchHash','actualCount','resultDigest')} for x in receipts])
 assert v.seal(seal(a),auth(a),[b,a])['resultDigest']==expected
@pytest.mark.parametrize('bad',['dimension','nan','overflow','model'])
def test_invalid_embedding(bad):
 c,b,client,e,v=setup()
 if bad=='dimension':e.vector=[1.]
 if bad=='nan':e.vector=[float('nan')]*1024
 if bad=='overflow':e.vector=[1e300]*1024
 if bad=='model':e.model='foreign'
 with pytest.raises(ProviderError):v.upsert(b,auth(b))
 assert not v._collection(b['generation']).rows
def test_config_and_context():
 c,b,client,e,v=setup();v.upsert(b,auth(b));other=cfg(fact_template_version='other');changed=batch(other)
 with pytest.raises(ProviderError,match='VECTOR_COLLECTION_CONFLICT'):VectorProjection(other,client,e).upsert(changed,auth(changed))
 for key in ('jobId','artifactId','attemptNo','configHash'):
  a=auth(b);a[key]=99 if key=='attemptNo' else '99'
  with pytest.raises(ProviderError):v.upsert(b,a)
def test_uncertain_write_and_partial_resume():
 c,b,client,e,v=setup();col=v._collection(b['generation']);col.uncertain=True;v.upsert(b,auth(b));calls=e.calls;assert calls==len(b['chunks'])
 del col.rows[next(k for k in col.rows if k.startswith('b_'))]
 del col.rows[next(k for k in col.rows if k.startswith('v_'))];v.upsert(b,auth(b));assert e.calls==calls+1
def test_verified_batch_with_missing_data_does_not_charge_again():
 c,b,client,e,v=setup();v.upsert(b,auth(b));calls=e.calls;col=v._collection(b['generation']);del col.rows[next(k for k in col.rows if k.startswith('v_'))]
 with pytest.raises(ProviderError,match='VECTOR_RECORDS_INCOMPLETE'):v.upsert(b,auth(b))
 assert e.calls==calls
@pytest.mark.parametrize('bad',['missing','extra','vector','document','foreign','marker','extraMarker'])
def test_seal_refuses_corrupt_store(bad):
 c,b,client,e,v=setup();v.upsert(b,auth(b));col=v._collection(b['generation']);k=next(x for x in col.rows if x.startswith('v_'))
 if bad=='missing':del col.rows[k]
 if bad=='extra':col.rows['v_extra']=copy.deepcopy(col.rows[k])
 if bad=='vector':col.rows[k][2][0]=9.
 if bad=='document':col.rows[k]=('bad',col.rows[k][1],col.rows[k][2])
 if bad=='foreign':col.rows['v_foreign']=col.rows.pop(k)
 if bad=='marker':del col.rows[next(x for x in col.rows if x.startswith('b_'))]
 if bad=='extraMarker':col.rows['b_foreign']=copy.deepcopy(col.rows[next(x for x in col.rows if x.startswith('b_'))])
 with pytest.raises(ProviderError):v.seal(seal(b),auth(b),[b])
def test_batch_conflict_before_embedding_and_exact_delete():
 c,a,client,e,v=setup();b=batch(c,'2',2);v.upsert(a,auth(a));v.upsert(b,auth(b));calls=e.calls
 bad=copy.deepcopy(a);bad['chunks'][0]['chunkKey']='changed';bad['batchHash']=batch_digest(bad)
 with pytest.raises(ProviderError):v.upsert(bad,auth(bad))
 assert e.calls==calls;v.remove(a['generation'],auth(a)['storageKey']);assert v.seal(seal(b),auth(b),[b])['actualCount']==len(b['chunks'])
def test_fact_projection_preserves_generated_text_separate_from_quote():
 c,b,client,e,v=setup();cases=json.loads((Path(__file__).resolve().parents[2]/'contracts/fixtures/qa-index-v2/wire.json').read_text(encoding='utf-8'))
 b=copy.deepcopy(next(x['input'] for x in cases if x['kind']=='upsert' and x['valid'] and x['input']['facts']));b.update(channel='VECTOR',configHash=v.config_hash);b['batchHash']=batch_digest(b)
 v.upsert(b,auth(b));fact=next(x for x in b['chunks'] if x['kind']=='FACT')
 assert fact['text']!=fact['quoteText'];assert fact['text'] in [row[0] for row in v._collection(b['generation']).rows.values()]
def test_http_cap_and_explicit_embeddings():
 import httpx
 from app.indexes.chroma_http import ChromaHttpClient,HttpCollection
 with httpx.Client(transport=httpx.MockTransport(lambda r:httpx.Response(200,content=b'x'*(1024*1024+1)))) as t:
  with pytest.raises(ProviderError):ChromaHttpClient(cfg(),t).heartbeat()
 with pytest.raises(ValueError):HttpCollection(None,'/never').upsert(ids=['x'],documents=['text'])
 with pytest.raises(ValueError):HttpCollection(None,'/never').delete()
def delayed_vector_attempt(a,started,release):
 from app.indexes.chroma_http import ChromaHttpClient
 ns=os.environ['TCM_Q1_TEST_NAMESPACE']
 assert ns.startswith('q1test_')
 c=cfg(index_namespace=ns,chroma_port=int(os.environ['TCM_Q1_CHROMA_PORT']))
 client=ChromaHttpClient(c)
 try:
  v=VectorProjection(c,client,Embed())
  started.set()
  assert release.wait(90)
  return v.upsert(a,auth(a,ns))['actualCount']
 finally:
  client.close()


@pytest.mark.skipif(os.environ.get('TCM_Q1_STORE_TESTS')!='1',reason='Explicit isolated real Chroma only')
def test_real_attempts_replay_readback_and_delete():
 from app.indexes.chroma_http import ChromaHttpClient
 ns=os.environ['TCM_Q1_TEST_NAMESPACE'];assert ns.startswith('q1test_');c=cfg(index_namespace=ns,chroma_port=int(os.environ['TCM_Q1_CHROMA_PORT']));client=ChromaHttpClient(c)
 a=batch(c);b=batch(c,'2',2);a['generation']=b['generation']='g_'+uuid.uuid4().hex;name=collection_name(ns,a['generation']);v=VectorProjection(c,client,Embed())
 try:
  from concurrent.futures import ProcessPoolExecutor
  from multiprocessing import Manager
  with Manager() as signals, ProcessPoolExecutor(1) as pool:
   started,release=signals.Event(),signals.Event()
   late=pool.submit(delayed_vector_attempt,a,started,release)
   try:
    assert started.wait(90)
    v.upsert(b,auth(b,ns))
    assert v.seal(seal(b),auth(b,ns),[b])['actualCount']==len(b['chunks'])
   finally:
    release.set()
   assert late.result(timeout=90)==len(a['chunks'])
  assert v.upsert(a,auth(a,ns))['actualCount']==len(a['chunks'])
  assert client.get_collection(name).count()==2*(len(a['chunks'])+1)
  assert v.seal(seal(a),auth(a,ns),[a])['actualCount']==len(a['chunks'])
  v.remove(a['generation'],auth(a,ns)['storageKey']);assert v.seal(seal(b),auth(b,ns),[b])['actualCount']==len(b['chunks'])
 finally:
  try:
   if client.get_collection(name).metadata.get('q1_namespace')==ns:client.delete_collection(name)
  finally:client.close()
