"""Q1 canonical wire bytes. Never normalize Unicode or include credentials."""
import hashlib
import json


def canonical(value):
    def normalize(v, field=None):
        if v is None or type(v) in (str, bool, int):
            if type(v) is int and not -9223372036854775808 <= v <= 9223372036854775807:
                raise ValueError('Integer outside signed BIGINT')
            if isinstance(v,str):v.encode('utf-8',errors='strict')
            return v
        if type(v) is dict:
            if any(type(k) is not str for k in v):raise ValueError('String keys required')
            for key in v:key.encode('utf-8',errors='strict')
            return {k:normalize(v[k],k) for k in sorted(v)}
        if type(v) is list:
            values=[normalize(x) for x in v]
            if field=='aliases':
                if any(type(x) is not str for x in values):raise ValueError('String aliases required')
                return sorted(set(values))
            if field in ('chunks','facts','nodes'):
                keys={'chunks':('chunkKey',),'facts':('factKey',),'nodes':('resourceId','revisionId')}[field]
                if any(type(x) is not dict or any(type(x.get(k)) is not str for k in keys) for x in values):raise ValueError('Missing business array key')
                return sorted(values,key=lambda x:tuple(x[k] for k in keys))
            return values
        raise ValueError('Canonical input forbids floats and arbitrary objects')
    return json.dumps(normalize(value),ensure_ascii=False,sort_keys=True,separators=(',',':'))


def digest(value):return hashlib.sha256(canonical(value).encode('utf-8')).hexdigest()


def content_digest(snapshot):return digest(snapshot)


def fact_digest(snapshot):return digest({k:snapshot[k] for k in ('facts','nodes')})


def batch_digest(value):
    return digest({k:value[k] for k in ('batchNo','batchCount','channel','contentHash','chunks','facts','nodes')})
