import httpx


class ProviderError(RuntimeError):
    def __init__(self, code):
        self.code=code
        super().__init__(code)


def post(client, url, key, payload, timeout):
    try:
        response=client.post(url,headers={'Authorization':'Bearer '+key.get_secret_value()},json=payload,timeout=timeout)
        if response.status_code in (401,403): raise ProviderError('UPSTREAM_AUTH_FAILED')
        if response.status_code==429: raise ProviderError('UPSTREAM_RATE_LIMITED')
        if response.status_code>=400: raise ProviderError('UPSTREAM_UNAVAILABLE')
        if len(response.content)>1024*1024: raise ProviderError('UPSTREAM_RESPONSE_INVALID')
        return response.json()
    except httpx.TimeoutException: raise ProviderError('UPSTREAM_TIMEOUT') from None
    except (httpx.HTTPError,ValueError): raise ProviderError('UPSTREAM_RESPONSE_INVALID') from None
