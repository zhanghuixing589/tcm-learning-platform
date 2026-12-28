package cn.tcm.platform;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.recommendation.HomeRecommendations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import static cn.tcm.platform.recommendation.HomeRecommendations.Action.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties="tcm.jobs.enabled=false")
@Transactional
class HomeRecommendationIntegrationTest {
    @Autowired HomeRecommendations service;
    @Autowired ContentSupport c;

    private long previous;
    @org.junit.jupiter.api.BeforeEach void baseline() {
        previous=c.count("SELECT COALESCE(MAX(id),0) FROM content_resources");
    }
    long user() {
        long actor=c.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','首页测试')","home_"+UUID.randomUUID());
        c.db.update("INSERT INTO recommendation_feedback(user_id,resource_id,feedback_type) SELECT ?,id,'HIDE' FROM content_resources WHERE id<=? AND resource_type IN ('POST','ARTICLE')",actor,previous);
        return actor;
    }
    long section() {
        return c.db.queryForObject("SELECT id FROM community_sections WHERE code='purpose-discussion'",Long.class);
    }
    long publish(long owner,String type,long section) {
        long id=c.insert("INSERT INTO content_resources(resource_type,owner_id) VALUES(?,?)",type,owner);
        long rev=c.insert("INSERT INTO content_revisions(resource_id,version_no,title,body,created_by,revision_state,approved_at) VALUES(?,1,'首页样例','摘要',?,'APPROVED',UTC_TIMESTAMP(3))",id,owner);
        c.db.update("UPDATE content_resources SET visibility_status='PUBLISHED',published_revision_id=?,published_at=UTC_TIMESTAMP(3) WHERE id=?",rev,id);
        c.db.update("INSERT INTO community_post_profiles(resource_id,section_id) VALUES(?,?)",id,section);
        return id;
    }
    @SuppressWarnings("unchecked")
    List<Map<String,Object>> feed(long actor, UUID key) {
        return (List<Map<String,Object>>)service.discover(actor,key).get("items");
    }
    long target(long item){
        return c.db.queryForObject("SELECT resource_id FROM recommendation_items WHERE id=?",Long.class,item);
    }
    long first(long actor, UUID key) {
        return Long.parseLong(feed(actor,key).get(0).get("id").toString());
    }
    @Test void snapshotsExposureClickAndUndo() {
        long actor=user(),owner=user(),resource=publish(owner,"ARTICLE",section());
        UUID key=UUID.randomUUID();
        long item=first(actor,key);
        assertEquals(item,first(actor,key));
        assertEquals(resource,target(item));
        assertTrue(service.history(actor,1).isEmpty());
        service.act(actor,item,resource,EXPOSE);
        service.act(actor,item,resource,EXPOSE);
        service.act(actor,item,resource,CLICK);
        service.act(actor,item,resource,CLICK);
        assertEquals(1,service.history(actor,1).size());
        assertEquals(1,c.count("SELECT COUNT(*) FROM behavior_events WHERE recommendation_item_id=? AND behavior_type='RECOMMEND_CLICK'",item));
        service.act(actor,item,resource,HIDE);
        assertTrue(feed(actor,key).isEmpty());
        assertTrue(feed(actor,UUID.randomUUID()).isEmpty());
        service.act(actor,item,resource,UNDO);
        assertEquals(item,first(actor,key));
        c.db.update("UPDATE content_resources SET visibility_status='SUSPENDED' WHERE id=?",resource);
        assertTrue(feed(actor,key).isEmpty());
        assertTrue(service.history(actor,1).isEmpty());
        assertEquals(404,assertThrows(ApiException.class,()->service.act(actor,item,resource,CLICK)).status);
    }
    @Test void coldStartAndInterestAreBasedOnCurrentRelationships() {
        long actor=user(),a=user(),b=user(),viewer=user();
        long other=c.db.queryForObject("SELECT id FROM community_sections WHERE id<>? AND active=1 LIMIT 1",Long.class,section());
        long liked=publish(a,"POST",section()),related=publish(b,"ARTICLE",section()),hot=publish(a,"POST",other);
        c.db.update("INSERT INTO user_resource_history(user_id,resource_id,last_viewed_at,view_count) VALUES(?,?,UTC_TIMESTAMP(3),100)",viewer,hot);
        assertEquals(hot,target(first(actor,UUID.randomUUID())));
        c.db.update("INSERT INTO resource_likes(user_id,resource_id) VALUES(?,?)",actor,liked);
        long picked=first(actor,UUID.randomUUID());
        assertEquals(related,target(picked));
        assertEquals("SECTION",c.row("SELECT reason_code FROM recommendation_items WHERE id=?",picked).get("reason_code"));
        c.db.update("DELETE FROM resource_likes WHERE user_id=?",actor);
        assertEquals(hot,target(first(actor,UUID.randomUUID())));
    }
    @Test void sameDayTiesUsePublicationTimeRatherThanDraftId() {
        long actor=user(),newer=publish(user(),"ARTICLE",section()),older=publish(user(),"POST",section());
        c.db.update("UPDATE content_resources SET published_at=UTC_TIMESTAMP(3)-INTERVAL 2 HOUR WHERE id=?",older);
        assertEquals(newer,target(first(actor,UUID.randomUUID())));
    }
    @Test void requiresExposure() {
        long actor=user(),resource=publish(user(),"POST",section()),item=first(actor,UUID.randomUUID());
        assertEquals(409,assertThrows(ApiException.class,()->service.act(actor,item,resource,CLICK)).status);
    }
    @Test void rejectsAnotherAccount() {
        long actor=user(),resource=publish(user(),"POST",section()),item=first(actor,UUID.randomUUID());
        assertEquals(404,assertThrows(ApiException.class,()->service.act(user(),item,resource,EXPOSE)).status);
    }
    @Test void mismatchedResourceAndStatsAreProtected() {
        long actor=user(),resource=publish(user(),"POST",section()),item=first(actor,UUID.randomUUID());
        assertEquals(403,assertThrows(ApiException.class,()->service.metrics(actor)).status);
        assertEquals(404,assertThrows(ApiException.class,()->service.act(actor,item,resource+1,EXPOSE)).status);
    }
    @Test void revokedAuthorAndOwnContentAreExcluded() {
        long actor=user(),owner=user();
        publish(actor,"POST",section());
        publish(owner,"ARTICLE",section());
        c.db.update("UPDATE sys_users SET status='DISABLED' WHERE id=?",owner);
        assertTrue(feed(actor,UUID.randomUUID()).isEmpty());
    }
}
