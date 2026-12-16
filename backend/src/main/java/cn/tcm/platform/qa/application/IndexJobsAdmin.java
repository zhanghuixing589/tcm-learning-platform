package cn.tcm.platform.qa.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.qa.infrastructure.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.qa.application.IndexManifestService.num;

@Service
public class IndexJobsAdmin {
    private final JdbcTemplate db;
    private final IndexSummaryCache cache;
    private final IndexRedisStatus redis;
    private final String namespace;
    private final IndexReadFence fence;
    public IndexJobsAdmin(JdbcTemplate db,IndexSummaryCache cache,IndexRedisStatus redis,IndexRedisProperties p,IndexReadFence fence){
        this.db=db;this.cache=cache;this.redis=redis;this.namespace=p.namespace();this.fence=fence;
    }
    public boolean supports(Object type){return Set.of("VECTOR_INDEX","GRAPH_SYNC","REMOVE_INDEX").contains(type);}
    public Map<String,Object> view(Map<String,Object> j,Map<String,Object> result){
        long id=num(j,"id");var p=fence.parse(Objects.toString(j.get("payload"),"{}"));
        var slots=db.queryForList("SELECT state,last_stream_id FROM rag_index_dispatches WHERE job_id=? AND namespace=?",id,namespace);
        boolean remove="REMOVE_INDEX".equals(j.get("job_type"));
        var progress=new LinkedHashMap<String,Object>();
        result.put("indexProgress",progress);
        boolean current=false;
        if(!slots.isEmpty()){
            progress.put("batches",cache.job(id,num(j,"state_version"),remove));
            if(remove)current=db.queryForObject("SELECT COUNT(*) FROM rag_index_cleanup_items WHERE remove_job_id=? AND status<>'DELETED'",Long.class,id)>0;
            else{
                var targets=db.queryForList("SELECT * FROM rag_index_targets WHERE id=? AND target_epoch=? AND generation_id=? AND state<>'EXCLUDED'",p.path("targetId").asLong(),p.path("targetEpoch").asLong(),p.path("generationId").asLong());
                current=!targets.isEmpty();
                if(current){
                    var t=targets.get(0);progress.put("targetState",t.get("state"));
                    progress.put("vectorReady",t.get("vector_artifact_id")!=null);progress.put("graphReady",t.get("graph_artifact_id")!=null);
                    if(t.get("desired_snapshot_id")!=null){
                        long snapshot=num(t,"desired_snapshot_id");
                        progress.put("snapshot",cache.snapshot(snapshot,db.queryForObject("SELECT content_hash FROM rag_index_snapshots WHERE id=?",String.class,snapshot)));
                    }
                }
            }
        }
        String transport=slots.isEmpty()?"NO_DISPATCH":slots.get(0).get("state").toString();
        if(!slots.isEmpty()&&!"HANDLED".equals(transport)){
            String state=redis.streamHealth();
            if(!"HEALTHY".equals(state))transport=state;
            else if("RUNNING".equals(j.get("status")))transport="PENDING_ACK";
        }
        result.put("transport",transport);result.put("retryEligible",current);
        result.put("serviceMessage",switch(transport){
            case "NO_DISPATCH"->"WAITING_FOR_GENERATION".equals(p.path("state").asText())?"等待可执行代次":"历史索引意图";
            case "DISABLED"->"索引运输未启用";
            case "DEGRADED"->"Redis 暂不可用，任务已保留";
            case "PENDING_ACK"->"执行中，等待消息确认";
            case "SENT"->"消息已投递，等待领取或恢复";
            case "HANDLED"->"SUCCEEDED".equals(j.get("status"))?(remove?"清理完成":"本通道已完成"):"本次调度已结束";
            default->"等待投递";
        });
        return result;
    }
    @Transactional
    public void retry(long id){
        var row=db.queryForMap("SELECT *,lease_until<=UTC_TIMESTAMP(3) AS expired FROM async_jobs WHERE id=? FOR UPDATE",id);
        var p=fence.parse(Objects.toString(row.get("payload"),"{}"));
        if(!supports(row.get("job_type"))||!namespace.equals(p.path("namespace").asText())||p.path("contractVersion").asInt()!=2)
            throw ApiException.conflict("历史意图不能直接重试");
        boolean expired="RUNNING".equals(row.get("status"))&&row.get("expired")!=null&&num(row,"expired")==1;
        if(!expired&&!Set.of("RETRY_WAIT","DEAD").contains(row.get("status")))throw ApiException.conflict("当前任务不可重试");
        if("REMOVE_INDEX".equals(row.get("job_type"))){
            if(db.queryForList("SELECT artifact_id FROM rag_index_cleanup_items WHERE remove_job_id=? AND status<>'DELETED' FOR UPDATE",id).isEmpty())throw ApiException.conflict("清理已结束");
        }else{
            var targets=db.queryForList("""
                SELECT t.* FROM rag_index_targets t JOIN rag_index_generations g ON g.id=t.generation_id
                WHERE t.id=? AND t.target_epoch=? AND t.revision_id=? AND t.generation_id=? AND t.state<>'EXCLUDED'
                AND g.config_hash=? AND g.status IN ('ACTIVE','BUILDING') FOR UPDATE
                """,p.path("targetId").asLong(),p.path("targetEpoch").asLong(),row.get("revision_id"),p.path("generationId").asLong(),p.path("configHash").asText());
            if(targets.isEmpty()||!fence.eligible(num(row,"revision_id")))throw ApiException.conflict("索引目标已失效");
        }
        if(expired){
            db.update("UPDATE async_job_attempts SET status='EXPIRED',finished_at=UTC_TIMESTAMP(3) WHERE job_id=? AND status='RUNNING'",id);
            db.update("UPDATE rag_index_artifacts SET status='DELETE_PENDING' WHERE job_id=? AND status='STAGING'",id);
        }
        if(db.update("UPDATE rag_index_dispatches SET state='WAITING',dispatch_version=dispatch_version+1,next_publish_at=UTC_TIMESTAMP(3),publish_owner=NULL,lease_until=NULL,publish_failures=0,error_code=NULL WHERE job_id=? AND namespace=?",id,namespace)!=1)throw ApiException.conflict("索引投递记录已变化");
        db.update("UPDATE async_jobs SET status='QUEUED',state_version=state_version+1,run_token=NULL,lease_until=NULL,available_at=UTC_TIMESTAMP(3),last_error=NULL,max_attempts=GREATEST(max_attempts,attempt_count+1) WHERE id=?",id);
        cache.evictJob(id,num(row,"state_version"));
    }
}
