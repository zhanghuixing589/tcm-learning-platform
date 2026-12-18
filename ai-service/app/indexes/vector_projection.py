"""Attempt-isolated vectors. No SQL success, activation, implicit embedding or HTTP installation.

seal's expected_batches must come from the fixed Java snapshot, never a client inventory.
All receipts are obtained from persisted readback; batch markers are not a READY flag.
"""
import hashlib
import math
import re
import struct
import time
from app.index_contracts import UpsertRequest, SealRequest, BatchReceipt, IndexReceipt, require_context
from app.index_manifest import canonical, digest
from app.providers.http import ProviderError


def config_manifest(c):
    return dict(contractVersion=2, namespace=c.index_namespace, providerCode=c.embedding_provider_code,
                embeddingModel=c.embedding_model, embeddingDimensions=c.embedding_dimensions,
                embeddingDistance=c.embedding_distance, chunkVersion=c.chunk_version,
                factTemplateVersion=c.fact_template_version, graphProjectionVersion=c.graph_projection_version)


def collection_name(namespace, generation):
    return 'q1v_' + digest([namespace, generation])


def vector_bytes(value, dimensions):
    if not isinstance(value, list) or len(value) != dimensions:
        raise ProviderError('VECTOR_INVALID')
    try:
        if any(type(x) not in (int, float) or not math.isfinite(x) for x in value):
            raise ValueError()
        packed = struct.pack('<' + 'f' * dimensions, *value)
        if not all(math.isfinite(x) for x in struct.unpack('<' + 'f' * dimensions, packed)):
            raise ValueError()
        return packed
    except (OverflowError, ValueError, struct.error):
        raise ProviderError('VECTOR_INVALID') from None


class VectorProjection:
    def __init__(self, settings, client, embedding, clock=time.monotonic):
        self.config=settings;self.client=client;self.embedding=embedding;self.clock=clock
        if not settings.embedding_model or not settings.embedding_dimensions:
            raise ProviderError('MODEL_NOT_CONFIGURED')
        self.manifest=config_manifest(settings);self.config_hash=digest(self.manifest)

    def _scope(self, request, authorized):
        try:
            require_context(request, authorized)
            key=authorized['storageKey']
            if not re.fullmatch(re.escape(self.config.index_namespace)+r'/g[1-9][0-9]{0,18}/a[a-f0-9]{32}/VECTOR', key):
                raise ValueError()
            if request['channel'] != 'VECTOR' or request['configHash'] != self.config_hash:
                raise ValueError()
        except (KeyError, ValueError, TypeError):
            raise ProviderError('VECTOR_CONTEXT_INVALID') from None
        return digest(key)

    def read_collection(self, generation):
        return self._collection(generation, create=False)

    def _collection(self, generation, create=True):
        name=collection_name(self.config.index_namespace, generation)
        metadata={'q1_config':self.config_hash,'q1_generation':generation,'q1_namespace':self.config.index_namespace,
                  'q1_dimensions':self.config.embedding_dimensions,'q1_distance':'cosine'}
        if create:
            col=self.client.create_collection(name, embedding_function=None, configuration={'hnsw':{'space':'cosine'}}, metadata=metadata, get_or_create=True)
        else:
            col=self.client.get_collection(name)
        if col.metadata != metadata:
            raise ProviderError('VECTOR_COLLECTION_CONFLICT')
        def spaces(value):
            if not isinstance(value,dict):return []
            return [v for k,v in value.items() if k=='space'] + [s for v in value.values() for s in spaces(v)]
        if set(spaces(col.configuration)) != {'cosine'}:
            raise ProviderError('VECTOR_COLLECTION_CONFLICT')
        return col

    def _deadline(self, deadline):
        if self.clock() >= deadline:raise ProviderError('VECTOR_EXECUTION_TIMEOUT')

    def _base(self, request, scope):
        return {'q1_scope':scope,'q1_context':digest({k:request[k] for k in ('jobId','attemptNo','generation','artifactId','channel','configHash','contentHash','factHash','batchCount')})}

    def _expected(self, request, scope):
        base=self._base(request, scope);result={}
        for chunk in request['chunks']:
            identity='v_'+digest([scope,chunk['chunkKey']])
            if identity in result:raise ProviderError('VECTOR_DUPLICATE_KEY')
            meta={**base,'q1_kind':'VECTOR','chunkKey':chunk['chunkKey'],'chunkHash':digest(chunk),'batchHash':request['batchHash'],
                  'resourceId':chunk['resourceId'],'revisionId':chunk['revisionId'],'evidenceId':chunk['evidenceId'],'quoteHash':chunk['quoteHash']}
            result[identity]=(chunk['text'],meta)
        return result

    def _rows(self, answer):
        try:
            keys=answer['ids'];arrays=[answer[k] for k in ('documents','metadatas','embeddings')]
            if not isinstance(keys,list) or len(set(keys)) != len(keys) or any(not isinstance(a,list) or len(a)!=len(keys) for a in arrays):raise ValueError()
            return {key:tuple(a[i] for a in arrays) for i,key in enumerate(keys)}
        except (KeyError,TypeError,ValueError):raise ProviderError('STORE_RESPONSE_INVALID') from None

    def _get(self, col, ids):
        rows={}
        for start in range(0,len(ids),16):
            page=ids[start:start+16];part=self._rows(col.get(ids=page,include=['documents','metadatas','embeddings']))
            if not set(part)<=set(page):raise ProviderError('VECTOR_FOREIGN_RECORD')
            rows.update(part)
        return rows

    def _verify(self, rows, expected, complete=True):
        if (complete and set(rows)!=set(expected)) or not set(rows)<=set(expected):raise ProviderError('VECTOR_RECORDS_INCOMPLETE')
        normalized=[]
        for identity,(document,metadata,vector) in sorted(rows.items()):
            text,meta=expected[identity]
            packed=vector_bytes(vector,self.config.embedding_dimensions);vector_hash=hashlib.sha256(packed).hexdigest()
            if document!=text or metadata!={**meta,'embeddingHash':vector_hash}:raise ProviderError('VECTOR_RECORD_MISMATCH')
            normalized.append({'id':identity,'documentHash':hashlib.sha256(text.encode()).hexdigest(),'metadata':metadata,'embeddingHash':vector_hash})
        return digest(normalized)

    def upsert(self, request, authorized):
        request=UpsertRequest.model_validate(request).model_dump(mode='json');scope=self._scope(request,authorized)
        if request['batchNo']!=authorized.get('batchNo') or request['batchHash']!=authorized.get('batchHash'):raise ProviderError('VECTOR_CONTEXT_INVALID')
        col=self._collection(request['generation']);expected=self._expected(request,scope);deadline=self.clock()+120
        marker='b_'+digest([scope,request['batchNo']]);old=self._get(col,[marker])
        if old and (old[marker][1].get('batchHash')!=request['batchHash'] or old[marker][1].get('q1_context')!=self._base(request,scope)['q1_context']):raise ProviderError('VECTOR_BATCH_CONFLICT')
        existing=self._get(col,list(expected));self._verify(existing,expected,bool(old))
        for identity,(text,metadata) in expected.items():
            self._deadline(deadline)
            if identity in existing:continue
            answer=self.embedding.embed(text)
            if answer.get('model')!=self.config.embedding_model or answer.get('dimensions')!=self.config.embedding_dimensions:raise ProviderError('EMBEDDING_RESPONSE_INVALID')
            packed=vector_bytes(answer['vector'],self.config.embedding_dimensions)
            vector=list(struct.unpack('<'+'f'*self.config.embedding_dimensions,packed))
            # An uncertain write is reconciled by readback before any future embedding request.
            try:col.upsert(ids=[identity],documents=[text],metadatas=[{**metadata,'embeddingHash':hashlib.sha256(packed).hexdigest()}],embeddings=[vector])
            except ProviderError:
                if not self._get(col,[identity]):raise
        rows=self._get(col,list(expected));result=self._verify(rows,expected)
        marker_meta={**self._base(request,scope),'q1_kind':'BATCH','batchNo':request['batchNo'],'batchHash':request['batchHash'],'resultDigest':result}
        if old and old[marker][1]!=marker_meta:raise ProviderError('VECTOR_BATCH_CONFLICT')
        if not old:col.upsert(ids=[marker],documents=[canonical(sorted(expected))],metadatas=[marker_meta],embeddings=[[1.0]+[0.0]*(self.config.embedding_dimensions-1)])
        receipt={k:request[k] for k in ('contractVersion','jobId','attemptNo','generation','artifactId','channel','configHash','contentHash','factHash','batchCount','batchNo','batchHash')}
        return BatchReceipt.model_validate({**receipt,'actualCount':len(expected),'resultDigest':result}).model_dump(mode='json')

    def seal(self, request, authorized, expected_batches):
        request=SealRequest.model_validate(request).model_dump(mode='json');scope=self._scope(request,authorized);deadline=self.clock()+120
        if len(expected_batches)!=request['batchCount'] or len(expected_batches)>8192:raise ProviderError('VECTOR_BATCHES_INCOMPLETE')
        col=self._collection(request['generation'],False);expected={};numbers=set();receipts=[]
        for raw in expected_batches:
            self._deadline(deadline);batch=UpsertRequest.model_validate(raw).model_dump(mode='json');require_context(batch,request)
            if batch['batchNo'] in numbers:raise ProviderError('VECTOR_BATCH_CONFLICT')
            numbers.add(batch['batchNo']);part=self._expected(batch,scope)
            if set(part)&set(expected):raise ProviderError('VECTOR_DUPLICATE_KEY')
            expected.update(part)
            if len(expected)>8192:raise ProviderError('VECTOR_RECORD_LIMIT')
            marker=self._get(col,['b_'+digest([scope,batch['batchNo']])])
            if len(marker)!=1:raise ProviderError('VECTOR_BATCHES_INCOMPLETE')
            doc,meta,_=next(iter(marker.values()))
            if meta!={**self._base(batch,scope),'q1_kind':'BATCH','batchNo':batch['batchNo'],'batchHash':batch['batchHash'],'resultDigest':self._verify(self._get(col,list(part)),part)} or doc!=canonical(sorted(part)):raise ProviderError('VECTOR_BATCH_CONFLICT')
            receipts.append({'batchNo':batch['batchNo'],'batchHash':batch['batchHash'],'actualCount':len(part),'resultDigest':meta['resultDigest']})
        if numbers!=set(range(1,request['batchCount']+1)):raise ProviderError('VECTOR_BATCHES_INCOMPLETE')
        markers=set();offset=0
        while True:
            self._deadline(deadline)
            answer=col.get(where={'$and':[{'q1_scope':scope},{'q1_kind':'BATCH'}]},limit=128,offset=offset,include=['metadatas'])
            ids=answer.get('ids')
            if not isinstance(ids,list) or any(not isinstance(k,str) for k in ids) or len(set(ids))!=len(ids) or markers.intersection(ids):raise ProviderError('STORE_RESPONSE_INVALID')
            markers.update(ids)
            if len(markers)>8192:raise ProviderError('VECTOR_RECORD_LIMIT')
            if len(ids)<128:break
            offset+=len(ids)
        if markers!={'b_'+digest([scope,n]) for n in numbers}:raise ProviderError('VECTOR_BATCH_CONFLICT')
        # Scan physical membership, not just expected IDs: extras or foreign attempt IDs cannot seal.
        rows={};offset=0
        while True:
            self._deadline(deadline)
            part=self._rows(col.get(where={'$and':[{'q1_scope':scope},{'q1_kind':'VECTOR'}]},limit=16,offset=offset,include=['documents','metadatas','embeddings']))
            if set(rows)&set(part):raise ProviderError('VECTOR_DUPLICATE_KEY')
            rows.update(part)
            if len(rows)>8192:raise ProviderError('VECTOR_RECORD_LIMIT')
            if len(part)<16:break
            offset+=len(part)
        self._verify(rows,expected)
        # Java can derive this root from its verified SQL batch receipts without receiving vectors.
        result=digest(sorted(receipts,key=lambda row:row['batchNo']))
        return IndexReceipt.model_validate({**request,'actualCount':len(rows),'counts':{},'resultDigest':result,'model':self.config.embedding_model,'dimensions':self.config.embedding_dimensions}).model_dump(mode='json')

    def remove(self, generation, storage_key):
        if not re.fullmatch(r'[A-Za-z0-9_-]{1,64}',generation) or not re.fullmatch(re.escape(self.config.index_namespace)+r'/g[1-9][0-9]{0,18}/a[a-f0-9]{32}/VECTOR',storage_key):raise ProviderError('VECTOR_CONTEXT_INVALID')
        try:col=self._collection(generation,False)
        except ProviderError as e:
            if e.code=='STORE_NOT_FOUND':return 'ABSENT'
            raise
        scope=digest(storage_key)
        col.delete(where={'q1_scope':scope})
        left=col.get(where={'q1_scope':scope},limit=1,include=['metadatas'])
        if left.get('ids')!=[]:raise ProviderError('VECTOR_DELETE_INCOMPLETE')
        return 'DELETED'
