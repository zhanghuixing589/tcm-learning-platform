import re
import secrets
import uuid
from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.responses import JSONResponse
from app.core.settings import Settings


def create_app(settings: Settings | None = None) -> FastAPI:
    config = settings or Settings()
    application = FastAPI(title="TCM internal AI service", version="0.1.0", docs_url=None, redoc_url=None, openapi_url=None)

    @application.middleware("http")
    async def trace(request: Request, call_next):
        candidate = request.headers.get("X-Trace-Id", "")
        request.state.trace_id = candidate if re.fullmatch(r"[A-Za-z0-9_-]{1,64}", candidate) else str(uuid.uuid4())
        index_write = request.url.path in ('/internal/v2/indexes/upsert', '/internal/v2/indexes/seal', '/internal/v2/indexes/remove')
        qa_request = request.url.path in ("/internal/v1/retrieve", "/internal/v1/generate-stream")
        if index_write or qa_request or request.url.path in ("/internal/v1/parse", "/internal/v2/process", "/internal/v1/dependencies/probe"):
            supplied = request.headers.get("X-Internal-Token", "")
            if not secrets.compare_digest(supplied.encode('utf-8'), config.internal_token.get_secret_value().encode('utf-8')):
                response = JSONResponse(status_code=401, content={"code":"UNAUTHENTICATED","message":"内部凭据无效","data":None,"traceId":request.state.trace_id})
                response.headers["X-Trace-Id"] = request.state.trace_id
                response.headers["Cache-Control"] = "no-store"
                return response
            if index_write and not re.fullmatch(r'[a-f0-9-]{36}', request.headers.get('X-Job-Run-Token', '')):
                return JSONResponse(status_code=404, content={'code': 'INDEX_LEASE_REJECTED', 'data': None},
                                    headers={'Cache-Control': 'no-store', 'X-Trace-Id': request.state.trace_id})
            # Count actual streamed bytes too, so chunked requests cannot bypass the cap.
            chunks = []; received = 0
            async for chunk in request.stream():
                received += len(chunk)
                if received > (2 * 1024 * 1024 if index_write or qa_request else (4096 if request.url.path != '/internal/v1/parse' else 14 * 1024 * 1024)):
                    response = JSONResponse(status_code=400, content={"code":"VALIDATION_ERROR" if index_write or qa_request or request.url.path.endswith('/probe') else "DOCUMENT_INVALID","message":"请求超过大小限制","data":None,"traceId":request.state.trace_id})
                    response.headers["X-Trace-Id"] = request.state.trace_id
                    response.headers["Cache-Control"] = "no-store"
                    return response
                chunks.append(chunk)
            request._body = b"".join(chunks)
        response = await call_next(request)
        response.headers["X-Trace-Id"] = request.state.trace_id
        response.headers["Cache-Control"] = "no-store"
        return response

    @application.exception_handler(HTTPException)
    async def http_error(request: Request, error: HTTPException):
        return JSONResponse(status_code=error.status_code, content={"code": "UNAUTHENTICATED" if error.status_code == 401 else "HTTP_ERROR",
            "message": str(error.detail), "data": None, "traceId": request.state.trace_id})

    async def authorize(x_internal_token: str | None = Header(default=None)):
        if x_internal_token is None or not secrets.compare_digest(x_internal_token.encode('utf-8'), config.internal_token.get_secret_value().encode('utf-8')):
            raise HTTPException(status_code=401, detail="内部凭据无效")

    def result(request: Request, data):
        return {"code": "OK", "message": "成功", "data": data, "traceId": request.state.trace_id}

    @application.get("/internal/v1/health/liveness", dependencies=[Depends(authorize)])
    @application.get("/internal/v1/health/readiness", dependencies=[Depends(authorize)])
    async def health(request: Request):
        return result(request, {"status": "UP", "service": "tcm-ai-service"})

    @application.get("/internal/v1/capabilities", dependencies=[Depends(authorize)])
    async def capabilities(request: Request):
        return result(request, application.state.qa_probe.capabilities())

    from app.document_api import install_documents
    install_documents(application, authorize, result)
    from app.process_api import install_processing
    install_processing(application, authorize, config)
    from app.probe_api import install_probe
    install_probe(application, authorize, config, result)
    from app.index_api import install_indexes
    install_indexes(application, authorize, config, result)
    from app.retrieval import install_retrieval
    install_retrieval(application, authorize, config, result)
    from app.generation_api import install_generation
    install_generation(application, authorize, config)
    return application
