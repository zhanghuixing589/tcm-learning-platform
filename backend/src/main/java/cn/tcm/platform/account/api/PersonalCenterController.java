package cn.tcm.platform.account.api;

import cn.tcm.platform.account.application.*;
import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.community.application.CommunityArticleService;
import cn.tcm.platform.community.api.CommunityArticleDtos.RevisionLock;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.security.Principal;
/*个人中心模块：
负责用户资料、关注关系、内容收藏、文章管理、头像上传等功能
* */
@RestController @RequestMapping("/api/v1")
public class PersonalCenterController {
    private final PersonalCenterService service;//个人资料、关注关系、内容列表
    private final AvatarService avatars;//头像上传
    private final CommunityArticleService articles;//文章管理
    //对比@Autowired，构造函数注入更简洁，更易读，更易测试（不为空）
    public PersonalCenterController(PersonalCenterService service, AvatarService avatars, CommunityArticleService articles) {
        this.service = service;
        this.avatars = avatars;
        this.articles = articles;
    }
    //获取当前用户id
    // Principal 是 Java 标准接口，Spring Security 认证通过后会自动填充，getName() 返回的通常是用户名，这里被设计成直接存 userId14
    private static long id(Principal principal) {return Long.parseLong(principal.getName());}
    //id-查看者ID，被查看者ID，同一个p是当前用户自己查看自己的资料（部分隐私）
    @GetMapping("/me/profile-summary") public ApiResponse<?> summary(Principal p){return ApiResponse.ok(service.summary(id(p),id(p)));}
    //查看公开用户资料
    @GetMapping("/users/{userId}/profile") public ApiResponse<?> profile(Principal p,@PathVariable long userId){return ApiResponse.ok(service.publicSummary(id(p),userId));}
    //关注用户
    @PutMapping("/users/{userId}/follow") public ApiResponse<?> follow(Principal p,@PathVariable long userId){return ApiResponse.ok(service.follow(id(p),userId,true));}
    @DeleteMapping("/users/{userId}/follow") public ApiResponse<?> unfollow(Principal p,@PathVariable long userId){return ApiResponse.ok(service.follow(id(p),userId,false));}

    //查询当前用户的关注列表/粉丝列表
    @GetMapping("/me/{kind:following|followers}")
    public ApiResponse<?> relationships(
            Principal p,//当前经过身份认证的用户
            @PathVariable String kind,//用于获取 URL 路径中的参数
            @RequestParam(defaultValue="1")int page,//用于获取 URL 中的查询参 page页数
            @RequestParam(defaultValue="20")int pageSize,//pagesize页的大小
            @RequestParam(required=false)String q)//搜索的关键字-不是必须的
    {return ApiResponse.ok(
            service.relationships(id(p),
                    kind.equals("followers"), //返回Boolean true-查询粉丝 false-查询关注
                    page,pageSize,q));}
    @GetMapping("/users/{userId}/{kind:following|followers}") public ApiResponse<?> publicRelationships(Principal p,@PathVariable long userId,@PathVariable String kind,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int pageSize,@RequestParam(required=false)String q){return ApiResponse.ok(service.relationships(id(p),userId,kind.equals("followers"),page,pageSize,q));}
    //多种kind直接获取到值匹配，不能用Boolean，否则会报错
    @GetMapping("/me/{kind:bookmarks|history|publications|likes|received-likes}")
    public ApiResponse<?> contents(Principal p,@PathVariable String kind,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int pageSize,@RequestParam(required=false)String q,@RequestParam(required=false)String type,@RequestParam(required=false)String status){return ApiResponse.ok(service.contents(id(p),id(p),kind,page,pageSize,q,type,status));}
    @GetMapping("/users/{userId}/publications")
    public ApiResponse<?> publications(Principal p,@PathVariable long userId,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int pageSize,@RequestParam(required=false)String q,@RequestParam(required=false)String type,@RequestParam(required=false)String status){return ApiResponse.ok(service.contents(-1,userId,"publications",page,pageSize,q,type,status));}
    //删除游览历史-resourceId-指定删除 删除全部
    @DeleteMapping("/me/history/{resourceId}") public ApiResponse<?> deleteHistory(Principal p,@PathVariable long resourceId){service.deleteHistory(id(p),resourceId);return ApiResponse.ok(null);}
    @DeleteMapping("/me/history") public ApiResponse<?> clearHistory(Principal p){service.deleteHistory(id(p),null);return ApiResponse.ok(null);}
    @GetMapping("/resources/{resourceId}") public ApiResponse<?> detail(Principal p,@PathVariable long resourceId){return ApiResponse.ok(service.detail(id(p),resourceId));}
   //收藏bookmark 点赞like
    @PutMapping("/resources/{resourceId}/{kind:bookmark|like}") public ApiResponse<?> interact(Principal p,@PathVariable long resourceId,@PathVariable String kind){return ApiResponse.ok(service.interaction(id(p),resourceId,kind.equals("bookmark"),true));}
    @DeleteMapping("/resources/{resourceId}/{kind:bookmark|like}") public ApiResponse<?> removeInteraction(Principal p,@PathVariable long resourceId,@PathVariable String kind){return ApiResponse.ok(service.interaction(id(p),resourceId,kind.equals("bookmark"),false));}
    //获取当前登录用户身份，接收文章内容，防止重复提交，创建属于该用户的文章，并返回创建结果。
    @PostMapping("/me/articles") @ResponseStatus(HttpStatus.CREATED)//创建成功状态码
    public ApiResponse<?> create(Principal p, @RequestHeader("Idempotency-Key") String key,//本质是请求头 同一个动作重复--相同key可以防止重复提交（）具体在service层实现
                                 @RequestBody PersonalCenterDtos.ArticleInput input) {//将前端传入的文章内容input（JSON）封装成ArticleInput对象
        return ApiResponse.ok(articles.create(id(p), key, input));
    }
    //查询自己发布文章详情
    @GetMapping("/me/articles/{resourceId}")
    public ApiResponse<?> article(Principal p, @PathVariable long resourceId) {
        return ApiResponse.ok(articles.own(id(p), resourceId));
    }
    //查询自己发布内容的详情 --范围更广文章、帖子、讨论等等
    @GetMapping("/me/publications/{resourceId}")
    public ApiResponse<?> publication(Principal p, @PathVariable long resourceId) {
        return ApiResponse.ok(service.publication(id(p), resourceId));
    }
    //修改自己的（草稿）文章 id-修改者 resourceId-被修改的文章 input-修改内容
    @PatchMapping("/me/articles/{resourceId}")
    public ApiResponse<?> update(Principal p, @PathVariable long resourceId, @RequestBody PersonalCenterDtos.ArticleInput input) {
        return ApiResponse.ok(articles.update(id(p), resourceId, input));
    }
    //删除自己的文章 baseRevisionId-版本号 lockVersion-锁版本号（并发控制）
    @DeleteMapping("/me/articles/{resourceId}")
    public ApiResponse<?> delete(Principal p, @PathVariable long resourceId, @RequestParam(required = false) String baseRevisionId,
                                 @RequestParam(required = false) Integer lockVersion) {
        articles.delete(id(p), resourceId, baseRevisionId, lockVersion);
        return ApiResponse.ok(null);
    }
    @PostMapping("/me/articles/{resourceId}/submit")
    public ApiResponse<?> submit(Principal p, @PathVariable long resourceId, @RequestHeader("Idempotency-Key") String key,
                                 @Valid @RequestBody RevisionLock input) {
        return ApiResponse.ok(articles.submit(id(p), resourceId, key, input));
    }
    //撤回自己的文章--独立的业务行为 不用PATCH而是POST
    @PostMapping("/me/articles/{resourceId}/withdraw")
    public ApiResponse<?> withdraw(Principal p, @PathVariable long resourceId, @RequestHeader("Idempotency-Key") String key,
                                   @Valid @RequestBody RevisionLock input) {
        return ApiResponse.ok(articles.withdraw(id(p), resourceId, key, input));
    }
    //对已经发布的文章发起新版本的修改
    @PostMapping("/me/articles/{resourceId}/revise")
    public ApiResponse<?> revise(Principal p, @PathVariable long resourceId, @RequestHeader("Idempotency-Key") String key,
                                 @Valid @RequestBody RevisionLock input) {
        return ApiResponse.ok(articles.revise(id(p), resourceId, key, input));
    }
    //上传头像 MultipartFile 是 Spring 提供的接口，用于接收前端上传的文件
    @PostMapping("/me/avatar") public ApiResponse<?> upload(Principal p,@RequestParam("file")MultipartFile file){return ApiResponse.ok(avatars.upload(id(p),file));}
    @GetMapping("/users/{userId}/avatar") public ResponseEntity<byte[]> avatar(@PathVariable long userId){return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).header("X-Content-Type-Options","nosniff").header("Cache-Control","private, no-cache").body(avatars.read(userId));}
}
