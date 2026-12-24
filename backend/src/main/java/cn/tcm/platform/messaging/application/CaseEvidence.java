package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Component
public class CaseEvidence {
    private final ContentSupport sql;
    public CaseEvidence(ContentSupport sql){this.sql=sql;}

    // Both member rows are already locked, just as for recall and personal deletion.
    void collect(long actor,long thread,long caseId,List<String> ids,String statement,String image,
                 boolean initial,LocalDateTime now){
        var selected=new TreeSet<Long>();
        if(ids!=null)for(String value:ids)if(!selected.add(id(value)))throw ApiException.invalid("请勿重复选择");
        if(selected.size()>MessageOperations.limit(sql,"evidence") || (initial && selected.isEmpty()))throw ApiException.invalid("请选择消息并检查当前证据条数限制");
        boolean other=false;
        for(long message:selected){
            var row=sql.row("""
                SELECT m.sender_id,m.created_at,m.message_type,m.content_text,s.target_type,s.target_id,s.target_version_id,s.note,
                       m.sticker_id,COALESCE(a.media_type,b.media_type) media_type,COALESCE(a.image_bytes,b.image_bytes) image_bytes
                FROM dm_messages m JOIN dm_participants p ON p.conversation_id=m.conversation_id AND p.user_id=?
                LEFT JOIN dm_requests r ON r.first_message_id=m.id
                LEFT JOIN dm_attachments a ON a.message_id=m.id AND a.status='BOUND'
                LEFT JOIN dm_stickers st ON st.id=m.sticker_id
                LEFT JOIN dm_attachments b ON b.id=st.attachment_id AND b.status='SYSTEM'
                LEFT JOIN dm_message_shares s ON s.message_id=m.id
                WHERE m.id=? AND m.conversation_id=? AND m.status='ACTIVE' AND m.seq_no>p.cleared_before_seq
                 AND NOT EXISTS(SELECT 1 FROM dm_message_hides h WHERE h.message_id=m.id AND h.user_id=p.user_id)
                 AND (r.id IS NULL OR r.status='ACCEPTED' OR m.sender_id=p.user_id OR (r.recipient_id=? AND (r.pending_slot IS NULL OR EXISTS(SELECT 1 FROM sys_users u WHERE u.id=r.sender_id AND u.status='ACTIVE'))))
                FOR UPDATE
                """,actor,message,thread,actor);
            other|=number(row.get("sender_id"))!=actor;
            String payload=sid(row.get("content_text"));
            if("SHARE".equals(row.get("message_type")))
                payload="分享 "+row.get("target_type")+" #"+row.get("target_id")+" 版本 "+row.get("target_version_id")
                        +" "+Objects.toString(row.get("note"),"");
            if("STICKER".equals(row.get("message_type"))) payload="系统表情 #"+row.get("sticker_id");
            if(Set.of("STICKER","IMAGE").contains(row.get("message_type")) && row.get("image_bytes")==null)throw ApiException.missing();
            save(caseId,actor,message,row.get("sender_id"),row.get("created_at"),payload,row,now);
        }
        if(initial && !other)throw ApiException.invalid("至少选择一条对方发送的消息");
        if(statement!=null && !statement.isBlank())save(caseId,actor,null,null,null,text(statement,2000,true),Map.of(),now);
        if(image!=null){
            var file=sql.row("""
                SELECT media_type,image_bytes FROM dm_attachments
                WHERE id=? AND owner_id=? AND status='TEMP' AND expires_at>? AND image_bytes IS NOT NULL FOR UPDATE
                """,id(image),actor,now);
            save(caseId,actor,null,null,null,"补充图片",file,now);
        }
    }

    private void save(long caseId,long actor,Long source,Object sender,Object sent,String body,
                      Map<String,Object> file,LocalDateTime now){
        sql.db.update("""
            INSERT INTO dm_evidence_snapshots(case_id,submitter_id,source_message_id,sender_id,sent_at,captured_at,
              payload,media_type,image_bytes,digest)
            VALUES(?,?,?,?,?,?,?,?,?,UNHEX(SHA2(CONCAT_WS('|',?,?,?,?,?,?,?,SHA2(COALESCE(?,''),256)),256)))
            """,caseId,actor,source,sender,sent,now,body,file.get("media_type"),file.get("image_bytes"),
                caseId,actor,source,sender,sent,now,body,file.get("image_bytes"));
    }
}
