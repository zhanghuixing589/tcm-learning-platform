package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.infrastructure.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.application.DirectMessageTypes.*;

@Service
@Transactional(readOnly=true)
public class MessagePreferences {
    private final ContentSupport sql;
    private final DirectAccounts accounts;
    private final DirectConversations threads;
    private final MessageSync sync;
    private final Clock clock;

    public MessagePreferences(ContentSupport sql,DirectAccounts accounts,DirectConversations threads,MessageSync sync,Clock clock){
        this.sql=sql;
        this.accounts=accounts;
        this.threads=threads;
        this.sync=sync;
        this.clock=clock;
    }

    public record Options(Boolean requestAlert,Boolean previewEnabled,Boolean toastEnabled,Boolean badgeEnabled,
        Boolean dmSound,Boolean noticeSound,Boolean desktopEnabled,Boolean saveDrafts,
        Boolean announcementsEnabled,Boolean circlesEnabled,Boolean tasksEnabled,
        String sendShortcut,String retentionMode,String quietMode,String quietStart,String quietEnd) {
        void validate(){
            if(Arrays.asList(requestAlert,previewEnabled,toastEnabled,badgeEnabled,dmSound,noticeSound,
                    desktopEnabled,saveDrafts,announcementsEnabled,circlesEnabled,tasksEnabled,sendShortcut,
                    retentionMode,quietMode,quietStart,quietEnd).contains(null)
                    || !Set.of("ENTER","CTRL_ENTER").contains(sendShortcut)
                    || !Set.of("OFF","D30","D90","D180","Y1").contains(retentionMode)
                    || !Set.of("OFF","H1","H8","H24","DAILY","ALWAYS").contains(quietMode)
                    || !quietStart.matches("([01][0-9]|2[0-3]):[0-5][0-9]")
                    || !quietEnd.matches("([01][0-9]|2[0-3]):[0-5][0-9]")
                    || quietMode.equals("DAILY") && quietStart.equals(quietEnd))
                throw ApiException.invalid("消息设置无效，请检查免打扰起止时间和选项");
        }
    }

    public record Update(Scope dmScope,Long lockVersion,Options options,Boolean reset) {}
    public record Mute(Boolean muted) {}
    static final Options DEFAULTS=new Options(true,false,true,true,false,false,false,true,true,true,true,
        "ENTER","OFF","OFF","22:00","08:00");

    public static Map<String,Object> current(ContentSupport sql,long actor){
        var rows=sql.db.query("SELECT *,quiet_until<=UTC_TIMESTAMP(3) expired FROM user_message_settings WHERE user_id=?",(r,i)->{
            var o=new Options(r.getBoolean("request_alert"),r.getBoolean("preview_enabled"),
                r.getBoolean("toast_enabled"),r.getBoolean("badge_enabled"),r.getBoolean("dm_sound"),
                r.getBoolean("notice_sound"),r.getBoolean("desktop_enabled"),r.getBoolean("save_drafts"),
                r.getBoolean("announcements_enabled"),r.getBoolean("circles_enabled"),r.getBoolean("tasks_enabled"),
                r.getString("send_shortcut"),r.getString("retention_mode"),
                r.getBoolean("expired")?"OFF":r.getString("quiet_mode"),
                r.getString("quiet_start"),r.getString("quiet_end"));
            return map("dmScope",r.getString("dm_scope"),"lockVersion",r.getLong("lock_version"),
                "options",o,"quietUntil",r.getBoolean("expired")?null:utc(r.getObject("quiet_until",LocalDateTime.class)));
        },actor);
        return rows.isEmpty()?map("dmScope","EVERYONE","lockVersion",0,"options",DEFAULTS,"quietUntil",null):rows.get(0);
    }

    public Map<String,Object> get(long actor){
        accounts.active(actor,false);
        var result=current(sql,actor);
        result.put("mutedThreads",muted(sql,actor));
        return result;
    }

    static List<String> muted(ContentSupport sql,long actor){
        return sql.db.queryForList("""
            SELECT conversation_id FROM dm_participants WHERE user_id=?
            AND (mute_forever=1 OR muted_until>UTC_TIMESTAMP(3)) ORDER BY conversation_id
            """,String.class,actor);
    }

    @Transactional
    public Map<String,Object> save(long actor,Update input){
        boolean reset=Boolean.TRUE.equals(input.reset);
        var o=reset?DEFAULTS:input.options;
        if(o!=null)o.validate();
        accounts.changeScope(actor,reset?Scope.EVERYONE:input.dmScope,input.lockVersion);
        if(o!=null){
            var prior=current(sql,actor);
            LocalDateTime until=null;
            if(o.quietMode.startsWith("H")){
                Instant now=clock.instant();
                var old=(Options)prior.get("options");
                Instant previous=prior.get("quietUntil")==null?null:Instant.parse((String)prior.get("quietUntil"));
                Instant end=o.quietMode.equals(old.quietMode) && previous!=null
                        ? previous : now.plus(Duration.ofHours(Integer.parseInt(o.quietMode.substring(1))));
                until=LocalDateTime.ofInstant(end,ZoneOffset.UTC);
            }
            sql.db.update("""
                UPDATE user_message_settings SET request_alert=?,preview_enabled=?,toast_enabled=?,badge_enabled=?,
                 dm_sound=?,notice_sound=?,desktop_enabled=?,save_drafts=?,announcements_enabled=?,circles_enabled=?,
                 tasks_enabled=?,send_shortcut=?,retention_mode=?,quiet_mode=?,quiet_start=?,quiet_end=?,quiet_until=?
                WHERE user_id=?
                """,o.requestAlert,o.previewEnabled,o.toastEnabled,o.badgeEnabled,o.dmSound,o.noticeSound,
                o.desktopEnabled,o.saveDrafts,o.announcementsEnabled,o.circlesEnabled,o.tasksEnabled,
                o.sendShortcut,o.retentionMode,o.quietMode,o.quietStart,o.quietEnd,until,actor);
        }
        if(reset)sql.db.update("UPDATE user_message_settings SET mention_scope='EVERYONE',interaction_disabled=NULL WHERE user_id=?",actor);
        sync.emit(actor,"SETTINGS_CHANGED",null);
        return get(actor);
    }

    @Transactional
    public boolean mute(long actor,long thread,Mute input){
        accounts.active(actor,true);
        if(input.muted==null)throw ApiException.invalid("请选择静音状态");
        threads.state(actor,thread);
        if(sql.db.update("""
            UPDATE dm_participants SET mute_forever=?,muted_until=NULL WHERE conversation_id=? AND user_id=?
             AND (mute_forever<>? OR muted_until IS NOT NULL)
            """,input.muted,thread,actor,input.muted)>0)sync.emit(actor,"SETTINGS_CHANGED",thread);
        return input.muted;
    }
}
