"""Q2 read-only retrieval. Java supplies the current SQL artifact bindings."""
import math
import re
from contextlib import closing

import httpx
from fastapi import Depends, Request
from fastapi.responses import JSONResponse
from pydantic import Field

from app.index_manifest import digest
from app.indexes.chroma_http import ChromaHttpClient
from app.indexes.vector_projection import VectorProjection, config_manifest, vector_bytes
from app.providers.embedding import EmbeddingProvider
from app.qa_contracts import Id, RetrievalResult, RetrievalHit, RetrieveRequest, WireModel


class ContextChanged(Exception):
    pass


class Binding(WireModel):
    artifactId: Id
    storageKey: str = Field(max_length=256)


class Query(RetrieveRequest):
    bindings: list[Binding] = Field(default_factory=list, max_length=4096)


def graph_query(template):
    if template == 'NAME_LOOKUP':
        return """
        MATCH (n:KnowledgeProjection),(e:SourceEvidenceProjection)
        WHERE n.scope IN $scopes AND n.generation=$generation AND n.configHash=$config
          AND (n.canonicalName=$name OR $name IN n.aliases)
          AND e.scope=n.scope AND e.revisionId=n.revisionId
          AND e.configHash=$config AND e.generation=$generation
        RETURN e.scope AS scope,e.revisionId AS revision,e.evidenceId AS evidence,
          e.parentQuoteHash AS hash,n.canonicalName AS label
        ORDER BY revision,evidence LIMIT $limit"""
    constraint = {
        'FORMULA_INGREDIENTS': "AND f.relationType='CONTAINS' AND n.knowledgeType='FORMULA' AND t.knowledgeType='HERB'",
        'RELATED_KNOWLEDGE': '',
    }[template]
    return """
        MATCH (n:KnowledgeProjection)<-[:SOURCE]-(f:KnowledgeFactProjection)-[:TARGET]->(t:KnowledgeProjection),
              (f)-[:EVIDENCE]->(e:SourceEvidenceProjection)
        WHERE f.scope IN $scopes AND f.generation=$generation AND f.configHash=$config
          AND n.resourceId=$resource AND f.sourceRevisionId=n.revisionId AND f.targetRevisionId=t.revisionId
          AND e.evidenceId=f.evidenceId AND e.revisionId=n.revisionId
          AND all(x IN [n,t,e] WHERE x.scope=f.scope AND x.configHash=$config AND x.generation=$generation)
        """ + constraint + """
        RETURN e.scope AS scope,e.revisionId AS revision,e.evidenceId AS evidence,
          e.parentQuoteHash AS hash,f.factKey AS label
        ORDER BY revision,evidence,label LIMIT $limit"""


def graph(c, q, scopes):
    from neo4j import GraphDatabase, Query as Cypher, READ_ACCESS
    with GraphDatabase.driver(c.neo4j_uri, auth=(c.neo4j_user,c.neo4j_password.get_secret_value()),
                              connection_timeout=c.probe_timeout_seconds, max_transaction_retry_time=0) as driver:
        with driver.session(database=c.neo4j_database, default_access_mode=READ_ACCESS) as session:
            rows = session.run(Cypher(graph_query(q.templateId), timeout=c.probe_timeout_seconds),
                               scopes=list(scopes), generation=q.generation, config=q.configHash,
                               name=q.parameters.get('canonicalName'), resource=q.parameters.get('resourceId'),
                               limit=q.topK)
            return [RetrievalHit(artifactId=scopes[r['scope']], revisionId=r['revision'],
                    evidenceId=r['evidence'], segmentId=None, channel='GRAPH', metricName=q.templateId,
                    rawMetric=None, quoteHash=r['hash'], text=r['label']) for r in rows]


def vector(c, q, scopes):
    with closing(ChromaHttpClient(c)) as client, httpx.Client(trust_env=False, follow_redirects=False) as http:
        provider = EmbeddingProvider(c, http)
        collection = VectorProjection(c, client, provider).read_collection(q.generation)
        embedded = provider.embed(q.question)
        v = embedded['vector']
        vector_bytes(v, c.embedding_dimensions)
        if embedded['model'] != c.embedding_model or not any(v):
            raise ValueError('Invalid query embedding')
        keys = list(scopes)
        where = {'$and': [{'q1_kind': 'VECTOR'}, {'q1_scope': {'$in': keys}}]}
        data = collection.query(query_embeddings=[v], n_results=q.topK, where=where,
                                include=['metadatas','distances','documents'])
        hits = []
        for meta, distance, document in zip(data['metadatas'][0], data['distances'][0],
                                            data['documents'][0], strict=True):
            if meta['q1_kind'] != 'VECTOR' or type(distance) not in (float,int) or not math.isfinite(distance):
                raise ValueError('Invalid vector result')
            hits.append(RetrievalHit(artifactId=scopes[meta['q1_scope']], revisionId=meta['revisionId'],
                        evidenceId=meta['evidenceId'], segmentId=None, channel='VECTOR',
                        metricName='cosine_distance', rawMetric=distance, quoteHash=meta['quoteHash'], text=document))
        return sorted(hits, key=lambda h: h.rawMetric)


def search(c, q):
    if digest(config_manifest(c)) != q.configHash:
        raise ContextChanged('Configuration changed')
    channels = {'VECTOR': {}, 'GRAPH': {}}
    ids = set()
    for binding in q.bindings:
        key = binding.storageKey
        match = re.fullmatch(re.escape(c.index_namespace)+r'/g[1-9][0-9]{0,18}/a[a-f0-9]{32}/(VECTOR|GRAPH)',key)
        if not match or match[1] not in q.channels or binding.artifactId in ids:
            raise ValueError('Invalid artifact binding')
        ids.add(binding.artifactId)
        scope = digest(key) if match[1] == 'VECTOR' else key
        if scope in channels[match[1]]:
            raise ValueError('Duplicate scope')
        channels[match[1]][scope] = binding.artifactId
    # Keep independent channel ranks. Java owns evidence fusion and the STRUCTURED channel.
    ranked = []
    for channel, fetch in [('VECTOR',vector),('GRAPH',graph)]:
        if channels[channel]:
            ranked.append(fetch(c, q, channels[channel]))
    hits = [rows[i] for i in range(q.topK) for rows in ranked if i < len(rows)]
    return RetrievalResult(contractVersion=1, generation=q.generation, configHash=q.configHash, hits=hits[:q.topK])


def install_retrieval(application, authorize, settings, result):
    @application.post('/internal/v1/retrieve', dependencies=[Depends(authorize)])
    def retrieve(request: Request, value: dict):
        try:
            query = Query.model_validate(value)
        except ValueError:
            return JSONResponse(status_code=400, content={'code':'VALIDATION_ERROR','data':None})
        try:
            return result(request, search(settings,query).model_dump(mode='json'))
        except ContextChanged:
            return JSONResponse(status_code=409, content={'code':'RETRIEVAL_CONTEXT_CHANGED','data':None})
        except Exception:
            return JSONResponse(status_code=503, content={'code':'RETRIEVAL_UNAVAILABLE','data':None})
