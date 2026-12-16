package cn.tcm.platform.qa.domain;

import java.util.Objects;

/** Pure preconditions. Q1 must also enforce these with database CAS and attempt-isolated stores. */
public final class IndexArtifactPolicy {
    private IndexArtifactPolicy() {}
    public static boolean canCommit(String suppliedRun,String currentRun,boolean liveLease,String suppliedConfig,
                                    String currentConfig,int expected,int actual,String expectedDigest,String actualDigest) {
        return suppliedRun!=null&&!suppliedRun.isBlank()&&suppliedRun.equals(currentRun)&&liveLease
            &&suppliedConfig!=null&&!suppliedConfig.isBlank()&&suppliedConfig.equals(currentConfig)
            &&expected>=0&&expected==actual&&expectedDigest!=null&&!expectedDigest.isBlank()&&Objects.equals(expectedDigest,actualDigest);
    }
    public static boolean canRead(String artifactStatus,String generationStatus,long candidateGeneration,long activeGeneration) {
        return "READY".equals(artifactStatus)&&"ACTIVE".equals(generationStatus)&&candidateGeneration>0&&candidateGeneration==activeGeneration;
    }
    public static boolean canActivate(boolean vectorComplete,boolean graphComplete,boolean sameFactManifest) {
        return vectorComplete&&graphComplete&&sameFactManifest;
    }
}
