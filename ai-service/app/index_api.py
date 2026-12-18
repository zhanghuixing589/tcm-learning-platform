"""Index transport boundary; Java retains all publication authority."""
import re
from app.indexes.executor import execute as project
from fastapi import Depends, HTTPException, Request
from fastapi.responses import JSONResponse
from app.index_contracts import UpsertRequest, SealRequest, RemoveRequest
from app.index_execution import IndexCallback, LeaseError
from app.index_manifest import digest
from fastapi.exceptions import RequestValidationError
from fastapi.exception_handlers import request_validation_exception_handler


def install_indexes(application, authorize, settings, result):
    application.state.index_callback = IndexCallback(settings)
    previous_validation_handler = application.exception_handlers.get(RequestValidationError, request_validation_exception_handler)

    @application.exception_handler(RequestValidationError)
    async def invalid_request(request, error):
        if request.url.path in ('/internal/v1/retrieve', '/internal/v2/indexes/upsert', '/internal/v2/indexes/seal', '/internal/v2/indexes/remove'):
            return JSONResponse(status_code=400, content={'code': 'VALIDATION_ERROR', 'data': None})
        return await previous_validation_handler(request, error)

    @application.get('/internal/v2/indexes/config', dependencies=[Depends(authorize)])
    def config(request: Request):
        value = dict(contractVersion=2, namespace=settings.index_namespace, providerCode=settings.embedding_provider_code,
                     embeddingModel=settings.embedding_model, embeddingDimensions=settings.embedding_dimensions,
                     embeddingDistance=settings.embedding_distance, chunkVersion=settings.chunk_version,
                     factTemplateVersion=settings.fact_template_version, graphProjectionVersion=settings.graph_projection_version)
        configured = bool(settings.embedding_base_url)
        return result(request, {**value, 'configured': configured, 'configHash': digest(value) if configured else None})

    def execute(operation, model, request, value):
        token = request.headers.get('X-Job-Run-Token', '')
        if not re.fullmatch(r'[a-f0-9-]{36}', token):
            return JSONResponse(status_code=404, content={'code': 'INDEX_LEASE_REJECTED', 'data': None})
        try:
            parsed = model.model_validate(value).model_dump(mode='json')
        except ValueError:
            return JSONResponse(status_code=400, content={'code': 'VALIDATION_ERROR', 'data': None})
        try:
            authorized = application.state.index_callback.validate(operation, parsed, token)
        except LeaseError as error:
            return JSONResponse(status_code=409 if str(error) == 'INDEX_CONTEXT_CONFLICT' else (404 if str(error) in ('INDEX_LEASE_REJECTED', 'INDEX_LEASE_INVALID', 'INDEX_CONTEXT_INVALID') else 503),
                                content={'code': str(error), 'data': None})
        try:
            return result(request, project(settings, operation, parsed, authorized))
        except Exception:
            return JSONResponse(status_code=503, content={'code': 'INDEX_EXECUTION_FAILED', 'data': None})
    @application.post('/internal/v2/indexes/upsert', dependencies=[Depends(authorize)])
    def upsert(request: Request, value: dict):
        return execute('upsert', UpsertRequest, request, value)

    @application.post('/internal/v2/indexes/seal', dependencies=[Depends(authorize)])
    def seal(request: Request, value: dict):
        return execute('seal', SealRequest, request, value)

    @application.post('/internal/v2/indexes/remove', dependencies=[Depends(authorize)])
    def remove(request: Request, value: dict):
        return execute('remove', RemoveRequest, request, value)
