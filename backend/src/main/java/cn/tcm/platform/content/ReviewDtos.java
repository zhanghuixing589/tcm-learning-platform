package cn.tcm.platform.content;

import jakarta.validation.constraints.*;

public final class ReviewDtos {
    private ReviewDtos(){}
    public record Claim(@NotNull @Min(0) Integer lockVersion){}
    public record ProfessionalOpinion(String domainId,String decision,String note){}
    public record ScienceOpinion(String domainId,String outcome,String note,java.util.List<String> evidence){}
    public record Decision(@NotNull @Min(0) Integer lockVersion,@NotBlank String decision,@NotBlank @Size(max=10000) String note,java.util.List<String> acknowledgedWarnings,String approvedUse,java.util.Map<String,Object> approvedCoverage,String coverageSnapshotHash,java.util.List<ProfessionalOpinion> professionalOpinions,java.util.List<ScienceOpinion> scienceOpinions,String scienceCaseOutcome){
        public Decision(Integer lockVersion,String decision,String note){this(lockVersion,decision,note,null,null,null,null,null,null,null);}
        public Decision(Integer lockVersion,String decision,String note,java.util.List<String> warnings,String use,java.util.Map<String,Object> coverage,String hash){this(lockVersion,decision,note,warnings,use,coverage,hash,null,null,null);}
        public Decision(Integer lockVersion,String decision,String note,java.util.List<String> warnings,String use,java.util.Map<String,Object> coverage,String hash,java.util.List<ProfessionalOpinion> opinions){this(lockVersion,decision,note,warnings,use,coverage,hash,opinions,null,null);}
    }
}
