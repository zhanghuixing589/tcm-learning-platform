package cn.tcm.platform.science.application;

import cn.tcm.platform.science.infrastructure.ScienceRepository;
import cn.tcm.platform.source.application.SourceFiles;
import cn.tcm.platform.source.infrastructure.ReadingProductAccess;
import cn.tcm.platform.source.infrastructure.SourceReadingData;

import cn.tcm.platform.content.ContentSupport;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ScienceReaderTest {
    @Test void originalPreviewRequiresReadingPermissionAndRejectsNonPdf(){
        var repo=mock(ScienceRepository.class);var products=mock(ReadingProductAccess.class);var files=mock(SourceFiles.class);
        when(repo.readable(7,3,11L,false)).thenReturn(Map.of("id",11L,"file_id",8L));when(products.edition(11)).thenReturn(Map.of("id",101L,"format","TXT"));
        var reader=new ScienceReader(repo,products,mock(SourceReadingData.class),files);
        assertThrows(cn.tcm.platform.common.ApiException.class,()->reader.preview(7,3,11L));verifyNoInteractions(files);verify(repo).readable(7,3,11L,false);verify(repo,never()).readable(7,3,11L,true);
    }
    @Test void responsePinsResolvedRevisionWhenCurrentPointerChangesBetweenQueries(){
        var repo=mock(ScienceRepository.class);var products=mock(ReadingProductAccess.class);var data=mock(SourceReadingData.class);
        when(repo.support()).thenReturn(new ContentSupport(mock(JdbcTemplate.class)));
        Map<String,Object> first=Map.of("id",11L),next=Map.of("id",12L);
        when(repo.readable(7,3,null,false)).thenReturn(first,next);when(repo.readable(7,3,11L,false)).thenReturn(first);
        when(products.edition(11)).thenReturn(Map.of("id",101L));when(products.edition(12)).thenReturn(Map.of("id",102L));
        when(data.decoded(any(),any())).thenAnswer(call->call.getArgument(1));
        var reader=new ScienceReader(repo,products,data,mock(SourceFiles.class));var response=reader.reader(7,3,null);
        assertEquals("11",response.get("revisionId"));assertEquals("101",((Map<?,?>)response.get("edition")).get("id"));
        verify(repo,times(1)).readable(7,3,null,false);verify(products,never()).edition(12);
    }
}
