package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.infrastructure.DirectAccounts;
import cn.tcm.platform.messaging.infrastructure.DirectMessages;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.*;
import java.security.*;
import java.time.*;
import java.util.*;

import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class ChatImages {
    private final ContentSupport sql;
    private final DirectAccounts accounts;
    private final DirectMessages messages;
    private final Clock clock;

    public ChatImages(ContentSupport sql,DirectAccounts accounts,DirectMessages messages,Clock clock) {
        this.sql=sql;
        this.accounts=accounts;
        this.messages=messages;
        this.clock=clock;
    }

    public record Image(String mime,byte[] bytes) {}

    Image decode(MultipartFile file,boolean sticker) {
        if (file.getSize()>MessageOperations.limit(sql,"imageMB")*1024*1024) throw new ApiException(413,"IMAGE_TOO_LARGE","图片超过当前大小限制");
        try {
            byte[] bytes=file.getBytes();
            try (var input=new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers=ImageIO.getImageReaders(input);
                if (!readers.hasNext()) throw new IOException();
                var reader=readers.next();
                try {
                    String mime="image/"+reader.getFormatName().toLowerCase(Locale.ROOT);
                    if ((!Set.of("image/png","image/jpeg","image/webp").contains(mime) && !(sticker && mime.equals("image/gif")))
                            || !mime.equals(file.getContentType())) throw new IOException();
                    reader.setInput(input,!sticker,true);
                    if ((long)reader.getWidth(0)*reader.getHeight(0)>25_000_000)
                        throw ApiException.invalid("图片像素过大，请缩小后发送");
                    reader.addIIOReadWarningListener((r,w)->{throw ApiException.invalid("图片数据不完整");});
                    int frames=sticker && mime.equals("image/gif") ? reader.getNumImages(true) : 1;
                    if (frames<1 || frames>120) throw ApiException.invalid("动图帧数应为 1 至 120");
                    long pixels=0;
                    for (int frame=0;frame<frames;frame++) {
                        pixels+=(long)reader.getWidth(frame)*reader.getHeight(frame);
                        if (pixels>25_000_000) throw ApiException.invalid("图片累计像素过大");
                        reader.read(frame).flush();
                    }
                    return new Image(mime,bytes);
                } finally { reader.dispose(); }
            }
        } catch (ApiException e) { throw e; }
        catch (IOException|RuntimeException e) { throw ApiException.invalid("请上传有效且格式匹配的图片"); }
    }

    @Transactional
    public Map<String,Object> upload(long actor,MultipartFile file) throws NoSuchAlgorithmException {
        accounts.active(actor,false);
        Image image=decode(file,false);
        var expires=LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC).plusDays(1);
        long attachment=sql.insert("""
             INSERT INTO dm_attachments(owner_id,object_key,media_type,byte_size,checksum,status,expires_at,image_bytes)
             VALUES(?,?,?,?,?,'TEMP',?,?)
             """,actor,UUID.randomUUID().toString(),image.mime(),image.bytes().length,
                MessageDigest.getInstance("SHA-256").digest(image.bytes()),expires,image.bytes());
        return map("attachmentId",sid(attachment),"expiresAt",utc(expires));
    }

    @Transactional(readOnly=true)
    public Image load(long actor,long attachment) {
        accounts.active(actor,false);
        var row=sql.row("SELECT conversation_id,message_id FROM dm_attachments WHERE id=? AND status='BOUND'",attachment);
        var source=messages.source(actor,number(row.get("conversation_id")),number(row.get("message_id")));
        if (!sid(attachment).equals(source.attachmentId())) throw ApiException.missing();
        var item=sql.row("SELECT media_type,image_bytes FROM dm_attachments WHERE id=? AND image_bytes IS NOT NULL",attachment);
        return new Image((String)item.get("media_type"),(byte[])item.get("image_bytes"));
    }

    public void bind(long actor,long attachment,long conversation,long message,LocalDateTime now,boolean copy) {
        int count=copy ? sql.db.update("""
                INSERT INTO dm_attachments(owner_id,conversation_id,message_id,object_key,media_type,byte_size,checksum,status,image_bytes)
                SELECT ?,?,?,?,media_type,byte_size,checksum,'BOUND',image_bytes FROM dm_attachments
                WHERE id=? AND status='BOUND' AND image_bytes IS NOT NULL
                """,actor,conversation,message,UUID.randomUUID().toString(),attachment)
                : sql.db.update("""
                UPDATE dm_attachments SET status='BOUND',conversation_id=?,message_id=?,expires_at=NULL
                WHERE id=? AND owner_id=? AND status='TEMP' AND expires_at>? AND image_bytes IS NOT NULL
                """,conversation,message,attachment,actor,now);
        if (count!=1) throw ApiException.missing();
    }
}
