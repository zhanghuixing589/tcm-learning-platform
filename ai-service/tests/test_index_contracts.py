import importlib
import json
from pathlib import Path
import pytest

FIXTURES=Path(__file__).resolve().parents[2]/'contracts/fixtures/qa-index-v2'

def test_wire_fixtures():
    module=importlib.import_module('app.index_contracts')
    for case in json.loads((FIXTURES/'wire.json').read_text(encoding='utf-8')):
        model=module.MODELS[case['kind']]
        if case['valid']:
            assert model.model_validate(case['input']).model_dump(mode='json')==case['input'],case['name']
        else:
            with pytest.raises(ValueError):model.model_validate(case['input'])

def test_canonical_bytes_and_hashes():
    module=importlib.import_module('app.index_manifest')
    for case in json.loads((FIXTURES/'canonical.json').read_text(encoding='utf-8')):
        assert module.canonical(case['input'])==case['canonical']
        assert module.digest(case['input'])==case['hash']
        if 'contentHash' in case:
            assert module.content_digest(case['input'])==case['contentHash']
            assert module.fact_digest(case['input'])==case['factHash']
    with pytest.raises(ValueError):module.canonical({'bad':1.5})
    with pytest.raises(ValueError):module.canonical('\ud800')
    with pytest.raises(ValueError):module.canonical({'\ud800':1})

def test_context_fence():
    module=importlib.import_module('app.index_contracts')
    request=json.loads((FIXTURES/'wire.json').read_text(encoding='utf-8'))[0]['input']
    module.require_context(request,request)
    for key in ['artifactId','jobId','attemptNo','generation','channel','configHash','contentHash','factHash','batchCount']:
        with pytest.raises(ValueError):module.require_context(request,{**request,key:99 if key in ('attemptNo','batchCount') else 'foreign'})

def test_oversized_valid_individual_quotes_reject_whole_batch():
    import copy
    from hashlib import sha256
    from app.index_manifest import batch_digest
    module=importlib.import_module('app.index_contracts')
    batch=copy.deepcopy(json.loads((FIXTURES/'wire.json').read_text(encoding='utf-8'))[1]['input'])
    quote='\u6c49'*20000
    chunk={**batch['chunks'][1],'quoteText':quote,'quoteHash':sha256(quote.encode()).hexdigest()}
    batch['chunks']=[{**chunk,'chunkKey':'f'+str(i)} for i in range(64)]
    batch['batchHash']=batch_digest(batch)
    with pytest.raises(ValueError,match='Batch limit'):module.UpsertRequest.model_validate(batch)
