import json
from threading import BoundedSemaphore

import httpx
from fastapi import Depends, HTTPException, Request
from fastapi.responses import StreamingResponse

from app.providers.generation_stream import messages, stream
from app.providers.http import ProviderError
from app.qa_contracts import Id, WireModel
from typing import Literal


class Generation(WireModel):
    runId: Id
    promptVersion: Literal['q3-v1']
    question: str
    history: list[dict[str, str]]
    evidence: list[dict[str, str]]


def install_generation(app, authorize, config):
    slots = BoundedSemaphore(5)

    @app.post('/internal/v1/generate-stream', dependencies=[Depends(authorize)])
    async def generate(request: Request):
        try:
            job = Generation.model_validate_json(await request.body())
            args = job.question, job.history, job.evidence
            messages(*args)
        except (ValueError, ProviderError):
            raise HTTPException(400, '生成参数无效') from None

        def frame(event):
            return 'data: ' + json.dumps(dict(event, runId=job.runId)) + '\n\n'

        def events():
            if not slots.acquire(blocking=False):
                yield frame(dict(event='error', code='GENERATION_BUSY'))
                return
            try:
                with httpx.Client(follow_redirects=False) as client:
                    for event in stream(config, client, *args):
                        yield frame(event)
            except ProviderError as exc:
                yield frame(dict(event='error', code=exc.code))
            except Exception:
                yield frame(dict(event='error', code='GENERATION_FAILED'))
            finally:
                slots.release()

        return StreamingResponse(events(), media_type='text/event-stream')
