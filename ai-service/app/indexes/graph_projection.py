"""Attempt-local Neo4j projection. Only the fixed schema below enters query text."""
import re
from app.index_contracts import BatchReceipt, IndexReceipt, SealRequest, UpsertRequest, require_context
from app.index_manifest import digest, fact_digest
from app.indexes.vector_projection import config_manifest
from app.providers.http import ProviderError

KNOWLEDGE, EVIDENCE, FACT = LABELS = ('KnowledgeProjection','SourceEvidenceProjection','KnowledgeFactProjection')
LINKS = {'SOURCE': KNOWLEDGE, 'TARGET': KNOWLEDGE, 'EVIDENCE': EVIDENCE}
MATCH = 'MATCH (n:KnowledgeProjection|SourceEvidenceProjection|KnowledgeFactProjection {scope:$scope}) '


def project(batches, scope):
    nodes, edges = {}, set()
    def key(label, identity):
        return digest([scope,label,identity])
    def add(label, identity, data):
        k = key(label,identity)
        props = {**data,'projectionKey':k,'scope':scope,'generation':batch['generation'],
                 'configHash':batch['configHash'],'contentHash':batch['contentHash'],'factHash':batch['factHash']}
        value = (label,{p:v for p,v in props.items() if v is not None})
        if k in nodes and (label == FACT or nodes[k] != value):
            raise ProviderError('GRAPH_CONFLICT')
        nodes[k] = value
        return k
    for batch in batches:
        for n in batch['nodes']:
            add(KNOWLEDGE,n['revisionId'],n)
        for c in batch['chunks']:
            add(EVIDENCE,c['evidenceId'],{p:c[p] for p in ('evidenceId','resourceId','revisionId','documentId',
                                                          'parseRunId','readingEditionId','parentQuoteHash')})
        for f in batch['facts']:
            source = add(FACT,f['factKey'],f)
            for link,field in [('SOURCE','sourceRevisionId'),('TARGET','targetRevisionId'),('EVIDENCE','evidenceId')]:
                dest = key(LINKS[link],f[field])
                if dest not in nodes:
                    raise ProviderError('GRAPH_ENDPOINT_INVALID')
                edges.add((source,link,dest))
    return nodes,edges


class GraphProjection:
    def __init__(self, config, driver):
        self.c, self.driver = config,driver

    def initialize(self):
        from neo4j import Query
        with self.driver.session(database=self.c.neo4j_database) as session:
            for label in LABELS:
                session.run(Query(f'CREATE CONSTRAINT q1_{label} IF NOT EXISTS FOR (n:{label}) REQUIRE n.projectionKey IS UNIQUE',
                                  timeout=self.c.probe_timeout_seconds)).consume()

    def _run(self, action):
        with self.driver.session(database=self.c.neo4j_database) as session:
            with session.begin_transaction(timeout=self.c.probe_timeout_seconds) as tx:
                result = action(tx)
                tx.commit()
                return result

    def _scope(self, key):
        if not re.fullmatch(re.escape(self.c.index_namespace)+r'/g[1-9][0-9]{0,18}/a[a-f0-9]{32}/GRAPH',key):
            raise ProviderError('GRAPH_SCOPE_INVALID')
        return key

    def _authorize(self,b,a):
        require_context(b,a)
        if b['channel']!='GRAPH' or b['configHash']!=digest(config_manifest(self.c)):
            raise ProviderError('GRAPH_CONFIG_INVALID')
        return self._scope(a['storageKey'])

    @staticmethod
    def _verify(tx,scope,nodes,edges,whole):
        query = MATCH if whole else MATCH+'WHERE n.projectionKey IN $keys '
        seen,links = {},[]
        for row in tx.run(query+'''OPTIONAL MATCH (n)-[r]->(m)
                RETURN labels(n) AS labels,properties(n) AS props,type(r) AS link,m.projectionKey AS dest,m.scope AS owner''',
                scope=scope,keys=list(nodes)):
            props = row['props']
            k = props['projectionKey']
            if len(row['labels'])!=1 or nodes.get(k)!=(row['labels'][0],props):
                raise ProviderError('GRAPH_READBACK_INVALID')
            seen[k] = nodes[k]
            if row['link']:
                if row['owner']!=scope:
                    raise ProviderError('GRAPH_FOREIGN_LINK')
                links.append((k,row['link'],row['dest']))
        if seen!=nodes or len(links)!=len(edges) or set(links)!=edges:
            raise ProviderError('GRAPH_READBACK_INVALID')

    def upsert(self,request,authorized):
        b=UpsertRequest.model_validate(request).model_dump(mode='json')
        scope=self._authorize(b,authorized)
        if any(b[k]!=authorized[k] for k in ('batchNo','batchHash')):
            raise ProviderError('GRAPH_BATCH_INVALID')
        nodes,edges=project([b],scope)
        def write(tx):
            for label in LABELS:
                rows=[v for kind,v in nodes.values() if kind==label]
                tx.run(f'UNWIND $rows AS row MERGE (n:{label} {{projectionKey:row.projectionKey}}) ON CREATE SET n=row',
                       rows=rows).consume()
            for link,label in LINKS.items():
                rows=[dict(src=s,dst=d) for s,l,d in edges if l==link]
                tx.run(f'''UNWIND $rows AS row MATCH (n:KnowledgeFactProjection {{projectionKey:row.src,scope:$scope}})
                        MATCH (m:{label} {{projectionKey:row.dst,scope:$scope}}) MERGE (n)-[:{link}]->(m)''',
                       rows=rows,scope=scope).consume()
            self._verify(tx,scope,nodes,edges,False)
        self._run(write)
        data={k:v for k,v in b.items() if k not in ('nodes','chunks','facts')}
        return BatchReceipt.model_validate(dict(data,actualCount=len(nodes),resultDigest=b['batchHash'])).model_dump(mode='json')

    def seal(self,request,authorized,expected_batches):
        b=SealRequest.model_validate(request).model_dump(mode='json')
        scope=self._authorize(b,authorized)
        batches=[UpsertRequest.model_validate(x).model_dump(mode='json') for x in expected_batches]
        if not 0<len(batches)==b['batchCount']<=8192:
            raise ProviderError('GRAPH_BATCH_INVALID')
        unique={}
        receipts=[]
        for no,part in enumerate(batches,1):
            require_context(part,b)
            if part['batchNo']!=no:
                raise ProviderError('GRAPH_BATCH_INVALID')
            unique.update({n['revisionId']:n for n in part['nodes']})
            receipts.append(dict(batchNo=no,batchHash=part['batchHash'],actualCount=len(project([part],scope)[0]),resultDigest=part['batchHash']))
        facts=[f for part in batches for f in part['facts']]
        if fact_digest(dict(nodes=list(unique.values()),facts=facts))!=b['factHash']:
            raise ProviderError('GRAPH_FACT_INVALID')
        nodes,edges=project(batches,scope)
        self._run(lambda tx:self._verify(tx,scope,nodes,edges,True))
        counts=dict(knowledgeNodes=len(unique),evidenceNodes=len(nodes)-len(unique)-len(facts),factNodes=len(facts),
                    sourceEdges=len(facts),targetEdges=len(facts),hasEvidenceEdges=len(facts))
        return IndexReceipt.model_validate(dict(b,actualCount=len(nodes),counts=counts,resultDigest=digest(receipts),
                                                model=None,dimensions=None)).model_dump(mode='json')

    def remove(self,generation,storage_key):
        scope=self._scope(storage_key)
        def delete(tx):
            rows=tx.run(MATCH+'RETURN DISTINCT n.generation AS generation',scope=scope).values()
            if not rows:
                return 'ABSENT'
            if rows!=[[generation]]:
                raise ProviderError('GRAPH_SCOPE_INVALID')
            tx.run(MATCH+'DETACH DELETE n',scope=scope).consume()
            return 'DELETED'
        return self._run(delete)
