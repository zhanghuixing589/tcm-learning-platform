package cn.tcm.platform.account.api;

import cn.tcm.platform.community.application.CommunityReference;
import cn.tcm.platform.messaging.application.Mentions;
import java.util.List;
/*
* 人中心模块的 DTO（Data Transfer Object，数据传输对象）集合类，主要用于定义前后端交互时的数据结构。
* */
public final class PersonalCenterDtos {
    private PersonalCenterDtos() {}
//    record 是 Java 16 正式引入的一种类定义方式，非常适合用于编写 DTO。
//    Java 会自动生成构造方法、字段访问方法、equals()、hashCode() 和 toString()。
//    Profile profile = new Profile(); profile.id();
    //Profile--用户基本资料 id--用户ID nickname--昵称 bio--简介 avatarUrl--头像地址 createdAt--创建时间 roles--角色列表
    public record Profile(String id,String nickname,String bio,String avatarUrl,String createdAt,List<String> roles) {}
    //Summary--用户概览 profile--用户基本资料 receivedLikes--收到的点赞数 followingCount--关注数 followerCount--粉丝数 following--是否关注 followsYou--是否被关注
    public record Summary(Profile profile,long receivedLikes,long followingCount,long followerCount,boolean following,boolean followsYou) {}
    //Relationship--用户关系 id--用户ID nickname--昵称 bio--简介 avatarUrl--头像地址 following--是否关注 followsYou--是否被关注
    public record Relationship(String id,String nickname,String bio,String avatarUrl,boolean following,boolean followsYou) {}
    //ContentItem--内容项 id--内容ID resourceType--资源类型 title--标题 summary--摘要 available--是否可用 occurredAt--发生时间
    // ownerId--所有者ID ownerNickname--所有者昵称 sourceName--来源名称 visibilityStatus--可见性状态 revisionState--修订状态
    // revisionId--修订ID likeCount--点赞数 bookmarkCount--收藏数
    public record ContentItem(String id,String resourceType,String title,String summary,boolean available,String occurredAt,
                              String ownerId,String ownerNickname,String sourceName,String visibilityStatus,String revisionState,String revisionId,
                              long likeCount,long bookmarkCount) {}
    //ArticleInput--文章输入参数 title--标题 body--内容 sourceFormat--源格式 sectionId--节ID
    // references--引用列表 baseRevisionId--基础修订ID lockVersion--锁版本 topicIds--主题ID列表
    public record ArticleInput(String title, String body, String sourceFormat, String sectionId,
                               List<CommunityReference> references, String baseRevisionId, Integer lockVersion, List<String> topicIds,List<Mentions.Mark> mentions) {}
}
