package cn.tcm.platform.content.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.science.infrastructure.ScienceVisibility;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static cn.tcm.platform.content.application.PublishedResourceAccess.*;

@Service
public class SearchService {
    private static final List<String> TYPES = List.of("KNOWLEDGE", "BOOK", "DOCUMENT", "ARTICLE", "POST", "USER");
    private final JdbcTemplate db;

    public SearchService(JdbcTemplate db) { this.db = db; }

    public record Hit(String id, String title, String revisionId, String subtitle) {}
    public record Group(String type, PageResult<Hit> results) {}
    public record Results(long total, List<Group> groups) {}

    @Transactional(readOnly = true)
    public Results search(String q, String type, int page, int pageSize) {
        String term = q.strip();
        if (term.isEmpty() || term.length() > 100) throw ApiException.invalid("请输入 1 到 100 个字符");
        PageResult.offset(page, pageSize);
        boolean all = "ALL".equals(type);
        if (!all && !TYPES.contains(type)) throw ApiException.invalid("搜索类型无效");
        if (all && page != 1) throw ApiException.invalid("请按类型分页查看");
        var groups = (all ? TYPES : List.of(type)).stream()
                .map(t -> new Group(t, find(t, term, page, all ? 3 : pageSize))).toList();
        return new Results(groups.stream().mapToLong(g -> g.results.total()).sum(), groups);
    }

    // Only project public fields. Never load reader bodies, private profiles or record views.
    private PageResult<Hit> find(String type, String term, int page, int size) {
        return switch (type) {
            case "USER" -> query(page, size, "id,nickname,NULL,NULL",
                    " FROM sys_users WHERE status='ACTIVE' AND LOCATE(?,nickname)>0", "id DESC", term);
            case "BOOK", "DOCUMENT" -> query(page, size, "r.id,v.title,v.id,NULL",
                    " FROM science_resources r JOIN science_revisions v ON v.id=r.published_revision_id WHERE "
                    + ScienceVisibility.publicSql("r","v") + " AND r.catalog_kind=? AND LOCATE(?,v.title)>0",
                    "r.featured DESC,r.sort_order DESC,r.id DESC", type, term);
            case "KNOWLEDGE" -> query(page, size, "r.id,p.title,p.id,n.canonical_name",
                    JOINS + " JOIN knowledge_revision_names n ON n.revision_id=p.id WHERE " + AVAILABLE + """
                     AND r.resource_type='KNOWLEDGE' AND (LOCATE(?,p.title)>0 OR LOCATE(?,n.canonical_name)>0
                     OR EXISTS(SELECT 1 FROM knowledge_revision_aliases a WHERE a.revision_id=p.id AND LOCATE(?,a.alias)>0)
                     OR EXISTS(SELECT 1 FROM revision_tags rt JOIN content_tags t ON t.id=rt.tag_id
                               WHERE rt.revision_id=p.id AND t.active=1 AND LOCATE(?,t.name)>0))
                    """, "p.updated_at DESC,p.id DESC", term, term, term, term);
            case "POST", "ARTICLE" -> query(page, size, "r.id,p.title,p.id,o.nickname",
                    JOINS + " WHERE " + AVAILABLE + " AND r.resource_type=? AND (LOCATE(?,p.title)>0 OR LOCATE(?,p.body)>0)",
                    "r.published_at DESC,r.id DESC", type, term, term);
            default -> throw ApiException.invalid("搜索类型无效");
        };
    }

    private PageResult<Hit> query(int page, int size, String columns, String from, String order, Object... params) {
        long total = db.queryForObject("SELECT COUNT(*)" + from, Long.class, params);
        int offset = PageResult.offset(page, size);
        if (offset >= total) return new PageResult<>(page, size, total, List.of());
        var args = java.util.Arrays.copyOf(params, params.length + 2);
        args[params.length] = size;
        args[params.length + 1] = offset;
        var items = db.query("SELECT " + columns + from + " ORDER BY " + order + " LIMIT ? OFFSET ?",
                (rs, i) -> new Hit(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), args);
        return new PageResult<>(page, size, total, items);
    }
}
