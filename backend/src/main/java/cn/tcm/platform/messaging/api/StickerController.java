package cn.tcm.platform.messaging.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.messaging.application.Stickers;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.security.*;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController
@ConditionalOnProperty(name="tcm.messaging.enabled",havingValue="true")
@RequestMapping("/api/v1")
public class StickerController {
    private final Stickers stickers;
    public StickerController(Stickers stickers) { this.stickers=stickers; }

    @GetMapping("/me/stickers")
    public ApiResponse<?> list(Principal p) {
        return ApiResponse.ok(stickers.catalog(id(p.getName()),false));
    }

    @PutMapping("/me/stickers/{key}/favorite")
    public ApiResponse<?> favorite(Principal p,@PathVariable long key,@RequestParam boolean enabled) {
        stickers.favorite(id(p.getName()),key,enabled);
        return ApiResponse.ok(enabled);
    }

    @GetMapping("/me/stickers/{key}/image")
    public ResponseEntity<byte[]> image(Principal p,@PathVariable long key,@RequestParam(required=false) Long messageId) {
        return image(p,key,messageId,false);
    }

    @GetMapping("/admin/stickers/{key}/image")
    public ResponseEntity<byte[]> preview(Principal p,@PathVariable long key) {
        return image(p,key,null,true);
    }

    private ResponseEntity<byte[]> image(Principal p,long key,Long message,boolean admin) {
        var file=stickers.image(id(p.getName()),key,message,admin);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff")
            .contentType(MediaType.parseMediaType(file.mime())).body(file.bytes());
    }

    @GetMapping("/admin/stickers")
    public ApiResponse<?> manage(Principal p) {
        return ApiResponse.ok(stickers.catalog(id(p.getName()),true));
    }

    @PostMapping("/admin/sticker-packs")
    public ApiResponse<?> create(Principal p,@RequestBody Stickers.Edit edit) {
        return ApiResponse.ok(stickers.save(id(p.getName()),true,null,edit));
    }

    @PutMapping("/admin/{kind:sticker-packs|stickers}/{key}")
    public ApiResponse<?> update(Principal p,@PathVariable String kind,@PathVariable long key,@RequestBody Stickers.Edit edit) {
        return ApiResponse.ok(stickers.save(id(p.getName()),kind.equals("sticker-packs"),key,edit));
    }

    @PostMapping("/admin/sticker-packs/{pack}/stickers")
    public ApiResponse<?> upload(Principal p,@PathVariable long pack,@RequestParam String name,
        @RequestParam int sortOrder,@RequestParam MultipartFile file) throws NoSuchAlgorithmException {
        return ApiResponse.ok(stickers.upload(id(p.getName()),pack,name,sortOrder,file));
    }
}
