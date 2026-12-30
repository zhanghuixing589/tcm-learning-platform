package cn.tcm.platform.knowledge.application;

import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

import static cn.tcm.platform.common.ApiException.invalid;

/** UTF-8 only. Archive members are streamed, never extracted to disk. */
public record ImportFile(String filename, List<String> headers, List<List<String>> rows) {
    private static final int LIMIT = 32 * 1024 * 1024;

    public static ImportFile read(MultipartFile file) {
        String name = Objects.toString(file.getOriginalFilename(), "");
        if (!safe(name) || file.isEmpty() || file.getSize() > LIMIT) throw invalid("文件名无效、文件为空或超过 32 MiB");
        try (var in = file.getInputStream()) {
            if (!name.toLowerCase(Locale.ROOT).endsWith(".zip")) return parse(name,name,in);
            try (var zip = new ZipInputStream(in)) {
                var entry = zip.getNextEntry();
                if (entry == null || !safe(entry.getName())) throw invalid("ZIP 仅允许一个根目录数据文件");
                var result = parse(name,entry.getName(),zip);
                if (zip.getNextEntry()!=null) throw invalid("ZIP 仅允许一个数据文件");
                return result;
            }
        } catch (IOException | IllegalArgumentException e) {
            throw invalid("无法读取文件，请检查 ZIP 完整性及 UTF-8 编码");
        }
    }

    private static boolean safe(String name) {
        return !name.isBlank() && name.length()<=255 && !name.contains("/") && !name.contains("\\")
            && !name.contains(":") && name.chars().noneMatch(Character::isISOControl);
    }

    private static ImportFile parse(String filename,String member,InputStream stream) throws IOException {
        String ext=member.toLowerCase(Locale.ROOT);
        boolean csv=ext.endsWith(".csv");
        if (!csv && !ext.endsWith(".tsv") && !ext.endsWith(".txt")) throw invalid("仅支持 CSV、TSV 或制表符 TXT");
        byte[] bytes=stream.readNBytes(LIMIT+1);
        if(bytes.length>LIMIT) throw invalid("解压后不能超过 32 MiB");
        String data=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        if(data.indexOf('\0')>=0) throw invalid("文件含无效字符");
        List<List<String>> records=new ArrayList<>();
        var row=new ArrayList<String>();
        var cell=new StringBuilder();
        boolean quoted=false, closed=false;
        int length=0;
        for(int i=data.startsWith("\uFEFF")?1:0;i<=data.length();i++){
            char c=i==data.length()?'\n':data.charAt(i);
            if(++length>16384) throw invalid("单条记录超过 16384 字符");
            if(csv && c=='"'){
                if(quoted && i+1<data.length() && data.charAt(i+1)=='"'){cell.append('"');i++;}
                else if(quoted){quoted=false;closed=true;}
                else if(cell.isEmpty() && !closed) quoted=true;
                else throw invalid("CSV 引号位置错误");
            } else if(!quoted && (c==(csv?',':'\t') || c=='\n' || c=='\r')){
                if(row.size()>=32) throw invalid("最多支持 32 列");
                row.add(cell.toString());
                cell.setLength(0);
                closed=false;
                if(c=='\n'||c=='\r'){
                    if(c=='\r' && i+1<data.length() && data.charAt(i+1)=='\n') i++;
                    if(row.stream().anyMatch(v->!v.isBlank())) {
                        if(records.size()>50000) throw invalid("最多支持 50000 条记录");
                        records.add(row);
                    }
                    row=new ArrayList<>();
                    length=0;
                }
            } else {
                if(closed) throw invalid("CSV 引号后应为分隔符或换行");
                cell.append(c);
            }
        }
        if(quoted || records.size()<2) throw invalid("请检查引号、表头和数据行");
        var headers=records.remove(0).stream().map(String::strip).toList();
        if(headers.size()<2 || headers.stream().anyMatch(h->h.length()>80)) throw invalid("请检查表头及分隔符");
        return new ImportFile(filename,headers,records);
    }
}
