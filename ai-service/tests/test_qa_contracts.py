import importlib
import importlib.util
import json
from pathlib import Path
import pytest

FIXTURES = Path(__file__).resolve().parents[2] / 'contracts/fixtures/qa-v1/upsert.json'


def test_upsert_fixture_contract():
    assert importlib.util.find_spec('app.qa_contracts'), 'QA contract is not implemented'
    model = importlib.import_module('app.qa_contracts').UpsertRequest
    for case in json.loads(FIXTURES.read_text(encoding='utf-8')):
        if case['valid']:
            parsed = model.model_validate(case['input'])
            assert parsed.model_dump(by_alias=True, mode='json') == case['input'], case['name']
        else:
            with pytest.raises(ValueError, match='.'):
                model.model_validate(case['input'])


@pytest.mark.parametrize('kind,model_name',[('remove','RemoveRequest'),('retrieve','RetrieveRequest'),('index-result','IndexResult'),('remove-result','RemovalResult'),('retrieve-result','RetrievalResult')])
def test_other_routes_share_exact_contract_fixtures(kind,model_name):
    module=importlib.import_module('app.qa_contracts')
    assert hasattr(module,model_name), 'Additional internal types not implemented'
    model=getattr(module,model_name)
    for case in json.loads((FIXTURES.parent/(kind+'.json')).read_text(encoding='utf-8')):
        if case['valid']: assert model.model_validate(case['input']).model_dump(mode='json')==case['input']
        else:
            with pytest.raises(ValueError):model.model_validate(case['input'])
