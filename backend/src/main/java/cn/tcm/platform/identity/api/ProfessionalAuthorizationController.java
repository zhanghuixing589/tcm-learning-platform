package cn.tcm.platform.identity.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.identity.application.ProfessionalAuthorizationService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/v1")
public class ProfessionalAuthorizationController {
    private final ProfessionalAuthorizationService service;
    public ProfessionalAuthorizationController(ProfessionalAuthorizationService service){this.service=service;}
    private long actor(Principal p){return Long.parseLong(p.getName());}
    @GetMapping("/professional/classifications/{kind}/{target}") public ApiResponse<?> classification(Principal p,@PathVariable String kind,@PathVariable long target){return ApiResponse.ok(service.classification(actor(p),kind,target));}
    @PostMapping("/professional/classifications/{task}/supplement") public ApiResponse<?> supplement(Principal p,@PathVariable long task,@RequestBody ProfessionalAuthorizationService.ClassificationInput input){return ApiResponse.ok(service.supplement(actor(p),task,input));}
    @PostMapping("/reviews/{task}/professional-confirmation") public ApiResponse<?> confirm(Principal p,@PathVariable long task,@RequestBody ProfessionalAuthorizationService.ClassificationInput input){return ApiResponse.ok(service.confirm(actor(p),task,input));}
    @GetMapping("/admin/professional/authorizations") public ApiResponse<?> grants(Principal p,@RequestParam long userId){return ApiResponse.ok(service.grants(actor(p),userId));}
    @PostMapping("/admin/professional/authorizations") @ResponseStatus(HttpStatus.CREATED) public ApiResponse<?> grant(Principal p,@RequestBody ProfessionalAuthorizationService.GrantInput input){return ApiResponse.ok(service.saveGrant(actor(p),null,input));}
    @PatchMapping("/admin/professional/authorizations/{id}") public ApiResponse<?> grant(Principal p,@PathVariable long id,@RequestBody ProfessionalAuthorizationService.GrantInput input){return ApiResponse.ok(service.saveGrant(actor(p),id,input));}
    @GetMapping("/professional/submission-domains") public ApiResponse<?> submissionDomains(Principal p){return ApiResponse.ok(service.submissionDomains(actor(p)));}
    @GetMapping("/professional/domains") public ApiResponse<?> domains(Principal p){return ApiResponse.ok(service.domainList(actor(p),false));}
    @GetMapping("/admin/professional/domains") public ApiResponse<?> adminDomains(Principal p){return ApiResponse.ok(service.domainList(actor(p),true));}
    @PatchMapping("/admin/professional/domains/{id}") public ApiResponse<?> updateDomain(Principal p,@PathVariable long id,@RequestBody ProfessionalAuthorizationService.DomainInput input){return ApiResponse.ok(service.saveDomain(actor(p),id,input));}
    @PostMapping("/admin/professional/domains") @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<?> createDomain(Principal p,@RequestBody ProfessionalAuthorizationService.DomainInput input){return ApiResponse.ok(service.saveDomain(actor(p),null,input));}
}
