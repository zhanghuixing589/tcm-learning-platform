package cn.tcm.platform.identity.infrastructure;

import cn.tcm.platform.identity.domain.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface IdentityMapper extends BaseMapper<UserAccount> {
    @Insert("""
        INSERT INTO user_notifications(user_id,event_key,kind,title,body,relative_path)
        VALUES(#{user},#{event},#{kind},#{title},#{body},#{path}) ON DUPLICATE KEY UPDATE id=id
        """)
    void notice(@Param("user")long user,@Param("event")String event,@Param("kind")String kind,
                @Param("title")String title,@Param("body")String body,@Param("path")String path);
    @Select("SELECT * FROM sys_users WHERE username=#{username}") UserAccount byUsername(String username);
    @Select("SELECT * FROM sys_users WHERE id=#{id} FOR UPDATE") UserAccount lockUser(long id);
    @Select("SELECT r.code FROM sys_roles r JOIN sys_user_roles ur ON ur.role_id=r.id WHERE ur.user_id=#{id} ORDER BY r.id") List<String> roles(long id);
    @Select("SELECT DISTINCT p.code FROM sys_permissions p JOIN sys_role_permissions rp ON rp.permission_id=p.id JOIN sys_user_roles ur ON ur.role_id=rp.role_id WHERE ur.user_id=#{id} ORDER BY p.code") List<String> permissions(long id);
    @Insert("INSERT IGNORE INTO sys_user_roles(user_id,role_id,granted_by) SELECT #{userId},id,#{actor} FROM sys_roles WHERE code=#{code}")
    int grant(@Param("userId") long userId,@Param("code") String code,@Param("actor") Long actor);
    @Delete("DELETE FROM sys_user_roles WHERE user_id=#{id}") void clearRoles(long id);
    String USER_WHERE="<where>"
            +"<if test='q != null'> AND (u.username LIKE #{q} ESCAPE '!' OR u.nickname LIKE #{q} ESCAPE '!')</if>"
            +"<if test=\"status != 'ALL'\"> AND u.status=#{status}</if>"
            +"<if test=\"role != 'ALL'\"> AND EXISTS (SELECT 1 FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=u.id AND r.code=#{role})</if>"
            +"</where>";
    @Select("<script>SELECT u.* FROM sys_users u "+USER_WHERE+" ORDER BY u.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<UserAccount> users(@Param("limit")int limit,@Param("offset")int offset,@Param("q")String q,@Param("role")String role,@Param("status")String status);
    @Select("<script>SELECT COUNT(*) FROM sys_users u "+USER_WHERE+"</script>")
    long userCount(@Param("q")String q,@Param("role")String role,@Param("status")String status);
    @Update("UPDATE sys_users SET nickname=#{nickname},bio=#{bio} WHERE id=#{id}") void profile(@Param("id")long id,@Param("nickname")String nickname,@Param("bio")String bio);
    @Update("UPDATE sys_users SET last_login_at=UTC_TIMESTAMP(3) WHERE id=#{id}") void loginTime(long id);
    @Update("UPDATE sys_users SET status=#{status},credential_version=credential_version+1 WHERE id=#{id}") void status(@Param("id")long id,@Param("status")String status);
    @Select("SELECT * FROM auth_refresh_tokens WHERE token_hash=#{hash}") RefreshToken token(String hash);
    @Select("SELECT * FROM auth_refresh_tokens WHERE token_hash=#{hash} FOR UPDATE") RefreshToken lockToken(String hash);
    @Insert("INSERT INTO auth_refresh_tokens(user_id,token_hash,family_key,expires_at,absolute_expires_at) VALUES(#{userId},#{tokenHash},#{familyKey},#{expiresAt},#{absoluteExpiresAt})")
    @Options(useGeneratedKeys=true,keyProperty="id") void addToken(RefreshToken token);
    @Update("UPDATE auth_refresh_tokens SET revoked_at=UTC_TIMESTAMP(3),replaced_by_id=#{replacement} WHERE id=#{id}")
    void rotate(@Param("id")long id,@Param("replacement")long replacement);
    @Update("UPDATE auth_refresh_tokens SET revoked_at=COALESCE(revoked_at,UTC_TIMESTAMP(3)) WHERE family_key=#{family}") void revokeFamily(String family);
    @Update("UPDATE auth_refresh_tokens SET revoked_at=COALESCE(revoked_at,UTC_TIMESTAMP(3)) WHERE user_id=#{id}") void revokeUser(long id);
    @Select("SELECT COUNT(*) FROM auth_refresh_tokens WHERE user_id=#{user} AND family_key=#{family} AND revoked_at IS NULL AND expires_at>UTC_TIMESTAMP(3) AND absolute_expires_at>UTC_TIMESTAMP(3)")
    int activeFamily(@Param("user")long user,@Param("family")String family);
    @Select("SELECT COUNT(*) FROM sys_role_applications WHERE user_id=#{user} AND role_id=2 AND status='PENDING'") int pending(long user);
    @Insert("INSERT INTO sys_role_applications(user_id,role_id,statement) SELECT #{userId},id,#{statement} FROM sys_roles WHERE code='CONTRIBUTOR'")
    @Options(useGeneratedKeys=true,keyProperty="id") void apply(RoleApplication application);
    @Select("SELECT a.*,u.username FROM sys_role_applications a JOIN sys_users u ON u.id=a.user_id WHERE a.id=#{id}") RoleApplication application(long id);
    @Select("SELECT * FROM sys_role_applications WHERE id=#{id} FOR UPDATE") RoleApplication lockApplication(long id);
    String APPLICATION_WHERE="<where><if test='user != null'>a.user_id=#{user}</if><choose>"
            +"<when test='filter == &quot;PENDING&quot;'> AND a.status='PENDING'</when>"
            +"<when test='filter == &quot;PROCESSED&quot;'> AND a.status IN ('APPROVED','REJECTED','WITHDRAWN')</when>"
            +"</choose></where>";
    @Select("<script>SELECT a.*,u.username FROM sys_role_applications a JOIN sys_users u ON u.id=a.user_id "+APPLICATION_WHERE+" ORDER BY a.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<RoleApplication> applications(@Param("user")Long user,@Param("filter")String filter,@Param("limit")int limit,@Param("offset")int offset);
    @Select("<script>SELECT COUNT(*) FROM sys_role_applications a "+APPLICATION_WHERE+"</script>") long applicationCount(@Param("user")Long user,@Param("filter")String filter);
    @Update("UPDATE sys_role_applications SET status=#{status},reviewer_id=#{reviewerId},review_note=#{reviewNote},reviewed_at=UTC_TIMESTAMP(3) WHERE id=#{id}") void decision(RoleApplication application);
    @Insert("INSERT INTO sys_audit_logs(actor_id,trace_id,action,object_type,object_key) VALUES(#{actor},#{trace},#{action},#{type},#{key})")
    void audit(@Param("actor")long actor,@Param("trace")String trace,@Param("action")String action,@Param("type")String type,@Param("key")String key);
}
