"""Fixed backend callback transport. This module does not write a projection or commit a job."""
import re
from urllib.parse import urlsplit
import httpx
from app.index_contracts import require_context


class LeaseError(RuntimeError):
    pass


class IndexCallback:
    def __init__(self, settings, transport=None):
        parsed = urlsplit(settings.backend_url)
        if (parsed.scheme not in ('http', 'https') or not parsed.hostname or parsed.username or
                parsed.password or parsed.query or parsed.fragment or parsed.path not in ('', '/')):
            raise ValueError('Invalid fixed callback endpoint')
        self.base = settings.backend_url.rstrip('/')
        self.token = settings.internal_token.get_secret_value()
        self.transport = transport

    def validate(self, operation, request, run_token):
        job = request.get('jobId', '')
        if operation not in ('upsert', 'seal', 'remove') or not re.fullmatch(r'[1-9][0-9]{0,18}', job) or int(job) > 9223372036854775807:
            raise LeaseError('INDEX_CONTEXT_INVALID')
        if not isinstance(run_token, str) or not re.fullmatch(r'[a-f0-9-]{36}', run_token):
            raise LeaseError('INDEX_LEASE_INVALID')
        payload = {k: v for k, v in request.items() if k not in ('chunks', 'nodes', 'facts')}
        payload['operation'] = operation
        try:
            with httpx.Client(timeout=httpx.Timeout(60 if operation=="seal" else 5, connect=1), trust_env=False,
                              follow_redirects=False, transport=self.transport) as client:
                with client.stream('POST', self.base + '/internal/v1/index-jobs/' + job + '/validate',
                                   headers={'X-Internal-Token': self.token, 'X-Job-Run-Token': run_token}, json=payload) as response:
                    if response.status_code != 200:
                        if response.status_code == 409:
                            raise LeaseError('INDEX_CONTEXT_CONFLICT')
                        raise LeaseError('INDEX_LEASE_REJECTED' if response.status_code in (401, 403, 404) else 'INDEX_CALLBACK_UNAVAILABLE')
                    body = bytearray()
                    for chunk in response.iter_bytes():
                        body.extend(chunk)
                        if len(body) > (32*1024*1024 if operation=='seal' else 16384):
                            raise LeaseError('INDEX_CALLBACK_INVALID')
            import json
            envelope = json.loads(body)
            if envelope.get('code') != 'OK' or not isinstance(envelope.get('data'), dict):
                raise LeaseError('INDEX_CALLBACK_INVALID')
            authorized = envelope['data']
            if operation == 'remove':
                for key in ('jobId', 'attemptNo', 'generation', 'configHash', 'artifactIds'):
                    if type(request[key]) is not type(authorized.get(key)) or request[key] != authorized[key]:
                        raise LeaseError('INDEX_CONTEXT_INVALID')
            else:
                require_context(request, authorized)
                if operation == 'upsert' and any(request[key] != authorized.get(key) for key in ('batchNo', 'batchHash')):
                    raise LeaseError('INDEX_CONTEXT_INVALID')
            return authorized
        except LeaseError:
            raise
        except (httpx.HTTPError, ValueError, KeyError, TypeError):
            raise LeaseError('INDEX_CALLBACK_UNAVAILABLE') from None
