import math
from app.providers.http import ProviderError, post


class EmbeddingProvider:
    def __init__(self, settings, client): self.config=settings; self.client=client

    def embed(self, text):
        c=self.config
        if not c.embedding_base_url or not c.embedding_api_key: raise ProviderError('MODEL_NOT_CONFIGURED')
        body=post(self.client,c.embedding_base_url+'/embeddings',c.embedding_api_key,
                  {'model':c.embedding_model,'input':[text],'dimensions':c.embedding_dimensions},c.probe_timeout_seconds)
        try:
            data=body['data']
            if len(data)!=1: raise ValueError()
            v=data[0]['embedding']
            if not isinstance(v,list) or len(v)!=c.embedding_dimensions or any(type(x) not in (int,float) or not math.isfinite(x) for x in v):
                raise ValueError()
            return {'vector':v,'dimensions':len(v),'model':body.get('model') or c.embedding_model}
        except (KeyError,TypeError,ValueError): raise ProviderError('EMBEDDING_RESPONSE_INVALID') from None
