import json
import httpx
import pytest
from app.core.settings import Settings
from app.providers.generation_stream import messages, stream
from app.providers.http import ProviderError

C = Settings(_env_file=None, internal_token='t'*40, model_base_url='https://example.invalid', model_api_key='synthetic')
E = [{'key':'C1','text':'合成证据'}]

def run(lines):
    content=''.join('data: '+(line if isinstance(line,str) else json.dumps(line))+'\n\n' for line in lines)
    with httpx.Client(transport=httpx.MockTransport(lambda req: httpx.Response(200,content=content))) as client:
        return list(stream(C,client,'问题',[],E))

def delta(text=None,reason=None):
    return {'choices':[{'index':0,'delta':{'content':text},'finish_reason':reason}]}

def test_context_retains_whole_recent_pairs_and_unicode_question():
    history=[{'user':'旧'*4000,'assistant':'旧'*4000},{'user':'新😀','assistant':'新回答'}]
    result=messages('😀'*4000,history,E)
    assert [x['role'] for x in result]==['system','user','assistant','user']
    assert result[1]['content']=='新😀'
    assert json.loads(result[-1]['content'])['evidence']==E

@pytest.mark.parametrize('evidence',[[],[{'key':'C2','text':'x'}],[{'key':'C1','text':''}],[{'key':'C1','text':'x','revisionId':'forged'}]])
def test_evidence_is_required_and_keys_are_server_ordered(evidence):
    with pytest.raises(ProviderError): messages('问题',[],evidence)

def test_valid_stream_preserves_split_unicode_and_safe_usage():
    events=run([delta('合成'),delta('答案 [C1]'),delta(reason='stop'),{'choices':[],'usage':{'prompt_tokens':8,'completion_tokens':4,'total_tokens':12,'secret':'hidden'}},'[DONE]'])
    assert [e['event'] for e in events]==['delta','delta','done']
    assert events[-1]['usage']=={'prompt_tokens':8,'completion_tokens':4,'total_tokens':12}

@pytest.mark.parametrize('lines',[
    [delta('partial')], [delta('partial'),'[DONE]'],
    [delta('partial'),delta(reason='length'),'[DONE]'],
    [delta('partial'),delta(reason='stop'),delta('late'),'[DONE]'],
    [{'error':{'message':'private'} }], ['invalid json'],
    [delta('partial'),delta(reason='stop'),{'usage':{'total_tokens':True}},'[DONE]'],
    [delta('x'*16001)],
])
def test_bad_or_truncated_stream_never_succeeds(lines):
    with pytest.raises(ProviderError) as error: run(lines)
    assert 'private' not in str(error.value)

def test_unterminated_large_line_is_bounded():
    with httpx.Client(transport=httpx.MockTransport(lambda req: httpx.Response(200,content=b'x'*70000))) as client:
        with pytest.raises(ProviderError, match='GENERATION_RESPONSE_INVALID'):
            list(stream(C,client,'问题',[],E))


@pytest.mark.parametrize('answer',['没有引用','伪造 [C2]','伪造 [C01]'])
def test_unknown_or_absent_citation_cannot_complete(answer):
    with pytest.raises(ProviderError,match='GENERATION_CITATION_INVALID'):
        run([delta(answer),delta(reason='stop'),'[DONE]'])

@pytest.mark.parametrize('status,code',[(401,'UPSTREAM_AUTH_FAILED'),(429,'UPSTREAM_RATE_LIMITED'),(500,'UPSTREAM_UNAVAILABLE')])
def test_upstream_errors_are_sanitized(status,code):
    with httpx.Client(transport=httpx.MockTransport(lambda req: httpx.Response(status,content='secret body'))) as client:
        with pytest.raises(ProviderError,match=code): list(stream(C,client,'问题',[],E))

def test_timeout_is_sanitized():
    def fail(request): raise httpx.ReadTimeout('private URL')
    with httpx.Client(transport=httpx.MockTransport(fail)) as client:
        with pytest.raises(ProviderError,match='^UPSTREAM_TIMEOUT$'): list(stream(C,client,'问题',[],E))
