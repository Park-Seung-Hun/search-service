package com.search.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class FileContentDbWriter {
    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    public long insert(String name, String content) {
        MapSqlParameterSource parameterSource = getMapSqlParameterSource(name, content);
        String sql = "INSERT INTO file_content(name, content) VALUES(:name, :content) RETURNING id";
        Long result = namedParameterJdbcTemplate.queryForObject(
                sql,
                parameterSource, Long.class
        );

        return result == null ? 0L : result;
    }

    private MapSqlParameterSource getMapSqlParameterSource(String name, String content) {
        return new MapSqlParameterSource()
                .addValue("name", name)
                .addValue("content", content);
    }
}
