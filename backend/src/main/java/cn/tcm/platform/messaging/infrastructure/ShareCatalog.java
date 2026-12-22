package cn.tcm.platform.messaging.infrastructure;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.content.application.PublishedResourceAccess;
import cn.tcm.platform.science.infrastructure.ScienceVisibility;
import cn.tcm.platform.source.infrastructure.ReadingProductAccess;
import org.springframework.stereotype.Repository;

import java.util.*;

import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.application.DirectMessageTypes.*;

/** Only public projections. Never use an owner's draft or reviewer access for a card. */
@Repository
public class ShareCatalog {
    private final ContentSupport sql;
    public ShareCatalog(ContentSupport sql) { this.sql=sql; }

    public static final Set<String> TYPES=Set.of("HERB","FORMULA","CONCEPT","POST","SCIENCE","CIRCLE","USER");
    private static final String CONTENT="""
        SELECT IF(r.resource_type='POST','POST',n.knowledge_type) kind,r.id,p.id ver,
          COALESCE(n.canonical_name,p.title) title,
          CASE WHEN r.resource_type='POST' THEN CONCAT(o.nickname,' · ',LEFT(p.body,100))
          WHEN n.knowledge_type='FORMULA' THEN COALESCE((
            SELECT GROUP_CONCAT(h.canonical_name ORDER BY i.id SEPARATOR '、')
            FROM formula_ingredients i JOIN knowledge_revision_names h ON h.revision_id=i.herb_revision_id
            JOIN content_resources hr ON hr.id=i.herb_resource_id AND hr.published_revision_id=h.revision_id
            JOIN content_revisions hv ON hv.id=h.revision_id AND hv.revision_state='APPROVED'
            JOIN sys_users hu ON hu.id=hr.owner_id AND hu.status='ACTIVE'
            WHERE i.formula_revision_id=p.id AND hr.visibility_status='PUBLISHED' AND
        """ + cn.tcm.platform.common.PublishedKnowledge.evidenceIsActive("hv") + """
            ),LEFT(p.body,100)) ELSE LEFT(p.body,100) END summary,NULL cover,r.owner_id owner
        """ + PublishedResourceAccess.JOINS + """
        LEFT JOIN knowledge_revision_names n ON n.revision_id=p.id
        WHERE ((r.resource_type='POST' AND EXISTS(SELECT 1 FROM community_post_profiles cp WHERE cp.resource_id=r.id)) OR (r.resource_type='KNOWLEDGE' AND n.knowledge_type IN ('HERB','FORMULA','CONCEPT'))) AND
        """ + PublishedResourceAccess.AVAILABLE;
    private static final String SCIENCE="""
        SELECT 'SCIENCE' kind,r.id,v.id ver,v.title,
          JSON_UNQUOTE(JSON_EXTRACT(v.metadata,'$.author')) summary,
          COALESCE(NULLIF(JSON_UNQUOTE(JSON_EXTRACT(r.catalog_config,'$.decorativeCoverUrl')),''),
            JSON_UNQUOTE(JSON_EXTRACT(v.metadata,'$.coverUrl'))) cover,r.submitted_by owner
        FROM science_resources r JOIN science_revisions v ON v.resource_id=r.id AND v.id=r.published_revision_id
        JOIN science_revision_processing b ON b.revision_id=v.id AND b.file_id=v.file_id
        JOIN file_processing_products fp ON fp.id=b.product_id AND fp.file_id=b.file_id
        JOIN file_objects f ON f.id=fp.file_id AND f.sha256=fp.file_sha256
        JOIN source_reading_editions e ON e.id=fp.reading_edition_id AND e.file_sha256=f.sha256
        WHERE fp.status='SUCCEEDED' AND e.status='READY' AND fp.processor_version='%s'
          AND JSON_EXTRACT(v.rights,'$.publicReadingAllowed')=CAST('true' AS JSON) AND
        """.formatted(ReadingProductAccess.VERSION)+ScienceVisibility.publicSql("r","v");
    private static final String CIRCLE="""
        SELECT 'CIRCLE' kind,c.id,NULL ver,c.name title,CONCAT(
          (SELECT COUNT(*) FROM community_circle_members m JOIN sys_users u ON u.id=m.user_id
           WHERE m.circle_id=c.id AND m.state='JOINED' AND u.status='ACTIVE'),' 人 · ',LEFT(COALESCE(c.description,''),100)
        ) summary,NULL cover,c.creator_id owner FROM community_circles c
        WHERE c.lifecycle IN ('OBSERVING','FORMAL','ARCHIVED')
        """;
    private static final String USER="""
        SELECT 'USER' kind,u.id,NULL ver,u.nickname title,
          (SELECT GROUP_CONCAT(IF(r.code='LEARNER','学习者','贡献者') ORDER BY r.id SEPARATOR ' · ')
           FROM sys_roles r JOIN sys_user_roles ur ON ur.role_id=r.id
           WHERE ur.user_id=u.id AND r.code IN ('LEARNER','CONTRIBUTOR')) summary,
          IF(u.avatar_path IS NULL,NULL,CONCAT('/api/v1/users/',u.id,'/avatar')) cover,NULL owner
        FROM sys_users u WHERE u.status='ACTIVE'
        """;

    private static String projection(String type) {
        return switch(type) {
            case "SCIENCE" -> SCIENCE;
            case "CIRCLE" -> CIRCLE;
            case "USER" -> USER;
            default -> CONTENT;
        };
    }

    private Card card(Map<String,Object> row,String version,String note) {
        String current=sid(row.get("ver"));
        return new Card(sid(row.get("kind")),sid(row.get("id")),current,sid(row.get("title")),
                PublishedResourceAccess.excerpt(sid(row.get("summary"))),sid(row.get("cover")),
                version!=null && !version.equals(current),note);
    }

    public String matchesTitle(List<Object> args,String q) {
        var clauses=new ArrayList<String>();
        for (String base:List.of(CONTENT,SCIENCE,CIRCLE,USER)) {
            clauses.add("EXISTS(SELECT 1 FROM ("+base+") t WHERE t.kind=s.target_type AND t.id=s.target_id AND LOCATE(?,t.title)>0)");
            args.add(q);
        }
        return String.join(" OR ",clauses);
    }

    public Card resolve(String type,long target,String version,String note) {
        if (type==null || !TYPES.contains(type)) throw ApiException.invalid("分享类型无效");
        var rows=sql.db.queryForList("SELECT * FROM ("+projection(type)+") t WHERE kind=? AND id=?",type,target);
        return rows.isEmpty() ? new Card(null,null,null,null,null,null,false,note) : card(rows.get(0),version,note);
    }

    public List<Card> list(long actor,String source,String type,String q,int page) {
        if (!Set.of("ALL","BOOKMARK","HISTORY","MINE").contains(source) || q.length()>100
                || !type.isEmpty() && !TYPES.contains(type) || page<1 || page>10000)
            throw ApiException.invalid("分享筛选条件无效");
        var parts=new ArrayList<String>();
        var params=new ArrayList<Object>();
        for (String base:List.of(CONTENT,SCIENCE,CIRCLE,USER)) {
            if (!type.isEmpty() && !projection(type).equals(base)) continue;
            String join="",order="NULL";
            if ("BOOKMARK".equals(source)) {
                if (!base.equals(CONTENT)) continue;
                join=" JOIN resource_bookmarks a ON a.resource_id=t.id AND a.user_id=?";
                order="a.created_at";
                params.add(actor);
            } else if ("HISTORY".equals(source)) {
                if (base.equals(CONTENT)) {
                    join=" JOIN user_resource_history a ON a.resource_id=t.id AND a.user_id=?";
                    order="a.last_viewed_at";
                } else if (base.equals(SCIENCE)) {
                    join=" JOIN science_reading_progress a ON a.revision_id=t.ver AND a.user_id=?";
                    order="a.updated_at";
                } else continue;
                params.add(actor);
            }
            String query="SELECT t.kind,t.id,t.ver,t.title COLLATE utf8mb4_0900_ai_ci title,"
                    +"t.summary COLLATE utf8mb4_0900_ai_ci summary,t.cover,"+order+" occurred FROM ("+base+") t"+join
                    +" WHERE LOCATE(?,t.title)>0";
            params.add(q.strip());
            if ("MINE".equals(source)) {query+=" AND t.owner=?";params.add(actor);}
            if (!type.isEmpty()) {query+=" AND t.kind=?";params.add(type);}
            parts.add(query);
        }
        if (parts.isEmpty()) return List.of();
        params.add((page-1)*20);
        return sql.db.queryForList(String.join(" UNION ALL ",parts)+" ORDER BY occurred DESC,id DESC,kind LIMIT 20 OFFSET ?",params.toArray())
                .stream().map(r->card(r,null,null)).toList();
    }
}
