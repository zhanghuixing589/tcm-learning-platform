from typing import Literal
from uuid import UUID
from fastapi import Depends,Request
from fastapi.responses import JSONResponse
from pydantic import Field,ValidationError,field_validator
from starlette.concurrency import run_in_threadpool
from app.qa_contracts import WireModel
from app.dependency_probe import DependencyProbe,ProbeBusy


class ProbeRequest(WireModel):
    contractVersion: Literal[1]
    components: list[Literal['embedding','chroma','graph','generation']] = Field(min_length=1,max_length=4)
    mode: Literal['READ_ONLY','ISOLATED_SMOKE'] = 'READ_ONLY'
    probeId: str

    @field_validator('probeId')
    @classmethod
    def uuid_only(cls,v):
        if str(UUID(v))!=v:raise ValueError('Canonical UUID required')
        return v

    @field_validator('components')
    @classmethod
    def unique(cls,v):
        if len(v)!=len(set(v)):raise ValueError('Duplicate component')
        return v


def install_probe(app,authorize,config,result):
    app.state.qa_probe=DependencyProbe(config)

    @app.post('/internal/v1/dependencies/probe',dependencies=[Depends(authorize)])
    async def probe(request:Request):
        def error(status,code):
            return JSONResponse(status_code=status,content={'code':code,'message':code,'data':None,'traceId':request.state.trace_id})
        try: body=ProbeRequest.model_validate_json(await request.body())
        except (ValidationError,ValueError):return error(400,'VALIDATION_ERROR')
        try: data=await run_in_threadpool(app.state.qa_probe.run,body.components,body.mode,body.probeId)
        except ProbeBusy:return error(409,'STATE_CONFLICT')
        return result(request,data)
