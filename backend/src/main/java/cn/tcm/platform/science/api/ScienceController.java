package cn.tcm.platform.science.api;

import cn.tcm.platform.science.application.ScienceCaseService;
import cn.tcm.platform.science.application.SciencePublicationService;
import cn.tcm.platform.science.application.ScienceReader;
import cn.tcm.platform.science.application.ScienceReviewService;
import cn.tcm.platform.science.application.ScienceService;
import cn.tcm.platform.source.application.SourceFiles;
import cn.tcm.platform.source.infrastructure.SourceObjectStore;

import cn.tcm.platform.common.ApiResponse;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.security.Principal;
import java.nio.charset.StandardCharsets;

@RestController @RequestMapping("/api/v1/science")
public class ScienceController {
    private final ScienceService service;private final ScienceReviewService reviews;private final SciencePublicationService publication;private final ScienceCaseService cases;private final ScienceReader reader;private final SourceFiles files;private final SourceObjectStore store;
    public ScienceController(ScienceService service,ScienceReader reader,SourceFiles files,SourceObjectStore store,ScienceReviewService reviews,SciencePublicationService publication,ScienceCaseService cases){this.reviews=reviews;this.publication=publication;this.cases=cases;this.service=service;this.reader=reader;this.files=files;this.store=store;}
    private long actor(Principal p){return Long.parseLong(p.getName());}
    @PostMapping("/files") public ApiResponse<?> upload(Principal p,@RequestParam("file")MultipartFile file){return ApiResponse.ok(files.uploadScience(actor(p),file));}
    @PostMapping("/resources/from-source/{sourceId}")
    public ApiResponse<?> fromSource(Principal p,@PathVariable long sourceId,@RequestBody ScienceService.SourceBook input){
        return ApiResponse.ok(service.fromSource(actor(p),sourceId,input));
    }
    @PostMapping("/resources") public ApiResponse<?> create(Principal p,@RequestBody ScienceService.Input input){return ApiResponse.ok(service.create(actor(p),input));}
    @GetMapping("/resources") public ApiResponse<?> mine(Principal p,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int pageSize){return ApiResponse.ok(service.mine(actor(p),page,pageSize));}
    @GetMapping("/resources/{id}") public ApiResponse<?> detail(Principal p,@PathVariable long id,@RequestParam(required=false)Long revisionId){return ApiResponse.ok(service.detail(actor(p),id,revisionId));}
    @PostMapping("/resources/{id}/revisions") public ApiResponse<?> revise(Principal p,@PathVariable long id,@RequestBody ScienceService.Input input){return ApiResponse.ok(service.revise(actor(p),id,input));}
    @PostMapping("/resources/{id}/process") public ApiResponse<?> process(Principal p,@PathVariable long id){return ApiResponse.ok(service.process(actor(p),id));}
    @GetMapping("/resources/{id}/reader") public ApiResponse<?> reader(Principal p,@PathVariable long id,@RequestParam(required=false)Long revisionId){return ApiResponse.ok(reader.reader(actor(p),id,revisionId));}
    @GetMapping("/resources/{id}/reader/units/{unit}") public ApiResponse<?> unit(Principal p,@PathVariable long id,@PathVariable long unit,@RequestParam(required=false)Long revisionId,@RequestParam(required=false)String mode){return ApiResponse.ok(reader.unit(actor(p),id,revisionId,unit,mode));}
    @GetMapping("/resources/{id}/reader/assets/{asset}") public ResponseEntity<InputStreamResource> asset(Principal p,@PathVariable long id,@PathVariable long asset,@RequestParam(required=false)Long revisionId){var a=reader.asset(actor(p),id,revisionId,asset);return ResponseEntity.ok().contentType(MediaType.parseMediaType(a.get("mime_type").toString())).contentLength(((Number)a.get("byte_size")).longValue()).header("Cache-Control","private, no-store").header("X-Content-Type-Options","nosniff").body(new InputStreamResource(store.open(a.get("storage_backend").toString(),(String)a.get("storage_bucket"),a.get("storage_key").toString())));}
    @GetMapping("/reading-history")
    public ApiResponse<?> recent(Principal p, @RequestParam(defaultValue="20") int limit) {
        return ApiResponse.ok(reader.recent(actor(p),limit));
    }
    @GetMapping("/resources/{id}/reading-progress") public ApiResponse<?> progress(Principal p,@PathVariable long id,@RequestParam(required=false)Long revisionId){return ApiResponse.ok(reader.progress(actor(p),id,revisionId));}
    @PutMapping("/resources/{id}/reading-progress") public ApiResponse<?> progress(Principal p,@PathVariable long id,@RequestParam(required=false)Long revisionId,@RequestBody JsonNode input){return ApiResponse.ok(reader.saveProgress(actor(p),id,revisionId,input));}
    @GetMapping("/resources/{id}/file") public ResponseEntity<InputStreamResource> original(Principal p,@PathVariable long id,@RequestParam(required=false)Long revisionId){var f=reader.original(actor(p),id,revisionId);return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.mimeType())).contentLength(f.byteSize()).header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(f.originalName(),StandardCharsets.UTF_8).build().toString()).header("Cache-Control","private, no-store").header("X-Content-Type-Options","nosniff").body(new InputStreamResource(f.stream()));}
    @GetMapping("/catalog") public ApiResponse<?> catalog(Principal p,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int pageSize,@RequestParam(required=false)String q,@RequestParam(required=false)String kind){return ApiResponse.ok(service.catalog(actor(p),page,pageSize,q,kind));}
    @GetMapping("/resources/{id}/original-preview") public ResponseEntity<InputStreamResource> preview(Principal p,@PathVariable long id,@RequestParam(required=false)Long revisionId){var f=reader.preview(actor(p),id,revisionId);return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).contentLength(f.byteSize()).header("Content-Disposition","inline").header("Cache-Control","private, no-store").header("X-Content-Type-Options","nosniff").body(new InputStreamResource(f.stream()));}
    @GetMapping("/operations") public ApiResponse<?> operations(Principal p,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int pageSize){return ApiResponse.ok(service.operations(actor(p),page,pageSize));}
    @PostMapping("/resources/{id}/submit") public ApiResponse<?> submit(Principal p,@PathVariable long id,@RequestBody SciencePublicationService.Version input){return ApiResponse.ok(reviews.submit(actor(p),id,input));}
    @PostMapping("/resources/{id}/risk") public ApiResponse<?> risk(Principal p,@PathVariable long id,@RequestBody ScienceReviewService.Risk input){return ApiResponse.ok(reviews.risk(actor(p),id,input));}
    @PostMapping("/resources/{id}/professional-referral") public ApiResponse<?> referral(Principal p,@PathVariable long id,@RequestBody SciencePublicationService.Version input){return ApiResponse.ok(reviews.refer(actor(p),id,input));}
    @PostMapping("/resources/{id}/publish") public ApiResponse<?> publish(Principal p,@PathVariable long id,@RequestBody SciencePublicationService.Version input){return ApiResponse.ok(publication.publish(actor(p),id,input));}
    @PostMapping("/resources/{id}/takedown") public ApiResponse<?> takedown(Principal p,@PathVariable long id,@RequestBody SciencePublicationService.Takedown input){return ApiResponse.ok(publication.takedown(actor(p),id,input));}
    @PostMapping("/resources/{id}/restore") public ApiResponse<?> restore(Principal p,@PathVariable long id,@RequestBody SciencePublicationService.Version input){return ApiResponse.ok(publication.restore(actor(p),id,input));}
    @PostMapping("/resources/{id}/shared-risks") public ApiResponse<?> sharedRisks(Principal p,@PathVariable long id,@RequestBody SciencePublicationService.SharedRisk input){return ApiResponse.ok(publication.sharedRisk(actor(p),id,input));}
    @PatchMapping("/resources/{id}/catalog") public ApiResponse<?> configure(Principal p,@PathVariable long id,@RequestBody ScienceService.CatalogInput input){return ApiResponse.ok(service.configure(actor(p),id,input));}
    @GetMapping("/cases") public ApiResponse<?> cases(Principal p){return ApiResponse.ok(cases.list(actor(p)));}
    @GetMapping("/cases/{id}") public ApiResponse<?> caseDetail(Principal p,@PathVariable long id){return ApiResponse.ok(cases.detail(actor(p),id));}
    @PostMapping("/takedowns/{id}/reviews") public ApiResponse<?> requestReview(Principal p,@PathVariable long id,@RequestBody ScienceCaseService.Request input){return ApiResponse.ok(cases.request(actor(p),id,input));}
    @PostMapping("/cases/{id}/coordinate") public ApiResponse<?> coordinate(Principal p,@PathVariable long id,@RequestBody ScienceCaseService.Coordination input){return ApiResponse.ok(cases.coordinate(actor(p),id,input));}
    @PostMapping("/cases/{id}/medical-referral") public ApiResponse<?> medicalReferral(Principal p,@PathVariable long id,@RequestBody java.util.Map<String,String> input){return ApiResponse.ok(cases.referMedical(actor(p),id,input.get("basis")));}

    @PostMapping("/resources/{id}/rights-revocation") public ApiResponse<?> revokeRights(Principal p,@PathVariable long id,@RequestBody SciencePublicationService.Revoke input){return ApiResponse.ok(publication.revokeRights(actor(p),id,input));}

}
