package cn.tcm.platform.recommendation;

import cn.tcm.platform.common.ApiException;
import java.util.*;
import java.util.function.ToDoubleFunction;

/** Pure ranking over the same public candidate set. No user identity or private text in snapshots. */
final class HomeRanking {
    record Config(double interest, double heat, double recent) {
        void validate() {
            if (interest < 0 || heat < 0 || recent <= 0 || !Double.isFinite(interest + heat + recent))
                throw ApiException.conflict("首页推荐策略不可用");
        }
    }

    record Candidate(long id, long revision, long author, long section, Set<Long> topics,
                     int signal, long heat, long ageDays, boolean seen) {}
    record Ranked(Candidate item, double score, double interest, double heat, double recent,
                  String reason, String text) {}

    static List<Ranked> rank(List<Candidate> pool, Config config) {
        config.validate();
        Map<Long,Double> sections = new HashMap<>(), topics = new HashMap<>();
        for (var row : pool) {
            if (row.signal == 0) continue;
            sections.merge(row.section, (double) row.signal, Double::sum);
            for (long topic : row.topics) topics.merge(topic, (double) row.signal, Double::sum);
        }
        // Exclude the candidate's own interactions from its affinity.
        ToDoubleFunction<Candidate> affinity = row -> {
            double section = sections.getOrDefault(row.section, 0d) - row.signal;
            double topic = row.topics.stream().mapToDouble(t -> topics.getOrDefault(t, 0d) - row.signal).max().orElse(0);
            return section + 2 * topic;
        };
        double maxInterest = pool.stream().mapToDouble(affinity).max().orElse(0);
        double maxHeat = pool.stream().mapToDouble(row -> Math.log1p(row.heat)).max().orElse(0);
        double weights = (maxInterest > 0 ? config.interest : 0)
                + (maxHeat > 0 ? config.heat : 0) + config.recent;
        var results = new ArrayList<Ranked>();
        for (var row : pool) {
            double interest = maxInterest > 0 ? affinity.applyAsDouble(row) / maxInterest : 0;
            double heat = maxHeat > 0 ? Math.log1p(row.heat) / maxHeat : 0;
            double recent = 1d / (1 + Math.max(0, row.ageDays) / 7d);
            double personal = interest * config.interest, popular = heat * config.heat;
            double score = (personal + popular + recent * config.recent) / weights;
            String reason, text;
            if (personal > 0 && personal >= popular) {
                boolean sharedTopic = row.topics.stream().anyMatch(t -> topics.getOrDefault(t, 0d) > row.signal);
                reason = sharedTopic ? "TOPIC" : "SECTION";
                text = sharedTopic ? "与你近期关注的主题相关" : "来自你近期浏览或互动的分区";
            } else if (popular > 0) {
                reason = "POPULAR";
                text = "近期有人阅读或互动";
            } else {
                reason = "NEWEST";
                text = "按发布时间推荐";
            }
            results.add(new Ranked(row, score, interest, heat, recent, reason, text));
        }
        // Stable sort keeps the repository's publication timestamp order for ties.
        results.sort(Comparator.comparing((Ranked r) -> r.item.seen)
                .thenComparing(Comparator.comparingDouble(Ranked::score).reversed()));
        if (results.size() < 2) return results;
        var first = results.get(0);
        var second = results.stream().skip(1)
                .filter(r -> r.item.author != first.item.author && r.item.seen == results.get(1).item.seen)
                .findFirst().orElse(results.get(1));
        return List.of(first, second);
    }
}
