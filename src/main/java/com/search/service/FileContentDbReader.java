package com.search.service;

import com.search.dto.SearchHit;
import com.search.dto.SearchParam;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class FileContentDbReader {
    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    public List<SearchHit> search(SearchParam searchParam) {
        List<String> keywords = normalizeKeywords(searchParam.keywords());
        if (keywords.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("caseSensitive", searchParam.caseSensitive())
                .addValue("exactWord", searchParam.exactWord())
                .addValue("limit", searchParam.size())
                .addValue("offset", searchParam.page() * searchParam.size());

        String arraySql = bindAsPgTextArray(params, keywords, "kw");
        // 1) 필터: FTS(정확단어+대소문 무시) 우선, 그 외는 정규식
        String filterSql = getFilterSql(searchParam, arraySql);

        // 2) match_count: 후보에 대해 정확 카운트
        String countSql = getCountSql(arraySql);

        // 3) order by 설정
        String orderBy = getOrderBy(searchParam);

        String sql = "SELECT f.id, f.name, f.size_bytes, " + countSql + " " +
                "FROM file_content f " +
                "WHERE " + filterSql + " " +
                orderBy + " LIMIT :limit OFFSET :offset";

        return namedParameterJdbcTemplate.query(sql, params, (rs, i) ->
                new SearchHit(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getLong("size_bytes"),
                        rs.getInt("match_count")));
    }

    private String getFilterSql(SearchParam p, String arraySql) {
        if (p.useRegex()) {
            return regexAllAnd(arraySql);
        }

        String tsq = "(SELECT string_agg(plainto_tsquery('simple', kw)::text, ' & ')::tsquery " +
                " FROM unnest(" + arraySql + ") kw)";

        if (p.exactWord() && !p.caseSensitive()) {
            return "tsv @@ " + tsq;
        }
        if (p.exactWord()) {
            return "(tsv @@ " + tsq + ") AND (" + regexAllAnd(arraySql) + ")";
        }
        return regexAllAnd(arraySql);
    }

    // 단어 경계 이스케이프를 E'\\m' / E'\\M'로 정확히 (이전 버전에서 0건 나오는 원인)
    private String regexAllAnd(String arraySql) {
        return "EXISTS (" +
                "  SELECT 1 FROM unnest(" + arraySql + ") kw " +
                "  HAVING bool_and(" +
                "    f.content ~ ( " +
                "      (CASE WHEN :caseSensitive THEN '' ELSE '(?i)' END) || " +
                "      (CASE WHEN :exactWord " +
                "            THEN E'\\\\m' || regexp_replace(kw,'([\\\\W])','\\\\\\\\1','g') || E'\\\\M' " +
                "            ELSE        regexp_replace(kw,'([\\\\W])','\\\\\\\\1','g') " +
                "      END) " +
                "    )" +
                "  )" +
                ")";
    }


    private String getOrderBy(SearchParam searchParam) {
        return switch (searchParam.sortBy()) {
            case SIZE -> "ORDER BY f.size_bytes DESC, f.name ASC";
            case NAME -> "ORDER BY f.name ASC";
            case MATCH_COUNT -> "ORDER BY match_count DESC, f.size_bytes DESC, f.name ASC";
        };
    }

    private String getCountSql(String arraySql) {
        return "(" +
                "  SELECT COALESCE(SUM(m.cnt), 0) " +
                "  FROM unnest(" + arraySql + ") AS k " +
                "  CROSS JOIN LATERAL (" +
                "    SELECT COUNT(*) AS cnt " +
                "    FROM regexp_matches(" +
                "      f.content, " +
                "      (CASE WHEN :caseSensitive THEN '' ELSE '(?i)' END) || " +
                "      (CASE WHEN :exactWord " +
                "            THEN E'\\\\m' || regexp_replace(k, '([\\\\W])', '\\\\\\\\1', 'g') || E'\\\\M' " +
                "            ELSE        regexp_replace(k, '([\\\\W])', '\\\\\\\\1', 'g') " +
                "       END), " +
                "      'g'" +
                "    )" +
                "  ) AS m" +
                ") AS match_count";
    }

    private List<String> normalizeKeywords(List<String> in) {
        if (in == null) {
            return List.of();
        }
        return in.stream()
                .map(s -> s == null ? "" : s.trim())
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    private String bindAsPgTextArray(MapSqlParameterSource params, List<String> kws, String prefix) {
        List<String> names = new java.util.ArrayList<>(kws.size());
        for (int i = 0; i < kws.size(); i++) {
            String p = prefix + i;
            params.addValue(p, kws.get(i));
            names.add(":" + p);
        }
        return "ARRAY[" + String.join(",", names) + "]::text[]";
    }
}
