from uuid import UUID
from app.providers.http import ProviderError


def probe_name(probe_id):
    if str(UUID(probe_id))!=probe_id:raise ValueError('Canonical probe UUID required')
    return 'q0_probe_'+UUID(probe_id).hex


class ChromaStore:
    def __init__(self,config,client=None):
        self.config=config;self.client=client

    def connection(self):
        if self.client is None:
            from app.indexes.chroma_http import ChromaHttpClient
            self.client=ChromaHttpClient(self.config)
        return self.client

    def close(self):
        if self.client is not None and hasattr(self.client,'close'):self.client.close()

    def probe(self,mode,probe_id):
        name=probe_name(probe_id);client=self.connection()
        client.heartbeat();version=client.get_version()
        if mode=='READ_ONLY':return {'serverVersion':version}
        # CREATE, never get_or_create: an existing collection is never adopted/deleted.
        created=False
        try:
            try:
                col=client.create_collection(name=name,embedding_function=None,configuration={'hnsw':{'space':'cosine'}},metadata={'q0_probe':probe_id})
            except Exception:
                # CREATE may have committed before a transport error. Never adopt/delete an
                # unacknowledged collection; preserve its exact namespace for later investigation.
                error=ProviderError('PROBE_WRITE_UNCERTAIN');error.residual=name;raise error from None
            created=True
            col.add(ids=['q0-synthetic'],embeddings=[[1.0,0.0,0.0]],documents=['Synthetic probe only'])
            answer=col.query(query_embeddings=[[1.0,0.0,0.0]],n_results=1)
            if answer['ids']!=[['q0-synthetic']]:raise ProviderError('STORE_RESPONSE_INVALID')
            return {'serverVersion':version,'metricName':'cosine_distance','rawMetric':float(answer['distances'][0][0]),'cleaned':True}
        finally:
            if created:
                try:client.delete_collection(name=name)
                except Exception:
                    error=ProviderError('PROBE_CLEANUP_FAILED');error.residual=name;raise error from None
