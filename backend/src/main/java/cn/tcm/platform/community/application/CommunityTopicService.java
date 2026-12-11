package cn.tcm.platform.community.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.text.Normalizer;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import cn.tcm.platform.community.api.CommunityTopicController.TopicInput;

@Service
public class CommunityTopicService {
 public static final String MANAGE="community:topic:manage";
 private final ContentSupport sql;
 public CommunityTopicService(ContentSupport sql){this.sql=sql;}
 public List<Map<String,Object>> purposes(){return sql.db.queryForList("SELECT id,code,name,description,active,sort_order FROM community_sections WHERE section_kind='PURPOSE' ORDER BY sort_order,id").stream().map(r->map("id",sid(r.get("id")),"code",r.get("code"),"name",r.get("name"),"description",r.get("description"),"active",number(r.get("active"))==1,"sortOrder",r.get("sort_order"))).toList();}
 private static String normalized(String value){return Normalizer.normalize(value,Normalizer.Form.NFKC).replaceAll("[\\p{Z}\\s]+"," ").strip();}
 private static void kind(String kind){if(!Set.of("SUBJECT","OBJECT").contains(kind))throw ApiException.invalid("请选择知识主题或具体知识对象");}
 public PageResult<Map<String,Object>> list(long actor,boolean admin,int page,int size,String query,String type){
  if(admin)sql.require(actor,MANAGE);int offset=PageResult.offset(page,size);
  var args=new ArrayList<Object>();StringBuilder where=new StringBuilder(admin?" WHERE 1=1":" WHERE active=1");
  if(type!=null&&!type.isBlank()){kind(type);where.append(" AND kind=?");args.add(type);}
  if(query!=null&&!query.isBlank()){String q=normalized(query);if(q.length()>100)throw ApiException.invalid("搜索词最多100字符");where.append(" AND normalized_name LIKE ? ESCAPE '!'");args.add("%"+q.toLowerCase(Locale.ROOT).replace("!","!!").replace("%","!%").replace("_","!_")+"%");}
  long total=sql.count("SELECT COUNT(*) FROM community_topics"+where,args.toArray());args.add(size);args.add(offset);
  var items=sql.db.queryForList("SELECT * FROM community_topics"+where+" ORDER BY sort_order,name,id LIMIT ? OFFSET ?",args.toArray()).stream().map(this::view).toList();return new PageResult<>(page,size,total,items);
 }
 public Map<String,Object> detail(long id){return view(sql.row("SELECT * FROM community_topics WHERE id=?",id));}
 @Transactional(readOnly=true)
 public Map<String,Object> summary(long id){
  detail(id);
  String joined=cn.tcm.platform.content.application.PublishedResourceAccess.JOINS
    + " JOIN community_post_profiles cp ON cp.resource_id=r.id JOIN community_revision_topics rt ON rt.revision_id=p.id";
  String visible=" WHERE "+cn.tcm.platform.content.application.PublishedResourceAccess.AVAILABLE
    + " AND r.resource_type IN ('POST','ARTICLE') AND rt.topic_id=?";
  long count=sql.count("SELECT COUNT(*)"+joined+visible,id);
  String commenters=" JOIN community_comments c ON c.resource_id=r.id AND c.status='VISIBLE'"
    + " JOIN sys_users cu ON cu.id=c.user_id AND cu.status='ACTIVE'"
    + " JOIN community_comment_revisions cv ON cv.comment_id=c.id AND cv.id=c.published_revision_id AND cv.revision_state='APPROVED' AND " + cn.tcm.platform.community.infrastructure.CommunityVisibility.commentAllowed("c","cv");
  long participants=sql.count("SELECT COUNT(*) FROM (SELECT r.owner_id user_id"+joined+visible
    + " UNION SELECT c.user_id"+joined+commenters+visible+") participants",id,id);
  return map("postCount",count,"participantCount",participants);
 }
 private Map<String,Object> view(Map<String,Object> r){return map("id",sid(r.get("id")),"name",r.get("name"),"kind",r.get("kind"),"description",r.get("description"),"active",number(r.get("active"))==1,"sortOrder",r.get("sort_order"),"lockVersion",r.get("lock_version"),"createdAt",utc(r.get("created_at")),"updatedAt",utc(r.get("updated_at")));}
 private static String name(TopicInput input){kind(input.kind());String name=normalized(input.name());String key=name.toLowerCase(Locale.ROOT);if(name.isEmpty()||name.codePointCount(0,name.length())>64||key.codePointCount(0,key.length())>64||name.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT))throw ApiException.invalid("话题名称及规范化名称须为1至64个有效字符");return name;}
 @Transactional public Map<String,Object> create(long actor,TopicInput input){
  sql.require(actor,MANAGE);String name=name(input);try{long id=sql.insert("INSERT INTO community_topics(name,normalized_name,kind,description,active,sort_order,created_by,updated_by) VALUES(?,?,?,?,?,?,?,?)",name,name.toLowerCase(Locale.ROOT),input.kind(),Objects.requireNonNullElse(input.description(),"").strip(),input.active(),input.sortOrder(),actor,actor);sql.audit(actor,"COMMUNITY_TOPIC_CREATE","COMMUNITY_TOPIC",id);return detail(id);}catch(DuplicateKeyException e){throw new ApiException(409,"TOPIC_NAME_CONFLICT","已有同名话题，请选择或编辑现有话题");}
 }
 @Transactional public Map<String,Object> update(long actor,long id,TopicInput input){
  sql.require(actor,MANAGE);var old=sql.row("SELECT * FROM community_topics WHERE id=? FOR UPDATE",id);if(input.lockVersion()==null||number(old.get("lock_version"))!=input.lockVersion())throw new ApiException(409,"TOPIC_VERSION_CONFLICT","话题已被修改，请保留输入并刷新后核对");String name=name(input);
  try{sql.db.update("UPDATE community_topics SET name=?,normalized_name=?,kind=?,description=?,active=?,sort_order=?,updated_by=?,lock_version=lock_version+1 WHERE id=?",name,name.toLowerCase(Locale.ROOT),input.kind(),Objects.requireNonNullElse(input.description(),"").strip(),input.active(),input.sortOrder(),actor,id);sql.audit(actor,"COMMUNITY_TOPIC_UPDATE","COMMUNITY_TOPIC",id);return detail(id);}catch(DuplicateKeyException e){throw new ApiException(409,"TOPIC_NAME_CONFLICT","已有同名话题，请核对名称");}
 }
}
