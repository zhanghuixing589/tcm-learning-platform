"""Dispatch only after Java has authorized the exact attempt and physical scope."""
from contextlib import ExitStack
import threading
import httpx
from app.index_contracts import RemovalReceipt
from app.indexes.chroma_http import ChromaHttpClient
from app.indexes.graph_projection import GraphProjection
from app.indexes.vector_projection import VectorProjection
from app.providers.embedding import EmbeddingProvider
from app.providers.http import ProviderError

_LOCKS = [threading.Lock() for _ in range(64)]


def execute(c,operation,request,authorized):
    with ExitStack() as stack:
        def projection(channel):
            if channel=='VECTOR':
                client=ChromaHttpClient(c)
                stack.callback(client.close)
                http=stack.enter_context(httpx.Client(trust_env=False,follow_redirects=False))
                return VectorProjection(c,client,EmbeddingProvider(c,http))
            if channel!='GRAPH' or not c.neo4j_uri:
                raise ProviderError('STORE_NOT_CONFIGURED')
            from neo4j import GraphDatabase
            driver=stack.enter_context(GraphDatabase.driver(c.neo4j_uri,auth=(c.neo4j_user,c.neo4j_password.get_secret_value()),
                    connection_timeout=c.probe_timeout_seconds,connection_acquisition_timeout=c.probe_timeout_seconds,
                    max_transaction_retry_time=0))
            return GraphProjection(c,driver)

        if operation=='remove':
            items=[]
            if sorted(x['artifactId'] for x in authorized['items'])!=sorted(request['artifactIds']):
                raise ProviderError('REMOVE_SCOPE_INVALID')
            for item in authorized['items']:
                try:
                    state=projection(item['channel']).remove(request['generation'],item['storageKey'])
                    error=None
                except Exception:
                    state,error='ERROR','INDEX_DELETE_FAILED'
                items.append(dict(artifactId=item['artifactId'],status=state,errorCode=error))
            return RemovalReceipt.model_validate({**{k:v for k,v in request.items() if k!='artifactIds'},'items':items}).model_dump(mode='json')

        with _LOCKS[hash(authorized['storageKey'])%len(_LOCKS)]:
            store=projection(request['channel'])
            if operation=='upsert':
                if isinstance(store,GraphProjection):
                    store.initialize()
                return store.upsert(request,authorized)
            return store.seal(request,authorized,authorized['expectedBatches'])
