package cn.tcm.platform.operations.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.operations.application.NotificationService;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController @RequestMapping("/api/v1/me/notifications")
public class NotificationController {
 private final NotificationService notifications;
 public NotificationController(NotificationService notifications){this.notifications=notifications;}
 @GetMapping public ApiResponse<?> list(Principal user,@RequestParam(defaultValue="ALL") String status,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(notifications.list(id(user.getName()),status,page,pageSize));}
 @GetMapping("/unread-count") public ApiResponse<?> unread(Principal user){return ApiResponse.ok(notifications.unread(id(user.getName())));}
 @GetMapping("/{notificationId}") public ApiResponse<?> own(Principal user,@PathVariable String notificationId){return ApiResponse.ok(notifications.own(id(user.getName()),id(notificationId)));}
 @PutMapping("/{notificationId}/read") public ApiResponse<?> read(Principal user,@PathVariable String notificationId){return ApiResponse.ok(notifications.read(id(user.getName()),id(notificationId)));}
}
