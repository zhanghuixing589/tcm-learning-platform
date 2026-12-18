package cn.tcm.platform.qa.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.knowledge.application.RagEligibility;
import cn.tcm.platform.qa.infrastructure.GenerationClient;
import cn.tcm.platform.qa.infrastructure.GenerationClient.Failure;
import cn.tcm.platform.qa.application.RetrievalService.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class QaGeneration {
    private final ContentSupport data;
    private final QaSessions sessions;
    private final TransactionTemplate tx;
    private final RetrievalService retrieval;
    private final RagEligibility eligibility;
    private final IndexReadFence fence;
    private final GenerationClient client;
    private final ObjectMapper json;
    private final Map<Long,Runnable> connections=new ConcurrentHashMap<>();
    private final Semaphore slots=new Semaphore(5);
    public QaGeneration(ContentSupport data,QaSessions sessions,PlatformTransactionManager manager,
                        RetrievalService retrieval,RagEligibility eligibility,IndexReadFence fence,
                        GenerationClient client,ObjectMapper json){
        this.data=data;this.sessions=sessions;this.retrieval=retrieval;this.eligibility=eligibility;
        this.fence=fence;this.client=client;this.json=json;
        tx=new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionTemplate.ISOLATION_READ_COMMITTED);
    }
    private static final String JOIN="""
        FROM qa_runs r JOIN qa_messages a ON a.id=r.assistant_message_id
        JOIN qa_sessions s ON s.id=a.session_id
        JOIN qa_messages u ON u.id=a.parent_message_id AND u.session_id=s.id
        """;
    private static final String LIVE=" AND r.status='RUNNING' AND a.status='GENERATING' AND r.created_at>UTC_TIMESTAMP(3)-INTERVAL 180 SECOND";
    private Map<String,Object> owned(long actor,long id){
        sessions.authorize(actor);
        return data.row("SELECT r.id AS runId,s.id AS sessionId,a.status,a.body,u.body AS question,u.context_revision_id AS revisionId,r.error_code AS errorCode "+
            JOIN+" WHERE a.id=? AND s.user_id=? AND s.archived_at IS NULL AND r.prompt_version='q3-v1'",id,actor);
    }
    public List<Map<String,Object>> saved(long actor){
        sessions.authorize(actor);
        return data.db.queryForList("SELECT CAST(a.id AS CHAR) AS id,CAST(s.id AS CHAR) AS sessionId,u.body AS question "+JOIN+"""
            JOIN qa_saved_answers b ON b.message_id=a.id AND b.user_id=s.user_id
            WHERE s.user_id=? AND s.archived_at IS NULL AND a.status='COMPLETED' AND r.prompt_version='q3-v1'
            ORDER BY b.id DESC LIMIT 100
            """,actor);
    }
    private void writable(long actor,long id){
        var row=owned(actor,id);
        data.row("SELECT id FROM qa_sessions WHERE id=? AND user_id=? AND archived_at IS NULL FOR UPDATE",row.get("sessionId"),actor);
        if(!"COMPLETED".equals(row.get("status")))throw ApiException.conflict("只能操作已完成的回答");
    }
    public Object rate(long actor,long id,String rating,String comment){
        if(comment!=null&&comment.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>65535)
            throw ApiException.invalid("评价说明过长");
        if(!Set.of("HELPFUL","UNHELPFUL","INCORRECT").contains(rating))throw ApiException.invalid("请选择有效评价");
        tx.executeWithoutResult(t->{
            writable(actor,id);
            data.db.update("""
                INSERT INTO qa_feedback(user_id,message_id,rating,comment) VALUES(?,?,?,?)
                ON DUPLICATE KEY UPDATE rating=?,comment=?
                """,actor,id,rating,comment,rating,comment);
        });
        return result(actor,id);
    }
    public Object save(long actor,long id,boolean saved){
        tx.executeWithoutResult(t->{
            writable(actor,id);
            if(saved)data.db.update("INSERT INTO qa_saved_answers(user_id,message_id) VALUES(?,?) ON DUPLICATE KEY UPDATE id=id",actor,id);
            else data.db.update("DELETE FROM qa_saved_answers WHERE user_id=? AND message_id=?",actor,id);
        });
        return result(actor,id);
    }
    public Map<String,Object> result(long actor,long id){
        var row=owned(actor,id);
        var invalid=new ArrayList<String>();
        var citations=new ArrayList<Map<String,Object>>();
        for(var c:data.db.queryForList("SELECT * FROM qa_citations WHERE message_id=? ORDER BY citation_no",id)){
            int before=citations.size();
            long rev=number(c.get("revision_id"));
            eligibility.eligible(List.of(rev)).getOrDefault(rev,List.of()).stream()
                .filter(e->e.evidenceId().equals(sid(c.get("evidence_id")))&&e.quoteHash().equals(c.get("quote_hash"))
                    &&e.readingEditionId().equals(sid(c.get("reading_edition_id"))))
                .findFirst().ifPresent(e->citations.add(map("key","C"+c.get("citation_no"),"revisionId",e.revisionId(),
                    "canRead",data.count("SELECT COUNT(*) FROM source_documents WHERE id=? AND public_reading_allowed=1 AND reviewed_reading_edition_id=?",e.documentId(),e.readingEditionId())==1,
                    "resourceId",e.resourceId(),"documentId",e.documentId(),"editionId",e.readingEditionId(),
                    "evidenceId",e.evidenceId(),"locator",e.locator(),"title",c.get("title_snapshot"),"quote",e.quoteText())));
            if(before==citations.size())invalid.add("C"+c.get("citation_no"));
        }
        var run=data.row("""
            SELECT CAST(r.id AS CHAR) AS id,r.route,r.status,r.model_name AS model,r.latency_ms AS latencyMs,
            r.first_token_ms AS firstTokenMs,r.input_tokens AS inputTokens,r.output_tokens AS outputTokens,
            (SELECT COUNT(*) FROM qa_retrieval_hits h WHERE h.run_id=r.id) AS hits
            FROM qa_runs r WHERE r.id=?
            """,row.get("runId"));
        var feedback=data.db.queryForList("SELECT rating,comment FROM qa_feedback WHERE user_id=? AND message_id=?",actor,id);
        var vote=feedback.isEmpty()?Map.of():feedback.get(0);
        return map("id",sid(id),"invalidKeys",invalid,"run",run,"rating",vote.get("rating"),"comment",vote.get("comment"),
            "saved",data.count("SELECT COUNT(*) FROM qa_saved_answers WHERE user_id=? AND message_id=?",actor,id)>0,"status",row.get("status"),"body",row.get("body"),"errorCode",row.get("errorCode"),"citations",citations);
    }
    private void end(long id,String state,String code,String body){
        data.db.update("""
            UPDATE qa_runs r JOIN qa_messages a ON a.id=r.assistant_message_id
            SET r.status=?,r.error_code=?,r.latency_ms=GREATEST(0,TIMESTAMPDIFF(MICROSECOND,r.created_at,UTC_TIMESTAMP(3)) DIV 1000),
            a.status=?,a.body=?,a.refusal_reason=?
            WHERE a.id=? AND r.status='RUNNING' AND a.status='GENERATING' AND r.prompt_version='q3-v1'
            """,state,code,state,body,state.equals("REFUSED")?code:null,id);
        var close=connections.remove(id);
        if(close!=null)close.run();
    }
    @Scheduled(fixedDelay=15000)
    public void recover(){
        for(long id:data.db.queryForList("""
            SELECT assistant_message_id FROM qa_runs WHERE status='RUNNING' AND prompt_version='q3-v1'
            AND created_at<=UTC_TIMESTAMP(3)-INTERVAL 180 SECOND LIMIT 100
            """,Long.class))end(id,"FAILED","RUN_TIMEOUT","");
    }
    public Object stop(long actor,long id){
        owned(actor,id);
        end(id,"STOPPED","USER_STOP","");
        return result(actor,id);
    }
    private void check(long actor,long id,List<Candidate> hits,String hash){
        sessions.authorize(actor);
        if(data.count("SELECT COUNT(*) "+JOIN+" WHERE a.id=? AND s.user_id=? AND s.archived_at IS NULL"+LIVE,id,actor)!=1)
            throw new Failure("RUN_TIMEOUT");
        var current=eligibility.eligible(hits.stream().map(c->Long.valueOf(c.evidence().revisionId())).distinct().toList());
        for(var hit:hits){
            var e=hit.evidence();
            if(!current.getOrDefault(Long.valueOf(e.revisionId()),List.of()).contains(e)
                ||hit.signals().stream().anyMatch(s->s.artifactId()!=null&&!fence.canRead(Long.parseLong(s.artifactId()),hash)))
                throw new Failure("EVIDENCE_REVOKED");
        }
    }
    private List<Object> history(long session,long id){
        var pairs=new LinkedList<Object>();
        int remaining=8000;
        for(var row:data.db.queryForList("SELECT u.body AS question,a.body,a.id "+JOIN+
            " WHERE s.id=? AND a.id<? AND a.status='COMPLETED' AND r.status='SUCCEEDED' AND r.prompt_version='q3-v1' ORDER BY a.id DESC LIMIT 20",session,id)){
            String question=sid(row.get("question")),answer=sid(row.get("body"));
            remaining-=question.codePointCount(0,question.length())+answer.codePointCount(0,answer.length());
            if(remaining<0)break;
            boolean valid=true;
            for(var h:data.db.queryForList("SELECT revision_id,evidence_id,quote_hash FROM qa_retrieval_hits h JOIN qa_runs r ON r.id=h.run_id WHERE r.assistant_message_id=?",row.get("id"))){
                long rev=number(h.get("revision_id"));
                if(eligibility.eligible(List.of(rev)).getOrDefault(rev,List.of()).stream().noneMatch(e->
                    e.evidenceId().equals(sid(h.get("evidence_id")))&&e.quoteHash().equals(h.get("quote_hash"))))valid=false;
            }
            if(valid)pairs.addFirst(map("user",question,"assistant",answer));
        }
        return pairs;
    }
    private void prepare(long run,Result result,List<Candidate> hits){
        var channels=new HashSet<String>();
        hits.forEach(h->h.signals().forEach(s->channels.add(s.channel())));
        String route=channels.isEmpty()?"REFUSE":channels.size()==1?channels.iterator().next():"HYBRID";
        var config=map("phase","STREAMING","generation",result.generation(),"configHash",result.configHash(),
            "topK",5,"unavailable",result.unavailable(),"signals",hits.stream().map(Candidate::signals).toList());
        if(data.db.update("UPDATE qa_runs SET route=?,retrieval_config=? WHERE id=? AND status='RUNNING'",
            route,json.valueToTree(config).toString(),run)!=1)throw new Failure("RUN_ENDED");
        int rank=0;
        for(var hit:hits){
            var e=hit.evidence();var signal=hit.signals().get(0);
            data.insert("""
                INSERT INTO qa_retrieval_hits(run_id,rank_no,channel,revision_id,segment_id,raw_metric,metric_name,
                normalized_score,content_snapshot,artifact_id,evidence_id,document_id,parse_run_id,reading_edition_id,locator,quote_hash)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,run,++rank,signal.channel(),e.revisionId(),e.segmentId(),signal.rawMetric(),signal.metricName(),
                hit.score(),hit.context(),signal.artifactId(),e.evidenceId(),e.documentId(),e.parseRunId(),e.readingEditionId(),e.locator().toString(),e.quoteHash());
        }
    }
    private static final Pattern KEY=Pattern.compile("\\[C([1-9]|10)\\]");
    private void commit(long actor,long id,long run,List<Candidate> hits,String hash,String answer,GenerationClient.Usage usage){
        var keys=new TreeSet<Integer>();
        var matcher=KEY.matcher(answer);
        while(matcher.find())keys.add(Integer.valueOf(matcher.group(1)));
        if(keys.isEmpty()||keys.last()>hits.size()||KEY.matcher(answer).replaceAll("").contains("[C"))
            throw new Failure("INVALID_CITATION");
        tx.executeWithoutResult(t->{
            // Serialize publication and rights changes only during the final SQL transaction.
            data.row("SELECT id FROM sys_users WHERE id=? FOR SHARE",actor);
            for(var hit:hits){
                var e=hit.evidence();
                data.db.queryForList("""
                    SELECT d.id FROM source_documents d JOIN revision_evidence v ON v.document_id=d.id
                    WHERE v.revision_id=? ORDER BY d.id FOR SHARE
                    """,e.revisionId());
                data.row("""
                    SELECT c.id FROM content_resources c JOIN sys_users u ON c.owner_id=u.id
                    WHERE c.id=? FOR SHARE
                    """,e.resourceId());
                for(var signal:hit.signals())if(signal.artifactId()!=null){
                    data.row("SELECT id FROM rag_index_head WHERE id=1 FOR SHARE");
                    var artifact=data.row("SELECT snapshot_id FROM rag_index_artifacts WHERE id=? FOR SHARE",signal.artifactId());
                    fence.requireSnapshot(number(artifact.get("snapshot_id")),true);
                }
            }
            check(actor,id,hits,hash);
            if(data.db.update("""
                UPDATE qa_runs r JOIN qa_messages a ON a.id=r.assistant_message_id
                SET r.status='SUCCEEDED',r.model_name=?,r.input_tokens=?,r.output_tokens=?,
                r.latency_ms=TIMESTAMPDIFF(MICROSECOND,r.created_at,UTC_TIMESTAMP(3)) DIV 1000,
                a.status='COMPLETED',a.body=? WHERE r.id=?
                """+LIVE,usage.model(),usage.input(),usage.output(),answer,run)==0)throw new Failure("RUN_TIMEOUT");
            for(int k:keys){
                var e=hits.get(k-1).evidence();
                if(data.db.update("""
                    INSERT INTO qa_citations(message_id,citation_no,retrieval_hit_id,revision_id,segment_id,title_snapshot,
                    quote_snapshot,evidence_id,document_id,parse_run_id,reading_edition_id,locator,quote_hash)
                    SELECT ?,rank_no,id,revision_id,segment_id,?,?,evidence_id,document_id,parse_run_id,reading_edition_id,locator,quote_hash
                    FROM qa_retrieval_hits WHERE run_id=? AND rank_no=? AND evidence_id=? AND revision_id=?
                    """,id,e.titleSnapshot(),e.quoteText(),run,k,e.evidenceId(),e.revisionId())!=1)
                    throw new Failure("INVALID_CITATION");
            }
        });
    }
    public void stream(long actor,long id,BiConsumer<String,Object> send){
        var row=owned(actor,id);
        long run=number(row.get("runId"));
        if(data.db.update("""
            UPDATE qa_runs SET retrieval_config=JSON_OBJECT('phase','CLAIMED')
            WHERE id=? AND status='RUNNING' AND retrieval_config->>'$.phase'='WAITING'
            AND created_at>UTC_TIMESTAMP(3)-INTERVAL 180 SECOND
            """,run)!=1)throw ApiException.conflict("回答已领取或结束，请查看消息状态");
        boolean acquired=slots.tryAcquire();
        try{
            send.accept("meta",map("messageId",sid(id),"runId",sid(run)));
            if(!acquired)throw new Failure("GENERATION_BUSY");
            String question=sid(row.get("question"));
            Result result;
            if(row.get("revisionId")==null)result=retrieval.retrieve(actor,question,5);
            else{
                long revision=number(row.get("revisionId"));
                var scoped=eligibility.eligible(List.of(revision)).getOrDefault(revision,List.of()).stream().limit(5)
                    .map(e->new Candidate(e,e.titleSnapshot()+"\n"+e.quoteText(),
                        List.of(new Signal("STRUCTURED",null,"context_revision",null,1)),1.0/61)).toList();
                result=new Result(null,null,List.of(),scoped);
            }
            var hits=new ArrayList<Candidate>();
            var evidence=new ArrayList<Object>();
            int budget=16000;
            for(var h:result.candidates()){
                String text=h.context();
                int n=text.codePointCount(0,text.length());
                if(n>8000||n>budget||text.isBlank())continue;
                budget-=n;hits.add(h);
                evidence.add(map("key","C"+hits.size(),"text",text));
            }
            check(actor,id,hits,result.configHash());
            tx.executeWithoutResult(t->prepare(run,result,hits));
            if(hits.isEmpty())end(id,"REFUSED","NO_EVIDENCE","当前没有可核验的资料支持回答。");
            else{
                var request=map("runId",sid(run),"promptVersion","q3-v1","question",question,
                    "history",history(number(row.get("sessionId")),id),"evidence",evidence);
                var answer=new StringBuilder();
                check(actor,id,hits,result.configHash());
                var usage=client.generate(request,text->{
                    check(actor,id,hits,result.configHash());
                    if(answer.isEmpty())data.db.update("UPDATE qa_runs SET first_token_ms=TIMESTAMPDIFF(MICROSECOND,created_at,UTC_TIMESTAMP(3)) DIV 1000 WHERE id=? AND status='RUNNING'",run);
                    answer.append(text);
                    if(answer.codePointCount(0,answer.length())>16000)throw new Failure("GENERATION_OUTPUT_LIMIT");
                    send.accept("delta",map("text",text));
                },close->{connections.put(id,close);check(actor,id,hits,result.configHash());});
                commit(actor,id,run,hits,result.configHash(),answer.toString(),usage);
            }
        }catch(java.io.UncheckedIOException disconnected){
            end(id,"STOPPED","DISCONNECTED","");return;
        }catch(RuntimeException ex){
            end(id,"FAILED",ex instanceof Failure?ex.getMessage():"GENERATION_FAILED","");
        }finally{
            connections.remove(id);
            if(acquired)slots.release();
        }
        Map<String,Object> terminal;
        try{terminal=result(actor,id);}
        catch(ApiException revoked){
            send.accept("error",map("id",sid(id),"status","FAILED","errorCode","ACCESS_REVOKED","body","","citations",List.of()));
            return;
        }
        for(var citation:(List<?>)terminal.get("citations"))send.accept("citation",citation);
        send.accept("FAILED".equals(terminal.get("status"))?"error":"done",terminal);
    }
}
