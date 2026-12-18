import json
from fastapi.testclient import TestClient
from app.core.settings import Settings
from app.main import create_app
from app.providers.http import ProviderError

URL = '/internal/v1/generate-stream'
HEADERS = {'X-Internal-Token': 't'*40}
JOB = dict(runId='42', promptVersion='q3-v1', question='问题', history=[],
           evidence=[dict(key='C1', text='合成测试')])


def client():
    return TestClient(create_app(Settings(internal_token='t'*40)))


def test_private_and_strict():
    c = client()
    assert c.post(URL, json=JOB).status_code == 401
    for bad in [dict(runId=42), dict(evidence=[]), dict(model='override'), dict(history=[dict(system='x')])]:
        r = c.post(URL, headers=HEADERS, json={**JOB, **bad})
        assert r.status_code == 400 and '问题' not in r.text


def test_sse_binds_run_and_sanitizes_failure(monkeypatch):
    def fake(*args):
        yield dict(event='delta', text='合成')
        raise ProviderError('UPSTREAM_TIMEOUT')
    monkeypatch.setattr('app.generation_api.stream', fake)
    r = client().post(URL, headers=HEADERS, json=JOB)
    assert r.headers['cache-control'] == 'no-store'
    assert [json.loads(line[6:]) for line in r.text.splitlines() if line] == [
        dict(event='delta', text='合成', runId='42'), dict(event='error', code='UPSTREAM_TIMEOUT', runId='42')]
