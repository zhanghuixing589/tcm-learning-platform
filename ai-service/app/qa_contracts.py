"""Versioned internal wire types. Defining a type does not install its route."""
from typing import Annotated, Literal
from pydantic import BaseModel, ConfigDict, Field, StringConstraints, field_validator, model_validator

Id = Annotated[str, StringConstraints(pattern=r'^[1-9][0-9]{0,18}$')]
Hash = Annotated[str, StringConstraints(pattern=r'^[a-f0-9]{64}$')]


class WireModel(BaseModel):
    model_config = ConfigDict(extra='forbid', strict=True, populate_by_name=False)

    @field_validator('*',mode='before')
    @classmethod
    def wire_ids_and_literals(cls,value,info):
        if info.field_name in {'jobId','artifactId','resourceId','evidenceId','revisionId','documentId','parseRunId','readingEditionId','segmentId','blockId','unitId','editionId','sourceResourceId','sourceRevisionId','targetResourceId','targetRevisionId'} and value is not None:
            if not isinstance(value,str) or not value.isascii() or not value.isdecimal() or not 0<int(value)<=9223372036854775807:
                raise ValueError('ID outside signed BIGINT')
        if info.field_name in ('contractVersion','schemaVersion') and type(value) is not int:raise ValueError('Integer version required')
        return value


class Range(WireModel):
    blockId: Id
    unitId: Id
    localId: str = Field(min_length=1, max_length=80)
    start: int = Field(ge=0,le=2147483647)
    end: int = Field(gt=0,le=2147483647)

    @model_validator(mode='after')
    def ordered(self):
        if self.end <= self.start: raise ValueError('Empty range')
        return self


class RemoveRequest(WireModel):
    contractVersion: Literal[1]
    jobId: Id
    attemptNo: int = Field(gt=0,le=2147483647)
    generation: str = Field(pattern=r'^[A-Za-z0-9_-]{1,64}$')
    configHash: Hash
    artifactIds: list[Id] = Field(min_length=1,max_length=64)

    @field_validator('artifactIds')
    @classmethod
    def bounded_unique_ids(cls,values):
        if len(values)!=len(set(values)) or any(int(x)>9223372036854775807 for x in values):raise ValueError('Invalid artifact IDs')
        return values


class RetrieveRequest(WireModel):
    contractVersion: Literal[1]
    generation: str = Field(pattern=r'^[A-Za-z0-9_-]{1,64}$')
    configHash: Hash
    question: str = Field(min_length=1,max_length=4000)
    channels: list[Literal['VECTOR','STRUCTURED','GRAPH']] = Field(min_length=1,max_length=3)
    topK: int = Field(ge=1,le=50)
    templateId: Literal['NAME_LOOKUP','FORMULA_INGREDIENTS','RELATED_KNOWLEDGE'] | None
    parameters: dict[str,str]

    @model_validator(mode='after')
    def controlled_query(self):
        if not self.question.strip() or len(self.channels)!=len(set(self.channels)):raise ValueError('Invalid query')
        if self.templateId is None:
            if self.parameters or 'GRAPH' in self.channels:raise ValueError('Graph template required')
        elif self.templateId=='NAME_LOOKUP':
            if set(self.parameters)!={'canonicalName'} or not 1<=len(self.parameters['canonicalName'].strip())<=160:raise ValueError('Invalid name')
        else:
            value=self.parameters.get('resourceId','')
            if set(self.parameters)!={'resourceId'} or not value.isascii() or not value.isdecimal() or value.startswith('0') or not 0<int(value)<=9223372036854775807:raise ValueError('Invalid target')
        return self


class Locator(WireModel):
    schemaVersion: Literal[2]
    editionId: Id
    ranges: list[Range] = Field(min_length=1, max_length=100)


class Chunk(WireModel):
    chunkKey: str = Field(pattern=r'^[A-Za-z0-9_-]{1,80}$')
    resourceId: Id
    evidenceId: Id
    revisionId: Id
    documentId: Id
    parseRunId: Id
    readingEditionId: Id
    segmentId: Id | None
    quoteHash: Hash
    text: str = Field(min_length=1, max_length=8000)
    locator: Locator

    @field_validator('text')
    @classmethod
    def nonblank(cls, value):
        if not value.strip(): raise ValueError('Blank text')
        return value

    @model_validator(mode='after')
    def same_edition(self):
        if self.locator.editionId != self.readingEditionId: raise ValueError('Edition mismatch')
        return self


class Fact(WireModel):
    sourceResourceId: Id
    sourceRevisionId: Id
    targetResourceId: Id
    targetRevisionId: Id
    relationType: Literal['CONTAINS','HAS_EFFECT','INDICATED_FOR','ENTERS_MERIDIAN','COMPATIBLE_WITH','RELATED_TO']
    evidenceId: Id
    role: str | None = Field(max_length=40)
    doseText: str | None = Field(max_length=160)

    @model_validator(mode='after')
    def distinct(self):
        if self.sourceResourceId==self.targetResourceId:raise ValueError('Self relation')
        return self


class ProjectionNode(WireModel):
    resourceId: Id
    revisionId: Id
    knowledgeType: Literal['CONCEPT','HERB','FORMULA','EFFECT','SYMPTOM','MERIDIAN']
    canonicalName: str = Field(min_length=1,max_length=160)
    aliases: list[Annotated[str,StringConstraints(min_length=1,max_length=160)]] = Field(max_length=200)

    @model_validator(mode='after')
    def valid_names(self):
        if not self.canonicalName.strip() or any(not x.strip() for x in self.aliases) or len(set(self.aliases))!=len(self.aliases):raise ValueError('Invalid versioned names')
        return self


class UpsertRequest(WireModel):
    contractVersion: Literal[1]
    jobId: Id
    attemptNo: int = Field(gt=0,le=2147483647)
    generation: str = Field(pattern=r'^[a-zA-Z0-9_-]{1,64}$')
    artifactId: Id
    channel: Literal['VECTOR', 'GRAPH']
    configHash: Hash
    contentHash: Hash
    chunks: list[Chunk] = Field(min_length=1, max_length=64)
    facts: list[Fact] = Field(max_length=64)
    nodes: list[ProjectionNode] = Field(max_length=128)

    @model_validator(mode='after')
    def unique_chunks(self):
        if len({x.chunkKey for x in self.chunks}) != len(self.chunks): raise ValueError('Duplicate chunk key')
        nodes={(n.resourceId,n.revisionId) for n in self.nodes}
        if len(nodes)!=len(self.nodes):raise ValueError('Duplicate versioned node')
        if self.channel=='GRAPH' and (not nodes or any((c.resourceId,c.revisionId) not in nodes for c in self.chunks)):raise ValueError('Missing source node')
        for f in self.facts:
            if not any((c.resourceId,c.revisionId,c.evidenceId)==(f.sourceResourceId,f.sourceRevisionId,f.evidenceId) for c in self.chunks):
                raise ValueError('Graph evidence outside input')
            if (f.sourceResourceId,f.sourceRevisionId) not in nodes or (f.targetResourceId,f.targetRevisionId) not in nodes:raise ValueError('Missing relation endpoint')
        return self


class IndexResult(WireModel):
    contractVersion: Literal[1]
    artifactId: Id
    contentHash: Hash
    actualCount: int = Field(ge=0,le=2147483647)
    resultDigest: Hash


class RemovalResult(WireModel):
    contractVersion: Literal[1]
    generation: str = Field(pattern=r'^[A-Za-z0-9_-]{1,64}$')
    artifactIds: list[Id] = Field(min_length=1,max_length=64)
    removedCount: int = Field(ge=0,le=2147483647)

    @field_validator('artifactIds')
    @classmethod
    def unique_ids(cls,values):return RemoveRequest.bounded_unique_ids(values)


class RetrievalHit(WireModel):
    artifactId: Id | None
    revisionId: Id
    evidenceId: Id
    segmentId: Id | None
    channel: Literal['VECTOR','STRUCTURED','GRAPH']
    metricName: str = Field(pattern=r'^[A-Za-z0-9_.-]{1,40}$')
    rawMetric: float | None = Field(allow_inf_nan=False)
    quoteHash: Hash
    text: str = Field(min_length=1,max_length=8000)

    @model_validator(mode='after')
    def anchored(self):
        if not self.text.strip() or self.channel!='STRUCTURED' and self.artifactId is None:raise ValueError('Invalid retrieval evidence')
        return self


class RetrievalResult(WireModel):
    contractVersion: Literal[1]
    generation: str = Field(pattern=r'^[A-Za-z0-9_-]{1,64}$')
    configHash: Hash
    hits: list[RetrievalHit] = Field(max_length=50)
