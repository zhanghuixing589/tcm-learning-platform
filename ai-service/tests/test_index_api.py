import json
from pathlib import Path
from unittest.mock import Mock
from fastapi.testclient import TestClient
from app.core.settings import Settings
from app.main import create_app
from app.index_execution import LeaseError

TOKEN = 'synthetic-internal-token-for-testing-123456789'
RUN = '12345678-1234-1234-1234-123456789abc'
HEADERS = {'X-Internal-Token': TOKEN, 'X-Job-Run-Token': RUN}
FIXTURE = Path(__file__).resolve().parents[2] / 'contracts/fixtures/qa-index-v2/wire.json'


def app():
    return create_app(Settings(_env_file=None, internal_token=TOKEN))


def test_prebody_auth_and_actual_chunked_byte_limit():
    application = app()
    with TestClient(application) as client:
        for path in ('upsert', 'seal', 'remove'):
            url = '/internal/v2/indexes/' + path
            assert client.post(url, content=b'{' * 3000000).status_code == 401
            assert client.post(url, headers={'X-Internal-Token': TOKEN}, content=b'{').status_code == 404
            response = client.post(url, headers=HEADERS, content=iter([b'x' * 1048576, b'x' * 1048577]))
            assert response.status_code == 400
            assert TOKEN not in response.text and RUN not in response.text
            assert client.post(url, headers=HEADERS, json={'contractVersion': 1}).status_code == 400
            assert client.post(url, headers={**HEADERS, 'Content-Type': 'application/json'}, content=b'{').status_code == 400


def test_callback_is_required_and_no_fake_projection_success():
    application = app()
    application.state.index_callback = callback = Mock()
    cases = json.loads(FIXTURE.read_text(encoding='utf-8'))
    with TestClient(application) as client:
        for kind in ('upsert', 'seal', 'remove'):
            value = next(c['input'] for c in cases if c['valid'] and c['kind'] == kind)
            response = client.post('/internal/v2/indexes/' + kind, headers=HEADERS, json=value)
            assert response.status_code == 503
            assert response.json()['code'] == 'INDEX_EXECUTION_FAILED'
            callback.validate.assert_called_with(kind, value, RUN)
            callback.validate.side_effect = LeaseError('INDEX_LEASE_REJECTED')
            assert client.post('/internal/v2/indexes/' + kind, headers=HEADERS, json=value).status_code == 404
            callback.validate.side_effect = LeaseError('INDEX_CONTEXT_CONFLICT')
            assert client.post('/internal/v2/indexes/' + kind, headers=HEADERS, json=value).status_code == 409
            callback.validate.side_effect = None


def test_config_is_read_only_and_hides_credentials():
    with TestClient(app()) as client:
        assert client.get('/internal/v2/indexes/config').status_code == 401
        response = client.get('/internal/v2/indexes/config', headers=HEADERS)
        assert response.status_code == 200
        assert response.json()['data']['configured'] is False
        assert response.json()['data']['configHash'] is None
        assert TOKEN not in response.text and 'base_url' not in response.text
