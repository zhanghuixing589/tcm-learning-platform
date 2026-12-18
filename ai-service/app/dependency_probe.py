"""Explicit, bounded dependency probes; GET capabilities is side-effect free."""
from datetime import datetime,timezone
import threading
import time
import httpx
from app.providers.http import ProviderError


class ProbeBusy(RuntimeError): pass


class DependencyProbe:
    def __init__(self,config,adapters=None,clock=time.monotonic):
        self.config=config;self.adapters=adapters;self.clock=clock;self.cache={};self.lock=threading.Lock()

    def configured(self,component):
        c=self.config
        return {'generation':bool(c.model_base_url and c.model_api_key), 'embedding':bool(c.embedding_base_url),
                'chroma':bool(c.chroma_host),'graph':bool(c.neo4j_uri)}[component]

    def state(self,component):
        configured=self.configured(component)
        state={'configured':configured,'dependencyStatus':'UNKNOWN','checkedAt':None,
               'code':'PROBE_REQUIRED' if configured else ('MODEL_NOT_CONFIGURED' if component in ('embedding','generation') else 'DEPENDENCY_NOT_CONFIGURED')}
        cached=self.cache.get(component)
        if cached:
            stamp,value=cached;state={**state,**value}
            if self.clock()-stamp>self.config.probe_ttl_seconds: state={**state,'dependencyStatus':'STALE','code':'PROBE_EXPIRED'}
        return state

    def capabilities(self):
        result={}
        for component,label in [('embedding','embedding'),('chroma','vectorIndex'),('graph','graph'),('generation','generation')]:
            state=self.state(component)
            if component=='generation':
                result[label]={**state,'implemented':True,'available':False,'dependencyCode':state['code'],
                               'code':state['code']}
                continue
            result[label]={**state,'available':False,'dependencyCode':state['code'],'code':'NOT_IMPLEMENTED' if (component=='generation' and self.config.model_api_key) or state['configured'] else state['code']}
        return result

    def run(self,components,mode,probe_id):
        if not self.lock.acquire(blocking=False):raise ProbeBusy()
        result={}
        try:
            for component in components:
                started=self.clock();value=self.state(component)
                value={**value,'checkedAt':datetime.now(timezone.utc).isoformat(),'mode':mode}
                try:
                    if not self.configured(component):
                        value.update(dependencyStatus='FAILED',code='MODEL_NOT_CONFIGURED' if component in ('generation','embedding') else 'DEPENDENCY_NOT_CONFIGURED')
                    elif mode=='READ_ONLY' and component in ('generation','embedding'):
                        value.update(dependencyStatus='UNKNOWN',code='MODEL_CALL_REQUIRED')
                    else:
                        info=self.adapters[component](mode,probe_id) if self.adapters is not None else self.call(component,mode,probe_id)
                        value.update(info,dependencyStatus='READY',code='OK')
                except ProviderError as error:
                    value.update(dependencyStatus='FAILED',code=error.code)
                    if hasattr(error,'residual'):value['residual']=error.residual
                except Exception: value.update(dependencyStatus='FAILED',code='DEPENDENCY_UNAVAILABLE')
                value['latencyMs']=max(0,int((self.clock()-started)*1000))
                self.cache[component]=(self.clock(),value.copy());result[component]=value
            return result
        finally:self.lock.release()

    def call(self,component,mode,probe_id):
        if component in ('embedding','generation'):
            with httpx.Client(timeout=self.config.probe_timeout_seconds,follow_redirects=False) as client:
                if component=='embedding':
                    from app.providers.embedding import EmbeddingProvider
                    result=EmbeddingProvider(self.config,client).embed('Synthetic connectivity test. 合成学习测试。')
                    return {k:v for k,v in result.items() if k!='vector'}
                from app.providers.generation import GenerationProvider
                return GenerationProvider(self.config,client).smoke()
        if component=='chroma':
            from app.indexes.chroma_store import ChromaStore
            store=ChromaStore(self.config)
            try:return store.probe(mode,probe_id)
            finally:store.close()
        from app.indexes.graph_store import GraphStore
        return GraphStore(self.config).probe(mode,probe_id)
