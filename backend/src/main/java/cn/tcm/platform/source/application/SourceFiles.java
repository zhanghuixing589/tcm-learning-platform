package cn.tcm.platform.source.application;

import cn.tcm.platform.source.domain.SourceLimits;
import cn.tcm.platform.source.infrastructure.SourceFileMetadata;
import cn.tcm.platform.source.infrastructure.SourceFileValidation;
import cn.tcm.platform.source.infrastructure.SourceObjectStore;
import cn.tcm.platform.source.infrastructure.SourceRows;

import cn.tcm.platform.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

@Service
public class SourceFiles {
    public static final int MAX_BYTES=50*1024*1024;
    private final SourceAccess access;
    private final SourceObjectStore store;
    private final SourceLimits limits;
    private final Path tempRoot;
    public SourceFiles(SourceAccess access,SourceObjectStore store,SourceLimits limits,@Value("${tcm.storage.source-temp-directory:${java.io.tmpdir}/tcm-source-staging}")String tempRoot){this.access=access;this.store=store;this.limits=limits;this.tempRoot=Path.of(tempRoot).toAbsolutePath().normalize();}
    public record Download(String originalName,String mimeType,byte[] bytes){}
    @Transactional public Map<String,Object> upload(long user,MultipartFile file){
        access.require(user,"source:submit");
        return storeUpload(user,file);
    }
    @Transactional public Map<String,Object> uploadScience(long user,MultipartFile file){
        access.require(user,"science:submit");
        return storeUpload(user,file);
    }
    private Map<String,Object> storeUpload(long user,MultipartFile file){
        if(file.isEmpty()||file.getSize()>limits.maxOriginalBytes())throw ApiException.invalid("文件须非空且不超过配置的原件大小上限");
        String name=Objects.toString(file.getOriginalFilename(),"");
        // Name is metadata only. Never resolve any part of it as a filesystem path.
        name=name.replace('\\','/'); name=name.substring(name.lastIndexOf('/')+1).replaceAll("[\\p{Cntrl}]","").strip();
        if(name.isEmpty()||name.length()>255)throw ApiException.invalid("文件名长度不符合要求");
        try (var staged=stage(file.getInputStream())) {
            if(staged.size()!=file.getSize())throw ApiException.invalid("上传文件大小不一致");
            String mime=SourceFileValidation.validate(name,staged.path(),limits);String hash=staged.sha256();
            var existing=access.db.queryForList("SELECT id FROM file_objects WHERE sha256=?",hash);
            if(existing.isEmpty()) {
                SourceObjectStore.Stored object;
                try(var input=Files.newInputStream(staged.path())){object=store.put("originals/"+hash,input,staged.size(),mime);}
                // SHA256 is global, grants record every actual successful uploader.
                access.db.update("INSERT INTO file_objects(sha256,storage_backend,storage_bucket,storage_key,original_name,mime_type,byte_size,uploaded_by) VALUES(?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id",hash,object.backend(),object.bucket(),object.key(),name,mime,staged.size(),user);
            }
            var stored=access.db.queryForMap("SELECT * FROM file_objects WHERE sha256=?",hash);long id=((Number)stored.get("id")).longValue();
            boolean deduplicated=!stored.get("uploaded_by").toString().equals(Long.toString(user))||access.db.queryForObject("SELECT COUNT(*) FROM file_upload_grants WHERE file_id=? AND user_id=?",Long.class,id,user)>0;
            access.db.update("INSERT INTO file_upload_grants(file_id,user_id,original_name) VALUES(?,?,?) ON DUPLICATE KEY UPDATE file_id=file_id",id,user,name);
            String ownName=access.db.queryForObject("SELECT original_name FROM file_upload_grants WHERE file_id=? AND user_id=?",String.class,id,user);
            return SourceRows.map("id",Long.toString(id),"originalName",ownName,"mimeType",stored.get("mime_type"),"byteSize",stored.get("byte_size"),"sha256",hash,"deduplicated",deduplicated);
        }catch(IOException e){throw new ApiException(503,"STORAGE_UNAVAILABLE","文件暂时无法保存或读取");}
    }
    public Download read(long user,long id){
        if(!access.uploaded(user,id)){
            String scope="d.availability='ACTIVE' AND (("+access.professional.targetScopeSql(user,"document_id","d.id","SOURCE_ADMISSION")+") OR (d.review_state='APPROVED' AND d.availability='ACTIVE' AND d.public_download_allowed=1))";
            var args=new ArrayList<Object>();args.add(id);
            if(access.db.queryForObject("SELECT COUNT(*) FROM source_documents d WHERE d.file_id=? AND ("+scope+")",Long.class,args.toArray())==0)throw ApiException.missing();
        }
        var rows=access.db.queryForList("SELECT * FROM file_objects WHERE id=?",id);if(rows.isEmpty())throw ApiException.missing();var f=rows.get(0);
        var names=access.db.queryForList("SELECT original_name FROM file_upload_grants WHERE file_id=? AND user_id=?",String.class,id,user);
        if(names.isEmpty()){
            String scope="d.availability='ACTIVE' AND (("+access.professional.targetScopeSql(user,"document_id","d.id","SOURCE_ADMISSION")+") OR (d.review_state='APPROVED' AND d.availability='ACTIVE' AND d.public_download_allowed=1))";
            var args=new ArrayList<Object>();args.add(id);
            names=access.db.queryForList("SELECT COALESCE(g.original_name,'source-document') FROM source_documents d LEFT JOIN file_upload_grants g ON g.file_id=d.file_id AND g.user_id=d.submitted_by WHERE d.file_id=? AND ("+scope+") ORDER BY d.id LIMIT 1",String.class,args.toArray());
        }
        return new Download(names.isEmpty()?"source-document":names.get(0),(String)f.get("mime_type"),bytes(f));
    }
    byte[] bytes(Map<String,Object> row){
        var original=openOriginal(row);
        try(var input=original.stream()){
            byte[] bytes=input.readNBytes((int)limits.maxOriginalBytes()+1);
            if(bytes.length>limits.maxOriginalBytes())throw new IOException("Original limit");return bytes;
        }catch(IOException e){throw new ApiException(503,"STORAGE_UNAVAILABLE","原文件暂时不可读取");}
    }
    public record OriginalInput(String originalName,String mimeType,long byteSize,String sha256,InputStream stream){}
    /** Internal trusted-row entry point; request authentication and lease checks belong to the caller. */
    public OriginalInput openOriginal(Map<String,Object> row){
        try {
            var staged=stage(store.open(Objects.toString(row.get("storage_backend"),"LOCAL"),(String)row.get("storage_bucket"),(String)row.get("storage_key")));
            if(staged.size()!=((Number)row.get("byte_size")).longValue()||!staged.sha256().equals(row.get("sha256"))){staged.close();throw new IOException("Original integrity");}
            InputStream input;
            try{input=Files.newInputStream(staged.path());}catch(IOException failure){staged.close();throw failure;}
            var stream=new FilterInputStream(input){public void close()throws IOException{try{super.close();}finally{staged.close();}}};
            return new OriginalInput((String)row.get("original_name"),(String)row.get("mime_type"),staged.size(),staged.sha256(),stream);
        }catch(IOException e){throw new ApiException(503,"STORAGE_UNAVAILABLE","原文件暂时不可读取");}
    }
    public Map<String,Object> metadata(long actor,long fileId){
        if(!access.uploaded(actor,fileId))throw ApiException.missing();
        var rows=access.db.queryForList("SELECT * FROM file_objects WHERE id=?",fileId);if(rows.isEmpty())throw ApiException.missing();
        var names=access.db.queryForList("SELECT original_name FROM file_upload_grants WHERE file_id=? AND user_id=?",String.class,fileId,actor);
        var original=openOriginal(rows.get(0));
        try(var staged=stage(original.stream())){
            return SourceFileMetadata.read(staged.path(),original.mimeType(),names.isEmpty()?original.originalName():names.get(0),limits);
        }catch(IOException e){throw new ApiException(503,"STORAGE_UNAVAILABLE","文件元数据暂时不可读取");}
    }
    private record Staged(Path path,long size,String sha256)implements AutoCloseable{public void close()throws IOException{Files.deleteIfExists(path);}}
    private Staged stage(InputStream source)throws IOException{
        Path temp=null;boolean complete=false;
        try(source){
            Files.createDirectories(tempRoot);temp=Files.createTempFile(tempRoot,"original-",".bin");
            var digest=MessageDigest.getInstance("SHA-256");byte[] buffer=new byte[16384];long size=0;int n;
            try(var output=Files.newOutputStream(temp)){
                while((n=source.read(buffer))!=-1){size+=n;if(size>limits.maxOriginalBytes())throw ApiException.invalid("原件大小超过配置上限");digest.update(buffer,0,n);output.write(buffer,0,n);}
            }
            if(size==0)throw ApiException.invalid("原件不能为空");complete=true;return new Staged(temp,size,HexFormat.of().formatHex(digest.digest()));
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}finally{if(!complete&&temp!=null)Files.deleteIfExists(temp);}
    }
    public static String hash(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
