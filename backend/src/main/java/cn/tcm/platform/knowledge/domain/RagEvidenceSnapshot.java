package cn.tcm.platform.knowledge.domain;

import com.fasterxml.jackson.databind.JsonNode;

/** Fixed evidence identity; never model-authored source IDs. */
public record RagEvidenceSnapshot(String resourceId,String revisionId,String evidenceId,String documentId,
    String parseRunId,String readingEditionId,String segmentId,JsonNode locator,String quoteText,
    String quoteHash,String titleSnapshot,int sourceLockVersion) {
    public RagEvidenceSnapshot {locator=locator.deepCopy();}
    @Override public JsonNode locator(){return locator.deepCopy();}
}
