import secrets
from app.indexes.chroma_store import probe_name
from app.providers.http import ProviderError


class GraphStore:
    def __init__(self,config):self.config=config

    def probe(self,mode,probe_id):
        probe_name(probe_id)
        from neo4j import GraphDatabase,Query
        c=self.config;nonce=secrets.token_hex(16)
        with GraphDatabase.driver(c.neo4j_uri,auth=(c.neo4j_user,c.neo4j_password.get_secret_value()),
             connection_timeout=c.probe_timeout_seconds,connection_acquisition_timeout=c.probe_timeout_seconds,max_transaction_retry_time=0) as driver:
            driver.verify_connectivity()
            with driver.session(database=c.neo4j_database) as session:
                result=session.run(Query('CALL dbms.components() YIELD versions RETURN versions[0] AS version',timeout=c.probe_timeout_seconds)).single()
                version=result['version']
                if mode=='READ_ONLY':return {'serverVersion':version}
                try:
                    session.run(Query('CREATE (n:Q0Probe {probeId:$probeId,ownerNonce:$nonce,value:1}) RETURN n.value AS value',timeout=c.probe_timeout_seconds),probeId=probe_id,nonce=nonce).consume()
                    row=session.run(Query('MATCH (n:Q0Probe {probeId:$probeId,ownerNonce:$nonce}) RETURN count(n) AS count',timeout=c.probe_timeout_seconds),probeId=probe_id,nonce=nonce).single()
                    if row['count']!=1:raise ProviderError('STORE_RESPONSE_INVALID')
                    return {'serverVersion':version,'cleaned':True}
                finally:
                    try:session.run(Query('MATCH (n:Q0Probe {probeId:$probeId,ownerNonce:$nonce}) DELETE n',timeout=c.probe_timeout_seconds),probeId=probe_id,nonce=nonce).consume()
                    except Exception:
                        error=ProviderError('PROBE_CLEANUP_FAILED');error.residual='Q0Probe:'+probe_id+':'+nonce;raise error from None
