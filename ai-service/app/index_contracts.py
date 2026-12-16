"""Strict v2 types only. No HTTP routes, authorization, or worker is installed here."""
from typing import Literal
from pydantic import Field, model_validator, field_validator
from app.qa_contracts import WireModel, Id, Hash, Chunk, Fact, ProjectionNode, UpsertRequest as V1Upsert, RemoveRequest as V1Remove
from app.index_manifest import canonical, digest, batch_digest


class Context(WireModel):
    contractVersion: Literal[2]
    jobId: Id
    attemptNo: int = Field(gt=0,le=2147483647)
    generation: str = Field(pattern=r'^[A-Za-z0-9_-]{1,64}$')
    artifactId: Id
    channel: Literal['VECTOR','GRAPH']
    configHash: Hash
    contentHash: Hash
    factHash: Hash


class ChunkV2(Chunk):
    kind: Literal['EVIDENCE','FACT']
    quoteText: str = Field(min_length=1)
    parentQuoteHash: Hash
    factKey: str | None = Field(pattern=r'^[A-Za-z0-9_-]{1,80}$')

    @model_validator(mode='after')
    def original_quote(self):
        from hashlib import sha256
        if len(self.quoteText.encode('utf-16-le'))//2>20000 or not self.quoteText.strip():raise ValueError('Quote limit')
        if self.quoteHash!=sha256(self.quoteText.encode('utf-8')).hexdigest():raise ValueError('Quote hash mismatch')
        if self.kind=='EVIDENCE' and (self.factKey is not None or self.text!=self.quoteText or len(self.text)>800):raise ValueError('Invalid evidence chunk')
        if self.kind=='FACT' and self.factKey is None:raise ValueError('Missing fact identity')
        return self


class FactV2(Fact):
    factKey: str = Field(pattern=r'^[A-Za-z0-9_-]{1,80}$')


class UpsertRequest(Context):
    batchNo: int = Field(gt=0,le=2147483647)
    batchCount: int = Field(gt=0,le=2147483647)
    batchHash: Hash
    chunks: list[ChunkV2] = Field(min_length=1,max_length=64)
    facts: list[FactV2] = Field(max_length=64)
    nodes: list[ProjectionNode] = Field(max_length=128)

    @model_validator(mode='after')
    def complete_batch(self):
        value=self.model_dump(mode='json')
        if self.batchNo>self.batchCount or len(canonical(value).encode('utf-8'))>2*1024*1024:raise ValueError('Batch limit')
        if batch_digest(value)!=self.batchHash:raise ValueError('Batch hash mismatch')
        old={k:v for k,v in value.items() if k not in ('factHash','batchNo','batchCount','batchHash')}
        old['contractVersion']=1
        old['chunks']=[{k:v for k,v in c.items() if k not in ('kind','quoteText','parentQuoteHash','factKey')} for c in old['chunks']]
        old['facts']=[{k:v for k,v in f.items() if k!='factKey'} for f in old['facts']]
        V1Upsert.model_validate(old)
        keys={f.factKey:f for f in self.facts}
        if len(keys)!=len(self.facts):raise ValueError('Duplicate fact')
        for c in self.chunks:
            if c.kind=='FACT':
                f=keys.get(c.factKey)
                if f is None or (c.resourceId,c.revisionId,c.evidenceId)!=(f.sourceResourceId,f.sourceRevisionId,f.evidenceId):raise ValueError('Fact evidence mismatch')
        return self


class SealRequest(Context):
    batchCount: int = Field(gt=0,le=2147483647)


class BatchReceipt(SealRequest):
    batchNo: int = Field(gt=0,le=2147483647)
    batchHash: Hash
    actualCount: int = Field(ge=0,le=2147483647)
    resultDigest: Hash

    @model_validator(mode='after')
    def bounded_batch(self):
        if self.batchNo>self.batchCount:raise ValueError('Invalid receipt batch')
        return self


class IndexReceipt(SealRequest):
    actualCount: int = Field(ge=0,le=2147483647)
    counts: dict[str,int]
    resultDigest: Hash
    model: str | None = Field(min_length=1,max_length=160)
    dimensions: int | None = Field(gt=0,le=65536)

    @model_validator(mode='after')
    def channel_result(self):
        if self.channel=='VECTOR':
            if self.model is None or not self.model.strip() or self.dimensions is None or self.counts:raise ValueError('Vector receipt metadata')
        else:
            required={'knowledgeNodes','evidenceNodes','factNodes','hasEvidenceEdges','sourceEdges','targetEdges'}
            if self.model is not None or self.dimensions is not None or set(self.counts)!=required or any(type(v) is not int or not 0<=v<=2147483647 for v in self.counts.values()):raise ValueError('Graph counts')
            if self.actualCount!=sum(self.counts[k] for k in ('knowledgeNodes','evidenceNodes','factNodes')):raise ValueError('Graph total')
        return self


class RemoveRequest(V1Remove):
    contractVersion: Literal[2]


class RemovalItem(WireModel):
    artifactId: Id
    status: Literal['DELETED','ABSENT','ERROR']
    errorCode: str | None = Field(pattern=r'^[A-Z][A-Z0-9_]{0,79}$')

    @model_validator(mode='after')
    def classified(self):
        if (self.status=='ERROR')!=(self.errorCode is not None):raise ValueError('Invalid deletion classification')
        return self


class RemovalReceipt(WireModel):
    contractVersion: Literal[2]
    jobId: Id
    attemptNo: int = Field(gt=0,le=2147483647)
    generation: str = Field(pattern=r'^[A-Za-z0-9_-]{1,64}$')
    configHash: Hash
    items: list[RemovalItem] = Field(min_length=1,max_length=64)

    @model_validator(mode='after')
    def exact_items(self):
        if len({x.artifactId for x in self.items})!=len(self.items):raise ValueError('Duplicate removal target')
        return self


class Message(WireModel):
    schemaVersion: Literal[1]
    namespace: str = Field(pattern=r'^[A-Za-z0-9_-]{1,64}$')
    dispatchId: Id
    dispatchVersion: int = Field(gt=0,le=9223372036854775807)
    jobId: Id
    jobType: Literal['VECTOR_INDEX','GRAPH_SYNC','REMOVE_INDEX']
    generationId: Id
    targetId: Id | None
    targetEpoch: int | None = Field(gt=0,le=9223372036854775807)
    traceId: str = Field(pattern=r'^[A-Za-z0-9_-]{1,64}$')

    @field_validator('dispatchId','generationId','targetId')
    @classmethod
    def bounded_id(cls,v):
        if v is not None and int(v)>9223372036854775807:raise ValueError('ID overflow')
        return v

    @model_validator(mode='after')
    def shape(self):
        if (self.targetId is None)!=(self.targetEpoch is None) or (self.jobType!='REMOVE_INDEX' and self.targetId is None):raise ValueError('Target required')
        if len(canonical(self.model_dump(mode='json')).encode('utf-8'))>4096:raise ValueError('Message limit')
        return self


def require_context(request,authorized):
    for k in ('jobId','attemptNo','generation','artifactId','channel','configHash','contentHash','factHash','batchCount'):
        if k not in request or k not in authorized or type(request[k]) is not type(authorized[k]) or request[k]!=authorized[k]:raise ValueError('Index context mismatch')


MODELS={'upsert':UpsertRequest,'seal':SealRequest,'batchReceipt':BatchReceipt,'indexReceipt':IndexReceipt,'remove':RemoveRequest,'removalReceipt':RemovalReceipt,'message':Message}
