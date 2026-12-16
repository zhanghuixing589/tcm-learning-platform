import pytest
from pydantic import ValidationError
from app.core.settings import Settings

TOKEN='test-internal-credential-12345678901234567890'


def test_optional_dependencies_do_not_break_parsing():
    c=Settings(_env_file=None,internal_token=TOKEN)
    assert hasattr(c,'embedding_dimensions'), 'QA settings not implemented'
    assert c.embedding_dimensions is None
    assert c.model_api_key is None


@pytest.mark.parametrize('values',[
    {'embedding_dimensions':0}, {'embedding_base_url':'file:///secret'},
    {'model_base_url':'http://example.org/#fragment'}, {'probe_timeout_seconds':0},
    {'embedding_model':'model-only'}, {'chroma_port':0}
])
def test_invalid_or_partial_explicit_configuration_is_rejected(values):
    with pytest.raises(ValidationError): Settings(_env_file=None,internal_token=TOKEN,**values)


def test_provider_credentials_are_independent_and_redacted():
    c=Settings(_env_file=None,internal_token=TOKEN,model_base_url='https://model.example/v1',model_api_key='generation-secret',
               embedding_base_url='https://embed.example/v1',embedding_api_key='embedding-secret',embedding_model='embed-v3',embedding_dimensions=4)
    assert getattr(c,'embedding_dimensions',None)==4
    assert 'generation-secret' not in repr(c) and 'embedding-secret' not in repr(c)
