from pydantic import AliasChoices, Field, SecretStr, field_validator, model_validator
from urllib.parse import urlsplit
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="AI_", extra="forbid", hide_input_in_errors=True)
    internal_token: SecretStr = Field(min_length=32)
    model_api_key: SecretStr | None = None
    model_name: str = Field(default="deepseek-chat",min_length=1,max_length=100)
    model_base_url: str | None = None
    embedding_base_url: str | None = None
    embedding_api_key: SecretStr | None = None
    embedding_model: str | None = Field(default=None,min_length=1,max_length=100)
    embedding_dimensions: int | None = Field(default=None, gt=0, le=65536)
    embedding_distance: str = Field(default='cosine', pattern='^cosine$')
    chroma_host: str | None = None
    chroma_port: int = Field(default=18006, gt=0, le=65535)
    chroma_ssl: bool = False
    chroma_tenant: str = 'default_tenant'
    chroma_database: str = 'default_database'
    chroma_token: SecretStr | None = None
    neo4j_uri: str | None = None
    neo4j_user: str | None = None
    neo4j_password: SecretStr | None = None
    neo4j_database: str = 'neo4j'
    index_generation: str | None = Field(default=None, pattern=r'^[A-Za-z0-9_-]{1,64}$')
    index_namespace: str = Field(default='tcm-rag', pattern=r'^[A-Za-z0-9_-]{1,64}$')
    embedding_provider_code: str = Field(default='bailian', pattern=r'^[A-Za-z0-9_.-]{1,64}$')
    fact_template_version: str = Field(default='facts-v1', pattern=r'^[A-Za-z0-9_.-]{1,64}$')
    chunk_version: str = 'reading-v2-c1'
    graph_projection_version: str = 'projection-v1'
    probe_timeout_seconds: float = Field(default=10, gt=0, le=30)
    probe_ttl_seconds: int = Field(default=60, ge=1, le=300)

    @field_validator('model_base_url', 'embedding_base_url')
    @classmethod
    def http_endpoint(cls, value):
        if value is None: return value
        u=urlsplit(value)
        if u.scheme not in ('http','https') or not u.hostname or u.username or u.password or u.query or u.fragment:
            raise ValueError('Provider URL must be an HTTP(S) endpoint without credentials/query/fragment')
        return value.rstrip('/')

    @field_validator('chroma_host')
    @classmethod
    def host_only(cls, value):
        if value is not None and (not value or any(c in value for c in '/:@?#')):
            raise ValueError('Chroma host must contain only hostname or IPv4 address')
        return value

    @model_validator(mode='after')
    def dependency_groups(self):
        embed=(self.embedding_base_url,self.embedding_api_key,self.embedding_model,self.embedding_dimensions)
        if any(x is not None for x in embed) and not all(embed): raise ValueError('Embedding configuration must be complete')
        graph=(self.neo4j_uri,self.neo4j_user,self.neo4j_password)
        if any(x is not None for x in graph) and not all(graph): raise ValueError('Neo4j configuration must be complete')
        if self.neo4j_uri:
            u=urlsplit(self.neo4j_uri)
            if u.scheme not in ('bolt','bolt+s','neo4j','neo4j+s') or not u.hostname or u.username or u.password or u.query or u.fragment:
                raise ValueError('Invalid Neo4j URI')
        for key in (self.model_api_key,self.embedding_api_key,self.neo4j_password,self.chroma_token):
            if key is not None and not key.get_secret_value().strip(): raise ValueError('Empty credential')
        return self
    request_timeout_seconds: float = Field(default=30, gt=0, le=120)
    backend_url: str = Field(default='http://127.0.0.1:8080',validation_alias=AliasChoices('BACKEND_URL','AI_BACKEND_URL','backend_url'))
    process_max_bytes: int = Field(default=50*1024*1024, gt=0, le=50*1024*1024)
    process_max_expanded: int = Field(default=200*1024*1024, gt=0, le=200*1024*1024)
    process_max_zip_items: int = Field(default=5000, gt=0, le=5000)
    process_max_ratio: int = Field(default=200, gt=0, le=200)
    process_download_timeout_seconds: float = Field(default=60, gt=0, le=120)
    process_timeout_seconds: float = Field(default=600, gt=0, le=900)
