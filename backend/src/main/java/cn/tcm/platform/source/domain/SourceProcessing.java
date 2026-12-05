package cn.tcm.platform.source.domain;

public final class SourceProcessing {
    private SourceProcessing() {}
    public record Lease(long id,long documentId,long parseRunId,String runToken,String jobType,Long scienceRevisionId,Long productId){
        public Lease(long id,long documentId,long parseRunId,String runToken,String jobType){this(id,documentId,parseRunId,runToken,jobType,null,null);}
        public Lease(long id,long documentId,long parseRunId,String runToken){this(id,documentId,parseRunId,runToken,"PARSE");}
    }
    public record ParsedSegment(int segmentNo,String pageLabel,String headingPath,String body){}
}
