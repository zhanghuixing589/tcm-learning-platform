"""Small Chroma REST v2 client. All network calls have an explicit timeout and body cap."""
import json
from urllib.parse import quote
from uuid import UUID
import httpx
from app.providers.http import ProviderError


class ChromaHttpClient:
    def __init__(self,config,client=None):
        self.config=config;self.owns_client=client is None
        self.client=client or httpx.Client(follow_redirects=False,trust_env=False)
        c=config
        self.base=f"{'https' if c.chroma_ssl else 'http'}://{c.chroma_host}:{c.chroma_port}/api/v2"
        self.collections=f'/tenants/{quote(c.chroma_tenant,safe="")}/databases/{quote(c.chroma_database,safe="")}/collections'

    def request(self,method,path,payload=None):
        headers={'Authorization':'Bearer '+self.config.chroma_token.get_secret_value()} if self.config.chroma_token else {}
        try:
            with self.client.stream(method,self.base+path,json=payload,headers=headers,timeout=self.config.probe_timeout_seconds) as response:
                if response.status_code in (401,403):raise ProviderError('UPSTREAM_AUTH_FAILED')
                if response.status_code==429:raise ProviderError('UPSTREAM_RATE_LIMITED')
                if response.status_code==404:raise ProviderError('STORE_NOT_FOUND')
                if response.status_code>=400:raise ProviderError('UPSTREAM_UNAVAILABLE')
                chunks=[];total=0
                for chunk in response.iter_bytes():
                    total+=len(chunk)
                    if total>1024*1024:raise ProviderError('STORE_RESPONSE_INVALID')
                    chunks.append(chunk)
                data=b''.join(chunks)
                return json.loads(data) if data.strip() else None
        except httpx.TimeoutException:raise ProviderError('UPSTREAM_TIMEOUT') from None
        except (httpx.HTTPError,ValueError):raise ProviderError('STORE_RESPONSE_INVALID') from None

    def heartbeat(self):return self.request('GET','/heartbeat')
    def get_version(self):return self.request('GET','/version')

    def create_collection(self,name,embedding_function,configuration,metadata,get_or_create=False):
        if embedding_function is not None:raise ValueError('Only explicit embeddings are allowed')
        data=self.request('POST',self.collections,{'name':name,'configuration':configuration,'metadata':metadata,'get_or_create':get_or_create})
        try:identity=str(UUID(data['id']))
        except (KeyError,TypeError,ValueError):raise ProviderError('STORE_RESPONSE_INVALID') from None
        return HttpCollection(self,self.collections+'/'+identity,data.get('metadata'),data.get('configuration_json',data.get('configuration')))

    def get_collection(self,name):
        data=self.request('GET',self.collections+'/'+quote(name,safe=''))
        try:identity=str(UUID(data['id']))
        except (KeyError,TypeError,ValueError):raise ProviderError('STORE_RESPONSE_INVALID') from None
        return HttpCollection(self,self.collections+'/'+identity,data.get('metadata'),data.get('configuration_json',data.get('configuration')))

    def delete_collection(self,name):return self.request('DELETE',self.collections+'/'+quote(name,safe=''))
    def close(self):
        if self.owns_client:self.client.close()


class HttpCollection:
    def __init__(self,client,path,metadata=None,configuration=None):self.client=client;self.path=path;self.metadata=metadata;self.configuration=configuration
    def add(self,**payload):return self.client.request('POST',self.path+'/add',payload)
    def query(self,**payload):return self.client.request('POST',self.path+'/query',{**payload,'include':['distances']})
    def get(self,**payload):return self.client.request('POST',self.path+'/get',payload)
    def count(self):
        value=self.client.request('GET',self.path+'/count')
        if type(value) is not int or value<0:raise ProviderError('STORE_RESPONSE_INVALID')
        return value
    def upsert(self,**payload):
        if 'embeddings' not in payload:raise ValueError('Explicit embeddings required')
        return self.client.request('POST',self.path+'/upsert',payload)
    def delete(self,**payload):
        if not payload.get('ids') and not payload.get('where'):raise ValueError('Exact removal scope required')
        return self.client.request('POST',self.path+'/delete',payload)
