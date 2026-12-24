package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.domain.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class MessageOperations {
    static final String NOTICE="announcements", TEMPLATE="notification-templates", RULE="message-risk-policies",
        MANAGE="notification:manage", REVIEW="notification:review", PUBLISH="notification:publish",
        DELIVERY="notification:delivery:manage", POLICY="message:risk-policy:manage", EDIT="notification:template:manage";
    public static final Map<String,Integer> LIMITS=Map.ofEntries(Map.entry("daily",10),Map.entry("minute",30),
        Map.entry("repeat",3),Map.entry("request",200),Map.entry("text",2000),Map.entry("imageMB",10),
        Map.entry("images",10),Map.entry("recall",120),Map.entry("forward",20),Map.entry("threads",5),
        Map.entry("evidence",20),Map.entry("cooldown",30));
    private final ContentSupport sql;
    private final ObjectMapper json;
    public MessageOperations(ContentSupport sql,ObjectMapper json){this.sql=sql;this.json=json;}

    public static int limit(ContentSupport sql,String key){
        Integer n=sql.db.queryForObject("""
            SELECT (SELECT JSON_UNQUOTE(JSON_EXTRACT(payload,?))+0 FROM message_ops_versions
             WHERE family='message-risk-policies' AND state='ACTIVE' AND due<=UTC_TIMESTAMP(3)
             ORDER BY due DESC,id DESC LIMIT 1)
            """,Integer.class,"$."+key);
        return n==null?LIMITS.get(key):n;
    }
    JsonNode parse(Object value){
        try{return json.readTree(sid(value));}catch(Exception e){throw new IllegalStateException(e);}
    }
    static void valid(boolean ok){if(!ok)throw ApiException.invalid("请检查参数、站内链接、模板变量或时间范围");}
    static void check(boolean ok){if(!ok)throw ApiException.conflict("版本或状态已变化，请刷新后重试");}
    static LocalDateTime time(JsonNode p,String key){
        String raw=p.path(key).asText("");
        if(raw.isEmpty())return null;
        try{return LocalDateTime.ofInstant(Instant.parse(raw),ZoneOffset.UTC);}
        catch(Exception e){throw ApiException.invalid("时间格式错误");}
    }
    void validate(String family,JsonNode p){
        valid(p.isObject());
        if(RULE.equals(family)){
            valid(p.size()==LIMITS.size());
            LIMITS.forEach((k,max)->valid(p.path(k).isInt() && p.get(k).asInt()>0 && p.get(k).asInt()<=max));
            valid(p.get("request").asInt()<=p.get("text").asInt());
            return;
        }
        p.fieldNames().forEachRemaining(k->valid(Set.of("title","body","priority","kind","path","scope","targets","ack","future","expires","code","template","button","image").contains(k)
            && (Set.of("ack","future").contains(k)?p.get(k).isBoolean():p.get(k).isTextual())));
        String priority=p.path("priority").asText(), kind=p.path("kind").asText();
        valid(Set.of("NORMAL","IMPORTANT","URGENT").contains(priority) && (!priority.equals("NORMAL")||!p.path("ack").asBoolean()));
        valid(Set.of("EMERGENCY_MAINTENANCE","MAJOR_SECURITY_RISK").contains(kind)
            || (kind.equals("ANNOUNCEMENT")&&!priority.equals("URGENT")));
        for(String field:List.of("title","body")){
            String value=text(p.path(field).asText(),field.equals("title")?160:10000,true);
            valid(value.equals(p.get(field).asText())&&!value.matches("(?is).*(https?://|www\\.).*"));
            String plain=TEMPLATE.equals(family)?value.replace("{name}","").replace("{topic}",""):value;
            valid(!plain.contains("{")&&!plain.contains("}")&&!plain.contains("${"));
        }
        String path=p.path("path").asText();
        valid(path.isEmpty()||NotificationPath.safePath(path)!=null);
        valid(Set.of("","botanical-chrysanthemum.webp","home-herbal-landscape.webp").contains(p.path("image").asText()));
        text(p.path("button").asText(),30,false);
        if(TEMPLATE.equals(family)){valid(p.path("code").asText().matches("[A-Z][A-Z_0-9]{2,49}"));return;}
        if(!p.path("template").asText().isEmpty())
            valid(sql.count("SELECT COUNT(*) FROM message_ops_versions WHERE family=? AND id=? AND state='ACTIVE'",TEMPLATE,id(p.get("template").asText()))==1);
        String scope=p.path("scope").asText(), targets=p.path("targets").asText();
        valid(scope.equals("ALL") || !p.path("future").asBoolean());
        switch(scope){
            case "ALL" -> valid(targets.isEmpty());
            case "USERS","ROLE","CIRCLE" -> {
                String[] ids=targets.split(",",-1);
                valid(ids.length<=500 && (scope.equals("USERS")||ids.length==1));
                for(String key:ids){
                    String table=scope.equals("ROLE")?"sys_roles":scope.equals("CIRCLE")?"community_circles":"sys_users";
                    valid(key.equals(sid(id(key))) && sql.count("SELECT COUNT(*) FROM "+table+" WHERE id=?",id(key))==1);
                }
            }
            default -> valid(false);
        }
        var expiry=time(p,"expires");
        valid(expiry==null||expiry.isAfter(LocalDateTime.now(ZoneOffset.UTC)));
    }
    static boolean needsReview(JsonNode p){
        return p.path("scope").asText().equals("ALL")||!p.path("priority").asText().equals("NORMAL");
    }
    void active(long actor){
        if(sql.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",actor)!=1)throw new ApiException(403,"FORBIDDEN","账号不可用");
    }
    @Transactional
    public Map<String,Object> command(long actor,String family,Long key,String action,JsonNode input,String token){
        active(actor);
        valid(token!=null && token.matches("[!-~]{8,128}") && input.isObject());
        boolean rule=family.equals(RULE), template=family.equals(TEMPLATE);
        String permission=rule?POLICY:template?EDIT:switch(action){
            case "review" -> REVIEW;
            case "publish","cancel","withdraw" -> PUBLISH;
            case "retry" -> DELIVERY;
            default -> MANAGE;
        };
        sql.require(actor,permission);
        if(family.equals("message-deliveries")){valid(action.equals("retry"));family=NOTICE;}
        valid(rule||template||family.equals(NOTICE));
        input.fieldNames().forEachRemaining(k->valid(Set.of("payload","reason","due","approve","lockVersion").contains(k)));
        valid(!input.has("payload")||Set.of("create","versions","correct").contains(action));
        String hash=HexFormat.of().formatHex(DirectText.hash(family+"/"+key+"/"+action+"/"+input));
        sql.db.update("""
            INSERT INTO message_ops_audit(actor,command_key,fingerprint,action) VALUES(?,?,?,?)
            ON DUPLICATE KEY UPDATE id=id
            """,actor,token,hash,action);
        var receipt=sql.row("SELECT * FROM message_ops_audit WHERE actor=? AND command_key=? FOR UPDATE",actor,token);
        check(hash.equals(receipt.get("fingerprint")));
        if(receipt.get("version_id")!=null)return map("id",sid(receipt.get("version_id")));
        var row=key==null?Map.<String,Object>of():sql.row("SELECT * FROM message_ops_versions WHERE id=? AND family=? FOR UPDATE",key,family);
        if(key!=null)check(number(row.get("revision"))==input.path("lockVersion").asLong());
        boolean mine=sid(actor).equals(sid(row.get("author")));
        String state=sid(row.get("state"));
        String reason=text(input.path("reason").asText(),300,rule||Set.of("review","withdraw","cancel","retry","rollback").contains(action));
        JsonNode p=key==null?input.path("payload"):parse(row.get("payload"));
        var now=LocalDateTime.now(ZoneOffset.UTC);
        if(Set.of("create","versions","correct","rollback").contains(action)){
            valid((key==null)==action.equals("create"));
            Object correction=null;
            if(action.equals("rollback"))check((rule||template)&&"ACTIVE".equals(state));
            if(action.equals("versions")){
                check(!rule&&!template&&mine&&Set.of("DRAFT","REJECTED","REVIEW","APPROVED","SCHEDULED").contains(state));
                sql.db.update("UPDATE message_ops_versions SET state='SUPERSEDED',revision=revision+1 WHERE id=?",key);
                correction=row.get("correction");
            }
            if(action.equals("correct")){check(!rule&&!template&&row.get("published")!=null);correction=key;}
            if(!action.equals("rollback"))p=input.path("payload");
            validate(family,p);
            state=rule?"REVIEW":template?"ACTIVE":"DRAFT";
            var due=rule?time(input,"due"):null;
            key=sql.insert("""
                INSERT INTO message_ops_versions(family,author,payload,state,previous_id,correction,due,expires)
                VALUES(?,?,?,?,?,?,?,?)
                """,family,actor,p.toString(),state,key,correction,due==null&&rule?now:due,time(p,"expires"));
        }else{
            valid(key!=null&&!template&&(!rule||action.equals("review")));
            switch(action){
                case "submit" -> {check(mine&&state.equals("DRAFT"));state=needsReview(p)?"REVIEW":"APPROVED";}
                case "review" -> {
                    check(state.equals("REVIEW")&&!mine);
                    valid(input.path("approve").isBoolean());
                    state=input.get("approve").asBoolean()?(rule?"ACTIVE":"APPROVED"):"REJECTED";
                    if(rule&&state.equals("ACTIVE"))
                        sql.db.update("UPDATE message_ops_versions SET due=GREATEST(due,UTC_TIMESTAMP(3)) WHERE id=?",key);
                    sql.db.update("UPDATE message_ops_versions SET reviewer=? WHERE id=?",actor,key);
                }
                case "publish" -> {
                    check(state.equals("APPROVED"));
                    var due=time(input,"due");
                    if(due==null||due.isBefore(now))due=now;
                    check(time(p,"expires")==null||time(p,"expires").isAfter(due));
                    sql.db.update("UPDATE message_ops_versions SET publisher=?,due=? WHERE id=?",actor,due,key);
                    state="SCHEDULED";
                }
                case "cancel" -> {check(state.equals("SCHEDULED"));state="CANCELLED";}
                case "withdraw" -> {
                    check(Set.of("LIVE","STOPPED").contains(state));
                    state="WITHDRAWN";
                    sql.db.update("UPDATE user_notifications SET withdrawn_at=? WHERE announcement_version_id=?",now,key);
                    sql.db.update("UPDATE message_delivery_targets SET state='CANCELLED' WHERE version_id=? AND state IN ('PENDING','FAILED')",key);
                }
                case "retry" -> {
                    check(state.equals("LIVE")&&(time(p,"expires")==null||time(p,"expires").isAfter(now)));
                    check(sql.db.update("UPDATE message_delivery_targets SET state='PENDING',retry_at=NULL WHERE version_id=? AND state='FAILED'",key)>0);
                }
                default -> valid(false);
            }
            sql.db.update("UPDATE message_ops_versions SET state=?,revision=revision+1 WHERE id=?",state,key);
        }
        sql.db.update("UPDATE message_ops_audit SET version_id=?,result=?,reason=? WHERE id=?",key,state,reason,receipt.get("id"));
        return map("id",sid(key));
    }
}
