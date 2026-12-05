package cn.tcm.platform.source.infrastructure;

import java.sql.Timestamp;
import java.time.ZoneOffset;
import java.util.*;

public final class SourceRows {
    private SourceRows() {}
    public static String utc(Object value){if(value==null)return null;if(value instanceof Timestamp t)return t.toLocalDateTime().toInstant(ZoneOffset.UTC).toString();if(value instanceof java.time.LocalDateTime t)return t.toInstant(ZoneOffset.UTC).toString();throw new IllegalArgumentException("Unsupported database timestamp");}
    public static Map<String,Object> map(Object... pairs){var result=new LinkedHashMap<String,Object>();for(int i=0;i<pairs.length;i+=2)result.put((String)pairs[i],pairs[i+1]);return result;}
    public static String id(Object value){return value==null?null:value.toString();}
}
