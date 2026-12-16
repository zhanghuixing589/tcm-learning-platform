package cn.tcm.platform.qa.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.qa.domain.*;
import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Instant;
import java.util.*;
import static cn.tcm.platform.qa.application.IndexManifestService.num;
import static cn.tcm.platform.qa.domain.IndexExecutionContracts.*;

@Service
public class IndexGenerationService {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final IndexClient client;
    private final IndexRepository ledger;
    private final IndexOutbox outbox;
    private final IndexReadFence fence;
    private final IndexWork work;
    private final IndexSummaryCache cache;
    private final String namespace;
    public IndexGenerationService(JdbcTemplate db,PlatformTransactionManager manager,ObjectMapper json,IndexClient client,
            IndexRepository ledger,IndexOutbox outbox,IndexReadFence fence,IndexWork work,IndexSummaryCache cache,IndexRedisProperties props){
        this.db=db;this.json=json;this.client=client;this.ledger=ledger;this.outbox=outbox;this.fence=fence;this.work=work;
        this.cache=cache;namespace=props.namespace();tx=new TransactionTemplate(manager);tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }
    private static final String NS=" JSON_UNQUOTE(JSON_EXTRACT(config,'$.namespace'))=? ";
    private static void require(boolean ok){if(!ok)throw ApiException.conflict("索引代次或检查版本已变化，请重新检查");}
    private void authorize(long user){new ContentSupport(db).require(user,"system:job:manage");}
    private Map<String,Object> generation(long id,boolean lock){
        var rows=db.queryForList("SELECT *,checked_at>=UTC_TIMESTAMP(3)-INTERVAL 60 SECOND AS fresh FROM rag_index_generations WHERE id=? AND "+NS+(lock?" FOR UPDATE":""),id,namespace);
        if(rows.isEmpty())throw ApiException.missing();return rows.get(0);
    }
    private Map<String,Object> head(boolean lock){return db.queryForMap("SELECT * FROM rag_index_head WHERE id=1"+(lock?" FOR UPDATE":""));}
    private JsonNode config(){
        try{
            var c=client.config();
            require(namespace.equals(c.path("namespace").asText())&&c.path("embeddingDimensions").asInt()==1024&&"cosine".equals(c.path("embeddingDistance").asText()));
            return c;
        }catch(ApiException e){throw e;}catch(RuntimeException unavailable){throw new ApiException(503,"INDEX_UNAVAILABLE","索引配置暂不可用");}
    }
    public Object list(long user,int page,int size){
        authorize(user);int offset=cn.tcm.platform.common.PageResult.offset(page,size);
        var ids=db.queryForList("SELECT id FROM rag_index_generations WHERE "+NS+" ORDER BY id DESC LIMIT ? OFFSET ?",Long.class,namespace,size,offset);
        return new cn.tcm.platform.common.PageResult<>(page,size,db.queryForObject("SELECT COUNT(*) FROM rag_index_generations WHERE "+NS,Long.class,namespace),ids.stream().map(this::view).toList());
    }
    public Object detail(long user,long id){authorize(user);return view(id);}
    private ObjectNode view(long id){
        var g=generation(id,false);var h=head(false);
        var v=json.createObjectNode().put("id",Long.toString(id)).put("headVersion",num(h,"lock_version")).put("catalogVersion",num(h,"catalog_version"))
            .put("buildEpoch",num(g,"build_epoch")).put("generation",g.get("generation").toString()).put("status",g.get("status").toString())
            .put("configHash",g.get("config_hash").toString()).put("checkState",g.get("check_state").toString())
            .put("checkId",(String)g.get("check_id")).put("manifestHash",(String)g.get("check_manifest_hash"))
            .put("lastError",(String)g.get("last_error")).put("checkedAt",Objects.toString(g.get("checked_at"),null));
        v.set("summary",json.valueToTree(cache.generation(id,num(g,"build_epoch"),num(h,"catalog_version"),num(h,"lock_version"))));
        return v;
    }
    private JsonNode replay(long user,String key,String fingerprint){
        var rows=db.queryForList("SELECT summary FROM sys_audit_logs WHERE actor_id=? AND object_type='RAG_GENERATION' AND trace_id=? AND action IN ('INDEX_CREATE','INDEX_CHECK','INDEX_ACTIVATE')",String.class,user,key);
        if(rows.isEmpty())return null;
        var old=fence.parse(rows.get(0));require(fingerprint.equals(old.path("hash").asText()));return old.get("response");
    }
    public JsonNode change(long user,String action,long id,JsonNode input){
        authorize(user);
        String key,reason;long expected;
        try{
            switch(action){
                case "CREATE"->{fields(input,"generation","expectedHeadVersion","reason","requestKey");string(input,"generation","[A-Za-z0-9_-]{1,64}");}
                case "CHECK"->fields(input,"expectedHeadVersion","reason","requestKey");
                case "ACTIVATE"->{fields(input,"expectedHeadVersion","reason","requestKey","checkId","expectedManifestHash");hash(input,"expectedManifestHash");string(input,"checkId","[a-f0-9-]{36}");}
                default->throw new IllegalArgumentException();
            }
            key=string(input,"requestKey","[A-Za-z0-9_-]{1,64}");
            reason=string(input,"reason","[^\\p{Cntrl}]{1,240}").trim();if(reason.isBlank())throw new IllegalArgumentException();
            expected=integer(input,"expectedHeadVersion",0,Integer.MAX_VALUE);
        }catch(IllegalArgumentException e){throw ApiException.invalid("索引管理请求无效");}
        String fingerprint=IndexManifest.textHash(namespace+":"+action+":"+id+":"+IndexManifest.canonical(input));
        var prior=replay(user,key,fingerprint);if(prior!=null)return prior;
        if(id>0)generation(id,false);
        var cfg=config();
        return tx.execute(s->{
            db.queryForMap("SELECT id FROM sys_users WHERE id=? FOR UPDATE",user);
            authorize(user);
            var old=replay(user,key,fingerprint);if(old!=null)return old;
            long current=id;
            if(action.equals("CREATE")){
                try{current=ledger.createGeneration(input.get("generation").asText(),cfg);}
                catch(org.springframework.dao.DuplicateKeyException duplicate){throw ApiException.conflict("代次名称已存在");}
            }
            if(action.equals("ACTIVATE")){
                var previous=head(false).get("active_generation_id");
                db.queryForList("SELECT id FROM rag_index_generations WHERE id IN (?,?) ORDER BY id FOR UPDATE",current,previous);
            }
            var g=generation(current,true);var h=head(true);
            require(expected==num(h,"lock_version")&&IndexManifest.hash(cfg).equals(g.get("config_hash")));
            var response=json.createObjectNode().put("id",Long.toString(current)).put("headVersion",expected);
            if(action.equals("CHECK")){
                require(Set.of("BUILDING","RETIRED","READY").contains(g.get("status")));
                String check=UUID.randomUUID().toString();
                require(db.update("""
                    UPDATE rag_index_generations SET check_id=?,check_state='RUNNING',check_catalog_version=?,check_build_epoch=build_epoch,
                    check_lease_until=UTC_TIMESTAMP(3)+INTERVAL 15 MINUTE,check_manifest_hash=NULL,checked_at=NULL,last_error=NULL
                    WHERE id=? AND (check_state<>'RUNNING' OR check_lease_until<=UTC_TIMESTAMP(3))
                    """,check,h.get("catalog_version"),current)==1);
                response.put("checkId",check).put("checkState","RUNNING");
            }else if(action.equals("ACTIVATE")){
                require(Set.of("READY","RETIRED").contains(g.get("status"))&&"PASSED".equals(g.get("check_state"))
                    &&input.path("checkId").asText().equals(g.get("check_id"))&&input.path("expectedManifestHash").asText().equals(g.get("check_manifest_hash"))
                    &&num(g,"fresh")==1&&num(g,"member_count")>0&&num(g,"check_build_epoch")==num(g,"build_epoch")
                    &&num(g,"check_catalog_version")==num(h,"catalog_version")&&clean(current));
                requireCheckedPointers(current,g);
                db.update("UPDATE rag_index_generations SET status='RETIRED',check_state='IDLE' WHERE id=? AND status='ACTIVE'",h.get("active_generation_id"));
                db.update("UPDATE rag_index_generations SET status='ACTIVE',manifest_hash=check_manifest_hash WHERE id=?",current);
                require(db.update("UPDATE rag_index_head SET active_generation_id=?,lock_version=lock_version+1 WHERE id=1 AND lock_version=?",current,expected)==1);
                response.put("headVersion",expected+1).put("status","ACTIVE");
            }else response.put("status","BUILDING");
            var summary=json.createObjectNode().put("hash",fingerprint).put("reason",reason);summary.set("response",response);
            db.update("INSERT INTO sys_audit_logs(actor_id,trace_id,action,object_type,object_key,summary) VALUES(?,?,?,'RAG_GENERATION',?,?)",user,key,"INDEX_"+action,Long.toString(current),summary.toString());
            return response;
        });
    }
    // Re-read the ordered SQL pointers under the generation lock before switching the head.
    // Historical deleted attempts outside the selected pair must not prevent a rollback.
    private void requireCheckedPointers(long id,Map<String,Object> generation){
        var members=json.createArrayNode();
        db.query("""
            SELECT t.id,t.desired_snapshot_id,v.id,p.id
            FROM rag_index_targets t
            JOIN rag_index_snapshots s ON s.id=t.desired_snapshot_id AND s.target_id=t.id AND s.target_epoch=t.target_epoch
            JOIN rag_index_artifacts v ON v.id=t.vector_artifact_id AND v.channel='VECTOR' AND v.status='READY'
            JOIN rag_index_artifacts p ON p.id=t.graph_artifact_id AND p.channel='GRAPH' AND p.status='READY'
            WHERE t.generation_id=? AND t.state='READY' AND v.snapshot_id=s.id AND p.snapshot_id=s.id
            AND v.generation_id=t.generation_id AND p.generation_id=t.generation_id
            AND v.revision_id=t.revision_id AND p.revision_id=t.revision_id
            AND v.content_hash=s.content_hash AND p.content_hash=s.content_hash
            AND v.fact_hash=s.fact_hash AND p.fact_hash=s.fact_hash ORDER BY t.id
            """, row->{members.addArray().add(row.getLong(1)).add(row.getLong(2)).add(row.getLong(3)).add(row.getLong(4));},id);
        require(members.size()==num(generation,"member_count")
            &&IndexManifest.hash(members).equals(generation.get("check_manifest_hash")));
    }
    private boolean clean(long id){
        return db.queryForObject("SELECT COUNT(*) FROM rag_index_artifacts WHERE generation_id=? AND status IN ('STAGING','DELETE_PENDING')",Long.class,id)==0;
    }
    public void seed(long id){
        var ids=db.queryForList("""
            SELECT r.id FROM content_resources r WHERE r.resource_type='KNOWLEDGE' AND r.published_revision_id IS NOT NULL
            AND NOT EXISTS(SELECT 1 FROM rag_index_targets t WHERE t.resource_id=r.id AND t.generation_id=?) ORDER BY r.id LIMIT 100
            """,Long.class,id);
        for(long resource:ids)tx.executeWithoutResult(s->{
            var revisions=db.queryForList("SELECT published_revision_id FROM content_resources WHERE id=? AND published_revision_id IS NOT NULL FOR UPDATE",Long.class,resource);
            if(revisions.isEmpty()||!db.queryForList("SELECT id FROM rag_index_targets WHERE resource_id=? AND generation_id=?",resource,id).isEmpty())return;
            if(!"BUILDING".equals(generation(id,true).get("status")))return;
            long target=ledger.createTarget(id,resource,revisions.get(0));
            for(String type:List.of("VECTOR_INDEX","GRAPH_SYNC"))outbox.enqueueBuild(type,target,1,Instant.now());
            db.update("UPDATE rag_index_generations SET build_epoch=build_epoch+1 WHERE id=?",id);
        });
    }
    public void check(long id){
        var g=generation(id,false);if(!"RUNNING".equals(g.get("check_state")))return;
        try{
            require(IndexManifest.hash(config()).equals(g.get("config_hash"))&&clean(id));
            require(db.queryForObject("""
                SELECT COUNT(*) FROM content_resources r WHERE r.resource_type='KNOWLEDGE' AND r.published_revision_id IS NOT NULL
                AND NOT EXISTS(SELECT 1 FROM rag_index_targets t WHERE t.generation_id=? AND t.resource_id=r.id AND t.revision_id=r.published_revision_id)
                """,Long.class,id)==0);
            var members=json.createArrayNode();long cursor=0;
            while(true){
                var page=db.queryForList("SELECT * FROM rag_index_targets WHERE generation_id=? AND id>? ORDER BY id LIMIT 100",id,cursor);
                if(page.isEmpty())break;
                for(var t:page){
                    cursor=num(t,"id");
                    if("EXCLUDED".equals(t.get("state"))){
                        require(!"GENERATION_RETIRED".equals(t.get("last_error"))&&!fence.eligible(num(t,"revision_id")));continue;
                    }
                    require("READY".equals(t.get("state")));
                    long snapshot=num(t,"desired_snapshot_id");
                    fence.requireSnapshot(snapshot,false);
                    require(db.queryForObject("""
                        SELECT COUNT(*) FROM rag_index_snapshots s JOIN rag_index_artifacts a ON a.snapshot_id=s.id
                        WHERE s.id=? AND s.target_id=? AND s.target_epoch=? AND a.generation_id=? AND a.revision_id=?
                        AND a.status='READY' AND a.content_hash=s.content_hash AND a.fact_hash=s.fact_hash
                        AND ((a.id=? AND a.channel='VECTOR') OR (a.id=? AND a.channel='GRAPH'))
                        """,Long.class,snapshot,cursor,t.get("target_epoch"),id,t.get("revision_id"),t.get("vector_artifact_id"),t.get("graph_artifact_id"))==2);
                    work.inspect(num(t,"vector_artifact_id"));work.inspect(num(t,"graph_artifact_id"));
                    members.addArray().add(cursor).add(snapshot).add(num(t,"vector_artifact_id")).add(num(t,"graph_artifact_id"));
                }
            }
            require(!members.isEmpty());
            require(db.update("""
                UPDATE rag_index_generations g JOIN rag_index_head h ON h.id=1 SET g.check_state='PASSED',g.checked_at=UTC_TIMESTAMP(3),
                g.check_lease_until=NULL,g.check_manifest_hash=?,g.member_count=?,g.status=IF(g.status='RETIRED','RETIRED','READY')
                WHERE g.id=? AND g.check_id=? AND g.check_state='RUNNING' AND g.check_lease_until>UTC_TIMESTAMP(3)
                AND g.build_epoch=g.check_build_epoch AND h.catalog_version=g.check_catalog_version
                """,IndexManifest.hash(members),members.size(),id,g.get("check_id"))==1);
        }catch(RuntimeException rejected){
            db.update("UPDATE rag_index_generations SET check_state='FAILED',check_lease_until=NULL,last_error='INDEX_CHECK_FAILED' WHERE id=? AND check_id=? AND check_state='RUNNING'",id,g.get("check_id"));
        }
    }
    public void maintain(){
        for(long id:db.queryForList("SELECT id FROM rag_index_generations WHERE "+NS+" AND status='BUILDING' ORDER BY updated_at LIMIT 50",Long.class,namespace))seed(id);
        for(long id:db.queryForList("SELECT id FROM rag_index_generations WHERE "+NS+" AND check_state='RUNNING' ORDER BY id LIMIT 10",Long.class,namespace))check(id);
    }
}
