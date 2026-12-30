package cn.tcm.platform.knowledge.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.knowledge.application.HerbImages;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/knowledge/{id}/versions/{revision}/images")
public class HerbImageController {
    private final HerbImages images;
    public HerbImageController(HerbImages images) { this.images=images; }

    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<?> save(Principal principal, @PathVariable long id, @PathVariable long revision,
            @RequestParam long expectedVersion, @RequestParam String order,
            @RequestParam(required=false) List<MultipartFile> files) {
        return ApiResponse.ok(images.save(Long.parseLong(principal.getName()),id,revision,expectedVersion,
                order,files==null?List.of():files));
    }

    @GetMapping(value="/{image}",produces=MediaType.IMAGE_JPEG_VALUE)
    public ResponseEntity<byte[]> read(Principal principal, @PathVariable long id, @PathVariable long revision,
            @PathVariable long image, @RequestParam(defaultValue="false") boolean thumbnail) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG)
                .body(images.read(Long.parseLong(principal.getName()),id,revision,image,thumbnail));
    }
}
