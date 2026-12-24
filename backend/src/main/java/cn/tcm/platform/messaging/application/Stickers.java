package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.infrastructure.DirectAccounts;
import cn.tcm.platform.messaging.infrastructure.DirectMessages;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.security.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class Stickers {
    private final ContentSupport sql;
    private final DirectAccounts accounts;
    private final DirectMessages messages;
    private final ChatImages images;

    public Stickers(ContentSupport sql,DirectAccounts accounts,DirectMessages messages,ChatImages images) {
        this.sql=sql;
        this.accounts=accounts;
        this.messages=messages;
        this.images=images;
    }

    private void authorize(long actor,boolean admin) {
        accounts.active(actor,false);
        if(admin) sql.require(actor,"message:sticker:manage");
    }

    private static final String JOIN=" FROM dm_stickers s JOIN dm_sticker_packs p ON p.id=s.pack_id ";
    private static final String LIVE="s.status='ON' AND p.status='ON'";

    static void requirePublished(ContentSupport sql,long sticker) {
        if(sql.db.queryForList("SELECT s.id"+JOIN+"WHERE s.id=? AND "+LIVE+" FOR SHARE",sticker).isEmpty())
            throw ApiException.conflict("表情不可用，请重新选择");
    }

    @Transactional(readOnly=true)
    public Map<String,Object> catalog(long actor,boolean admin) {
        authorize(actor,admin);
        var packs=sql.db.queryForList("""
            SELECT CAST(id AS CHAR) id,name,sort_order AS sortOrder,status,lock_version AS version
            FROM dm_sticker_packs
            """+(admin?"":" WHERE status='ON'")+" ORDER BY sort_order,id");
        var items=sql.db.queryForList("""
            SELECT CAST(s.id AS CHAR) id,CAST(s.pack_id AS CHAR) packId,s.name,s.sort_order AS sortOrder,
             s.status,s.lock_version AS version,IF(f.user_id IS NULL,0,1) favorite
            """+JOIN+" LEFT JOIN dm_sticker_favorites f ON f.sticker_id=s.id AND f.user_id=? "+
            (admin?"":" WHERE "+LIVE)+" ORDER BY p.sort_order,p.id,s.sort_order,s.id",actor);
        return map("packs",packs,"items",items);
    }

    @Transactional
    public void favorite(long actor,long sticker,boolean add) {
        authorize(actor,false);
        if(add) {
            requirePublished(sql,sticker);
            sql.db.update("INSERT INTO dm_sticker_favorites(user_id,sticker_id) VALUES(?,?) ON DUPLICATE KEY UPDATE sticker_id=sticker_id",actor,sticker);
        } else sql.db.update("DELETE FROM dm_sticker_favorites WHERE user_id=? AND sticker_id=?",actor,sticker);
    }

    public ChatImages.Image image(long actor,long sticker,Long message,boolean admin) {
        authorize(actor,admin);
        if(message!=null) {
            var source=messages.source(actor,messages.thread(actor,message),message);
            if(!sid(sticker).equals(source.stickerId())) throw ApiException.missing();
        }
        String access=admin?"":message==null?" AND "+LIVE:" AND s.status<>'BLOCKED'";
        var file=sql.row("SELECT a.media_type,a.image_bytes"+JOIN+
            "JOIN dm_attachments a ON a.id=s.attachment_id AND a.status='SYSTEM' WHERE s.id=?"+access,sticker);
        return new ChatImages.Image((String)file.get("media_type"),(byte[])file.get("image_bytes"));
    }

    public record Edit(String name,Integer sortOrder,String status,Long version) {
        String checkedName(boolean pack) {
            if(name==null || name.isBlank() || name.length()>48 || sortOrder==null || status==null
                || !(pack?Set.of("ON","OFF"):Set.of("ON","OFF","BLOCKED")).contains(status))
                throw ApiException.invalid("请检查名称、排序和上架状态");
            return name.strip();
        }
    }

    @Transactional
    public String save(long actor,boolean pack,Long key,Edit edit) {
        authorize(actor,true);
        String name=edit.checkedName(pack);
        if(key==null) return sid(sql.insert("INSERT INTO dm_sticker_packs(name,sort_order,status) VALUES(?,?,?)",
            name,edit.sortOrder(),edit.status()));
        String table=pack?"dm_sticker_packs":"dm_stickers";
        if(sql.db.update("UPDATE "+table+" SET name=?,sort_order=?,status=?,lock_version=lock_version+1 WHERE id=? AND lock_version=?",
            name,edit.sortOrder(),edit.status(),key,edit.version())!=1)
            throw ApiException.conflict("内容已变更，请刷新后重试");
        return sid(key);
    }

    @Transactional
    public String upload(long actor,long pack,String name,int order,MultipartFile file) throws NoSuchAlgorithmException {
        authorize(actor,true);
        String title=new Edit(name,order,"OFF",null).checkedName(false);
        sql.row("SELECT id FROM dm_sticker_packs WHERE id=?",pack);
        var image=images.decode(file,true);
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(image.bytes());
        try {
            long attachment=sql.insert("""
                INSERT INTO dm_attachments(owner_id,object_key,media_type,byte_size,checksum,status,image_bytes)
                VALUES(?,?,?,?,?,'SYSTEM',?)
                """,actor,"system/"+HexFormat.of().formatHex(hash),image.mime(),image.bytes().length,hash,image.bytes());
            return sid(sql.insert("INSERT INTO dm_stickers(pack_id,attachment_id,name,sort_order,status) VALUES(?,?,?,?,'OFF')",
                pack,attachment,title,order));
        } catch(org.springframework.dao.DuplicateKeyException duplicate) {
            throw ApiException.conflict("该表情文件已存在");
        }
    }
}
