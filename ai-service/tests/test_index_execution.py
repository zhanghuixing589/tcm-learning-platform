import json
from pathlib import Path
import httpx
import pytest
from app.core.settings import Settings
from app.index_execution import IndexCallback, LeaseError

TOKEN = 'synthetic-internal-token-for-testing-123456789'
RUN = '12345678-1234-1234-1234-123456789abc'


def request():
    cases = json.loads((Path(__file__).resolve().parents[2] / 'contracts/fixtures/qa-index-v2/wire.json').read_text(encoding='utf-8'))
    return next(c['input'] for c in cases if c['kind'] == 'upsert' and c['valid'])


def test_fixed_callback_sends_only_context_and_checks_authorized_identity(monkeypatch):
    value = request()
    monkeypatch.setenv('HTTP_PROXY', 'http://127.0.0.1:1')
    def respond(req):
        assert req.url.path == '/internal/v1/index-jobs/' + value['jobId'] + '/validate'
        payload = json.loads(req.content)
        assert payload['operation'] == 'upsert'
        assert not {'chunks', 'facts', 'nodes'} & payload.keys()
        assert req.headers['X-Job-Run-Token'] == RUN
        return httpx.Response(200, json={'code': 'OK', 'data': value})
    callback = IndexCallback(Settings(_env_file=None, internal_token=TOKEN), httpx.MockTransport(respond))
    assert callback.validate('upsert', value, RUN) == value
    callback.transport = httpx.MockTransport(lambda r: httpx.Response(200, json={'code': 'OK', 'data': {**value, 'attemptNo': 99}}))
    with pytest.raises(LeaseError):
        callback.validate('upsert', value, RUN)


@pytest.mark.parametrize('status', [302, 401, 404, 409, 500])
def test_redirect_and_upstream_errors_are_bounded_and_redacted(status):
    calls = []
    def respond(req):
        calls.append(req.url)
        return httpx.Response(status, headers={'Location': 'http://example.org/steal'}, text=TOKEN)
    callback = IndexCallback(Settings(_env_file=None, internal_token=TOKEN), httpx.MockTransport(respond))
    with pytest.raises(LeaseError) as error:
        callback.validate('upsert', request(), RUN)
    assert len(calls) == 1 and TOKEN not in str(error.value)


def test_callback_response_cap_and_endpoint_validation():
    for url in ('http://user:secret@example.org', 'http://example.org/path', 'http://example.org?url=bad', 'file:///tmp/backend'):
        with pytest.raises(ValueError):
            IndexCallback(Settings(_env_file=None, internal_token=TOKEN, backend_url=url))
    callback = IndexCallback(Settings(_env_file=None, internal_token=TOKEN), httpx.MockTransport(lambda r: httpx.Response(200, content=b'x' * 16385)))
    with pytest.raises(LeaseError, match='INDEX_CALLBACK_INVALID'):
        callback.validate('upsert', request(), RUN)
