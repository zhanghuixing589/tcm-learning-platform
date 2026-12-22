package cn.tcm.platform.operations.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.operations.application.NotificationService;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import cn.tcm.platform.messaging.application.InboxCommands;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController @RequestMapping("/api/v1/me/notifications")
public class NotificationController {
 private final NotificationService notifications;
 private final InboxCommands inbox;
 public NotificationController(NotificationService notifications,InboxCommands inbox){this.notifications=notifications;this.inbox=inbox;}
 @GetMapping public ApiResponse<?> list(Principal user,@RequestParam(defaultValue="ALL") String status,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize,
     @RequestParam(required=false) String category,@RequestParam(required=false) String subcategory){
     return ApiResponse.ok(inbox.list(id(user.getName()),status,page,pageSize,category,subcategory));
 }
 @GetMapping("/urgent") public ApiResponse<?> urgent(Principal user){
     return ApiResponse.ok(inbox.urgent(id(user.getName())));
 }
 @PostMapping("/{notificationId}/acknowledge")
 public ApiResponse<?> acknowledge(Principal user,@PathVariable String notificationId,@RequestBody InboxCommands.Acknowledge input){
     return ApiResponse.ok(inbox.acknowledge(id(user.getName()),id(notificationId),input));
 }
 @PostMapping("/read-all") public ApiResponse<?> readAll(Principal user,@RequestBody InboxCommands.Batch input){
     return ApiResponse.ok(inbox.readAll(id(user.getName()),input));
 }
 @PostMapping("/batch-hide") public ApiResponse<?> hide(Principal user,@RequestBody InboxCommands.Hide input){
     return ApiResponse.ok(inbox.hide(id(user.getName()),input));
 }
 @GetMapping("/unread-count") public ApiResponse<?> unread(Principal user){return ApiResponse.ok(notifications.unread(id(user.getName())));}
 @GetMapping("/{notificationId}") public ApiResponse<?> own(Principal user,@PathVariable String notificationId){return ApiResponse.ok(notifications.own(id(user.getName()),id(notificationId)));}
 @PutMapping("/{notificationId}/read") public ApiResponse<?> read(Principal user,@PathVariable String notificationId,@RequestBody(required=false) InboxCommands.Seen input){
     return ApiResponse.ok(inbox.read(id(user.getName()),id(notificationId),input));
 }
}
