import importlib, importlib.util
import httpx
import pytest
from app.core.settings import Settings


def provider_module():
    assert importlib.util.find_spec('app.providers'), 'provider adapters not implemented'
    return importlib.import_module('app.providers.embedding')


def config():
    return Settings(_env_file=None,internal_token='test-internal-credential-12345678901234567890',
        embedding_base_url='https://embedding.example/v1',embedding_api_key='private-key',embedding_model='embed-test',embedding_dimensions=3)


@pytest.mark.parametrize('body',[
    {'data':[{'embedding':[1,2]}]}, {'data':[{'embedding':[1,float('nan'),3]}]},
    {'data':[{'embedding':[True,2,3]}]}, {'data':[]}, {'data':[{'embedding':[1,2,3]},{'embedding':[1,2,3]}]}
])
def test_embedding_rejects_wrong_dimensions_nonfinite_and_wrong_count(body):
    m=provider_module()
    with httpx.Client(transport=httpx.MockTransport(lambda r:httpx.Response(200,json=body))) as client:
        with pytest.raises(m.ProviderError): m.EmbeddingProvider(config(),client).embed('synthetic')


def test_embedding_uses_separate_credential_and_checks_real_dimension():
    m=provider_module()
    def respond(r):
        assert r.headers['authorization']=='Bearer private-key'
        assert str(r.url)=='https://embedding.example/v1/embeddings'
        return httpx.Response(200,json={'model':'actual-model','data':[{'embedding':[1,2,3]}]})
    with httpx.Client(transport=httpx.MockTransport(respond)) as client:
        assert m.EmbeddingProvider(config(),client).embed('synthetic')['dimensions']==3


@pytest.mark.parametrize('status,code',[(401,'UPSTREAM_AUTH_FAILED'),(429,'UPSTREAM_RATE_LIMITED'),(503,'UPSTREAM_UNAVAILABLE')])
def test_upstream_errors_are_classified_without_leaking_body(status,code):
    m=provider_module()
    with httpx.Client(transport=httpx.MockTransport(lambda r:httpx.Response(status,text='secret-body'))) as client:
        with pytest.raises(m.ProviderError) as e: m.EmbeddingProvider(config(),client).embed('synthetic')
        assert e.value.code==code and 'secret-body' not in str(e.value)


def test_generation_smoke_is_bounded_and_does_not_return_answer_body():
    from app.providers.generation import GenerationProvider
    import json
    c=Settings(_env_file=None,internal_token='test-internal-credential-12345678901234567890',model_base_url='https://generation.example/v1',model_api_key='generation-key')
    def respond(r):
        body=json.loads(r.content)
        assert body['max_tokens']==16 and body['stream'] is False
        assert r.headers['authorization']=='Bearer generation-key'
        return httpx.Response(200,json={'model':'actual-model','choices':[{'message':{'content':'private body'}}],'usage':{'prompt_tokens':3,'completion_tokens':1}})
    with httpx.Client(transport=httpx.MockTransport(respond)) as client:
        result=GenerationProvider(c,client).smoke()
        assert result['model']=='actual-model' and 'private body' not in str(result)


def test_embedding_timeout_is_explicit_without_automatic_retry():
    m=provider_module();calls=[]
    def respond(r):calls.append(r);raise httpx.ReadTimeout('secret transport details')
    with httpx.Client(transport=httpx.MockTransport(respond)) as client:
        with pytest.raises(m.ProviderError) as error:m.EmbeddingProvider(config(),client).embed('synthetic')
        assert error.value.code=='UPSTREAM_TIMEOUT' and len(calls)==1
