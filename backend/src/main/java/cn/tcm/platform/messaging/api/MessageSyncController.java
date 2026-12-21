package cn.tcm.platform.messaging.api;

import cn.tcm.platform.common.*;
import cn.tcm.platform.messaging.application.*;
import cn.tcm.platform.messaging.infrastructure.MessageSockets;
import jakarta.servlet.http.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController
@RequestMapping("/api/v1/me")
@ConditionalOnProperty(name="tcm.messaging.enabled",havingValue="true")
public class MessageSyncController {
    private final MessageSync sync;
    private final UnreadService unread;
    private final MessageSockets sockets;
    public MessageSyncController(MessageSync sync,UnreadService unread,MessageSockets sockets) {
        this.sync=sync; this.unread=unread; this.sockets=sockets;
    }

    @GetMapping("/messages/sync")
    public ApiResponse<?> pull(Principal user,@RequestParam long cursor,@RequestParam(defaultValue="50") int limit) {
        return ApiResponse.ok(sync.pull(id(user.getName()),cursor,limit));
    }

    @GetMapping("/messages/unread-summary")
    public ApiResponse<?> summary(Principal user) { return ApiResponse.ok(unread.summary(id(user.getName()))); }

    @PutMapping("/conversations/{thread}/read")
    public ApiResponse<?> read(Principal user,@PathVariable long thread,@RequestBody UnreadService.Progress input) {
        return ApiResponse.ok(unread.mark(id(user.getName()),thread,input));
    }

    @PostMapping("/messages/socket-ticket")
    public ApiResponse<?> ticket(Principal user,HttpServletRequest request,HttpServletResponse response) {
        response.setHeader("Cache-Control","no-store");
        var family=(String)request.getAttribute("tcm.sessionFamily");
        var cv=(Number)request.getAttribute("tcm.credentialVersion");
        if(family==null || cv==null) throw ApiException.unauthorized();
        return ApiResponse.ok(sockets.issue(id(user.getName()),family,cv.intValue()));
    }
}
