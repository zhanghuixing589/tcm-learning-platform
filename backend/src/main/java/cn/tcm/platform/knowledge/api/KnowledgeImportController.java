package cn.tcm.platform.knowledge.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.knowledge.application.KnowledgeImports;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/knowledge-imports")
public class KnowledgeImportController {
    private final KnowledgeImports imports;
    public KnowledgeImportController(KnowledgeImports imports){this.imports=imports;}
    private static long actor(Principal p){return Long.parseLong(p.getName());}

    public record Composition(@NotBlank @Size(max=16384) String text,boolean exact){}

    @GetMapping("/formula-drafts/{resourceId}")
    public ApiResponse<?> formulaInput(Principal p,@PathVariable long resourceId){
        return ApiResponse.ok(imports.formulaInput(actor(p),resourceId));
    }

    @PostMapping("/formula-preview")
    public ApiResponse<?> composition(Principal p,@Valid @RequestBody Composition input){
        return ApiResponse.ok(imports.composition(actor(p),input.text(),input.exact()));
    }

    @PostMapping("/preview")
    public ApiResponse<?> preview(Principal p,@RequestParam MultipartFile file){
        return ApiResponse.ok(imports.preview(actor(p),file));
    }
    @PostMapping
    public ApiResponse<?> stage(Principal p,@RequestParam MultipartFile file,@RequestParam String type,
                                @RequestParam List<String> fields){
        return ApiResponse.ok(imports.stage(actor(p),file,type,fields));
    }
    @GetMapping
    public ApiResponse<?> list(Principal p,@RequestParam(defaultValue="1") int page){
        return ApiResponse.ok(imports.batches(actor(p),page));
    }
    @GetMapping("/{id}")
    public ApiResponse<?> rows(Principal p,@PathVariable long id,@RequestParam(defaultValue="") String issue,
                               @RequestParam(defaultValue="") String q,@RequestParam(defaultValue="1") int page){
        return ApiResponse.ok(imports.rows(actor(p),id,issue,q,page));
    }
    public record Selection(@NotNull @Size(min=1,max=50) List<@NotNull @Positive Integer> rows){}
    public record Decision(@NotBlank String action,@NotNull @PositiveOrZero Integer expectedVersion,
                           @Size(max=20) String revisionId,@Size(max=160) String name){}

    @GetMapping("/{id}/rows/{no}/formulas")
    public ApiResponse<?> formulas(Principal p,@PathVariable long id,@PathVariable int no,
                                   @RequestParam(defaultValue="1") int page){
        return ApiResponse.ok(imports.formulas(actor(p),id,no,page));
    }

    @PostMapping("/{id}/rows/{no}/decision")
    public ApiResponse<?> decide(Principal p,@PathVariable long id,@PathVariable int no,
                                  @Valid @RequestBody Decision input){
        return ApiResponse.ok(imports.decide(actor(p),id,no,input));
    }
    @PostMapping("/{id}/drafts")
    public ApiResponse<?> drafts(Principal p,@PathVariable long id,@Valid @RequestBody Selection selection){
        return ApiResponse.ok(imports.drafts(actor(p),id,selection.rows()));
    }
}
