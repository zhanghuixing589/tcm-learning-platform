package cn.tcm.platform.knowledge.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class HerbImages {
    private final ContentSupport c;
    private final KnowledgeService knowledge;

    public HerbImages(ContentSupport c,KnowledgeService knowledge) {
        this.c=c;
        this.knowledge=knowledge;
    }

    static List<String> ids(ContentSupport c,long revision) {
        return c.db.queryForList("SELECT image_id FROM herb_revision_images WHERE revision_id=? ORDER BY position_no",String.class,revision);
    }

    public byte[] read(long actor,long resource,long revision,long image,boolean thumbnail) {
        knowledge.requireVersionAccess(actor,resource,revision);
        String column=thumbnail?"thumbnail":"photo";
        return (byte[])c.row("SELECT i."+column+" AS data FROM herb_revision_images r JOIN herb_images i ON i.id=r.image_id WHERE r.revision_id=? AND r.image_id=?",revision,image).get("data");
    }

    @Transactional
    public Map<String,Object> save(long actor,long resource,long revision,long expected,String order,List<MultipartFile> files) {
        var r=c.row("SELECT owner_id,lock_version FROM content_resources WHERE id=? AND resource_type='KNOWLEDGE' FOR UPDATE",resource);
        c.require(actor,"knowledge:submit");
        if(number(r.get("owner_id"))!=actor) throw ApiException.missing();
        var v=c.row("SELECT v.id,v.revision_state,n.knowledge_type FROM content_revisions v JOIN knowledge_revision_names n ON n.revision_id=v.id WHERE v.resource_id=? ORDER BY v.version_no DESC LIMIT 1 FOR UPDATE",resource);
        if(number(v.get("id"))!=revision || !"DRAFT".equals(v.get("revision_state")) || expected!=number(r.get("lock_version")))
            throw ApiException.conflict("稿件状态或版本已变化，请刷新后重试");
        if(!"HERB".equals(v.get("knowledge_type"))) throw ApiException.invalid("仅药材稿件可管理图片");
        var previous=ids(c,revision);
        var next=new ArrayList<String>();
        if(!order.isEmpty()) next.addAll(Arrays.asList(order.split(",",-1)));
        if(next.size()+files.size()>8) throw ApiException.invalid("每版最多 8 张图片");
        if(!previous.containsAll(next) || new HashSet<>(next).size()!=next.size())
            throw ApiException.invalid("图片重复或不属于此版本");
        for(var file:files) next.add(String.valueOf(store(file)));

        c.db.update("DELETE FROM herb_revision_images WHERE revision_id=?",revision);
        for(int i=0;i<next.size();i++)
            c.db.update("INSERT INTO herb_revision_images(revision_id,position_no,image_id) VALUES(?,?,?)",revision,i+1,id(next.get(i)));
        for(String old:previous) if(!next.contains(old))
            c.db.update("DELETE FROM herb_images WHERE id=? AND NOT EXISTS (SELECT 1 FROM herb_revision_images WHERE image_id=?)",old,old);
        c.db.update("UPDATE content_resources SET lock_version=lock_version+1 WHERE id=?",resource);
        c.audit(actor,"HERB_IMAGES_UPDATE","REVISION",revision);
        return map("imageIds",next,"lockVersion",expected+1);
    }

    private long store(MultipartFile file) {
        if(file.getSize()>5*1024*1024) throw new ApiException(413,"IMAGE_TOO_LARGE","单张图片不能超过 5 MB");
        try(var stream=file.getInputStream();var input=new MemoryCacheImageInputStream(stream)) {
            var readers=ImageIO.getImageReaders(input);
            if(!readers.hasNext()) throw new IOException();
            var reader=readers.next();
            try {
                var format=reader.getFormatName().toLowerCase(Locale.ROOT);
                if(!Set.of("jpeg","png").contains(format) || !("image/"+format).equals(file.getContentType())) throw new IOException();
                reader.setInput(input,true,true);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if(w>10000 || h>10000 || (long)w*h>16000000) throw ApiException.invalid("图片最长边限 10000 像素，总像素限 1600 万");
                reader.addIIOReadWarningListener((r,msg)->{throw ApiException.invalid("图片数据不完整");});
                var photo=reader.read(0);
                return c.insert("INSERT INTO herb_images(photo,thumbnail) VALUES(?,?)",jpeg(photo,2400),jpeg(photo,480));
            } finally { reader.dispose(); }
        } catch(IOException | IllegalArgumentException ex) {
            throw ApiException.invalid("请上传有效的 JPEG 或 PNG 图片");
        }
    }

    private static byte[] jpeg(BufferedImage source,int max) throws IOException {
        double scale=Math.min(1,(double)max/Math.max(source.getWidth(),source.getHeight()));
        int w=Math.max(1,(int)Math.round(source.getWidth()*scale));
        int h=Math.max(1,(int)Math.round(source.getHeight()*scale));
        var target=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        var g=target.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(source,0,0,w,h,Color.WHITE,null);
        } finally { g.dispose(); }
        var out=new ByteArrayOutputStream();
        if(!ImageIO.write(target,"jpeg",out)) throw new IOException();
        return out.toByteArray();
    }
}
