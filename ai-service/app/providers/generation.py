from app.providers.http import ProviderError, post


class GenerationProvider:
    def __init__(self, settings, client): self.config=settings;self.client=client

    def smoke(self):
        c=self.config
        if not c.model_base_url or not c.model_api_key: raise ProviderError('MODEL_NOT_CONFIGURED')
        body=post(self.client,c.model_base_url+'/chat/completions',c.model_api_key,
            {'model':c.model_name,'messages':[{'role':'user','content':'Reply with OK. Synthetic connectivity test.'}], 'stream':False,'max_tokens':16},c.probe_timeout_seconds)
        try:
            text=body['choices'][0]['message']['content']
            if not isinstance(text,str) or not text.strip(): raise ValueError()
            usage=body.get('usage')
            safe_usage={k:v for k,v in usage.items() if k in ('prompt_tokens','completion_tokens','total_tokens') and type(v) is int and v>=0} if isinstance(usage,dict) else None
            return {'model':body.get('model') or c.model_name,'usage':safe_usage,'responded':True}
        except (KeyError,IndexError,TypeError,ValueError): raise ProviderError('GENERATION_RESPONSE_INVALID') from None
