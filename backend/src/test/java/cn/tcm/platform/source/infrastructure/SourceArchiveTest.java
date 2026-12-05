package cn.tcm.platform.source.infrastructure;

import cn.tcm.platform.source.domain.SourceLimits;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SourceArchiveTest {
    @TempDir Path root;
    @Test void zipBudgetAndTraversalRemainEnforced()throws Exception{
        Path zip=root.resolve("limits.zip");try(var out=new ZipOutputStream(Files.newOutputStream(zip))){entry(out,"one",new byte[64]);entry(out,"two",new byte[64]);}
        assertThrows(IOException.class,()->new SourceArchive(zip,new SourceLimits(1024,100,5,200)));
        assertThrows(IOException.class,()->new SourceArchive(zip,new SourceLimits(1024,1024,1,200)));
        Path traversal=root.resolve("traversal.zip");try(var out=new ZipOutputStream(Files.newOutputStream(traversal))){entry(out,"../escape",new byte[1]);}
        assertThrows(IOException.class,()->new SourceArchive(traversal,SourceLimits.DEFAULTS));
    }
    private void entry(ZipOutputStream out,String name,byte[] body)throws IOException {
        out.putNextEntry(new ZipEntry(name));out.write(body);out.closeEntry();
    }
}
