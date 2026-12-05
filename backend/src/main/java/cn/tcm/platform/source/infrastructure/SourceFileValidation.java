package cn.tcm.platform.source.infrastructure;

import cn.tcm.platform.source.domain.SourceLimits;

import cn.tcm.platform.common.ApiException;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.pdfbox.Loader;

public final class SourceFileValidation {
    private SourceFileValidation() {}
    public static String validate(String name,byte[] bytes){
        Path temp=null;try{temp=Files.createTempFile("source-validation-",".bin");Files.write(temp,bytes);return validate(name,temp,SourceLimits.DEFAULTS);}
        catch(IOException e){throw ApiException.invalid("文件格式或内容无效");}finally{if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}}
    }
    public static String validate(String name,Path file,SourceLimits limits){
        String lower=name.toLowerCase(Locale.ROOT);
        try {
            if(Files.size(file)==0||Files.size(file)>limits.maxOriginalBytes())throw new IOException("Original limit");
            if(lower.endsWith(".txt")){
                var decoder=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
                boolean nonblank=false;long chars=0;char[] buffer=new char[8192];
                try(var reader=new InputStreamReader(Files.newInputStream(file),decoder)){int n;while((n=reader.read(buffer))!=-1){chars+=n;if(chars>2_000_000)throw new IOException("Text limit");for(int i=0;i<n;i++){char c=buffer[i];if(c<32&&c!='\n'&&c!='\r'&&c!='\t'&&c!='\f')throw new IOException("Control character");if(!Character.isWhitespace(c))nonblank=true;}}}
                try(var input=Files.newInputStream(file)){String prefix=new String(input.readNBytes(8),StandardCharsets.US_ASCII);if(prefix.startsWith("PK")||prefix.startsWith("%PDF-")||prefix.startsWith("MZ"))throw new IOException("Text signature");}
                if(!nonblank)throw new IOException("Blank text");return "text/plain";
            }
            if(lower.endsWith(".docx")){
                try(var archive=new SourceArchive(file,limits)){
                    var factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);factory.setFeature("http://xml.org/sax/features/external-general-entities",false);factory.setFeature("http://xml.org/sax/features/external-parameter-entities",false);factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
                    byte[] type=archive.get("[Content_Types].xml"),document=archive.get("word/document.xml");if(type==null||document==null)throw new IOException("Missing document");
                    var types=factory.newDocumentBuilder().parse(new ByteArrayInputStream(type));boolean standard=false;var overrides=types.getElementsByTagNameNS("http://schemas.openxmlformats.org/package/2006/content-types","Override");for(int i=0;i<overrides.getLength();i++){var item=(org.w3c.dom.Element)overrides.item(i);if(item.getAttribute("PartName").equals("/word/document.xml")&&item.getAttribute("ContentType").equals("application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"))standard=true;}
                    var dom=factory.newDocumentBuilder().parse(new ByteArrayInputStream(document));if(!standard||!"document".equals(dom.getDocumentElement().getLocalName())||!"http://schemas.openxmlformats.org/wordprocessingml/2006/main".equals(dom.getDocumentElement().getNamespaceURI()))throw new IOException("Invalid DOCX");
                }
                return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            }
            if(lower.endsWith(".doc")){
                try(var ole=new org.apache.poi.poifs.filesystem.POIFSFileSystem(file.toFile(),true)){
                    var root=ole.getRoot();if(!root.hasEntry("WordDocument")||root.hasEntry("EncryptedPackage")||root.hasEntry("EncryptionInfo"))throw new IOException("Not binary Word");
                    byte[] fib;try(var word=root.createDocumentInputStream("WordDocument")){fib=word.readNBytes(32);}
                    if(fib.length<32)throw new IOException("Missing Word FIB");var header=ByteBuffer.wrap(fib).order(ByteOrder.LITTLE_ENDIAN);int signature=Short.toUnsignedInt(header.getShort(0)),version=Short.toUnsignedInt(header.getShort(2)),flags=Short.toUnsignedInt(header.getShort(10));
                    if(signature!=0xA5EC||version<0xC1||(flags&0x8100)!=0||!root.hasEntry((flags&0x200)==0?"0Table":"1Table"))throw new IOException("Unsupported or encrypted binary Word");
                }
                return "application/msword";
            }
            if(lower.endsWith(".epub")){EpubFiles.validate(file,limits);return "application/epub+zip";}
            if(lower.endsWith(".pdf")){
                try(var input=Files.newInputStream(file)){if(!Arrays.equals(input.readNBytes(5),"%PDF-".getBytes(StandardCharsets.US_ASCII)))throw new IOException("PDF signature");}
                try(var pdf=Loader.loadPDF(file.toFile(),org.apache.pdfbox.io.IOUtils.createTempFileOnlyStreamCache())){
                    if(pdf.isEncrypted()||pdf.getNumberOfPages()<1||pdf.getNumberOfPages()>500)throw new IOException("Unsupported PDF");
                    long expanded=0;byte[] buffer=new byte[16384];
                    for(var page:pdf.getPages())for(var streams=page.getContentStreams();streams.hasNext();){try(var input=streams.next().createInputStream()){int n;while((n=input.read(buffer))!=-1){expanded+=n;if(expanded>limits.maxExpandedBytes())throw new IOException("PDF content limit");}}}
                }
                return "application/pdf";
            }
            throw new IOException("Extension");
        }catch(Exception e){throw ApiException.invalid("仅支持有效UTF-8 TXT、普通DOC、DOCX、未加密PDF和文本或固定版式EPUB，文件格式或内容无效");}
    }
}
