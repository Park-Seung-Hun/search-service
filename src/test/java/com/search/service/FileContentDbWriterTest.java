package com.search.service;

import com.search.SearchTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileContentDbWriterTest extends SearchTestBase {
    @Autowired
    FileContentDbWriter sut;
    @Autowired
    NamedParameterJdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.getJdbcTemplate().update("TRUNCATE file_content RESTART IDENTITY");
    }

    @Nested
    @DisplayName("성공 케이스")
    class Success {

        @Test
        @DisplayName("성공 케이스 : 정상 입력 시 id를 반환하고 레코드가 저장된다")
        void insert_basic() {
            // given
            String name = "greetings.txt";
            String content = "Hello world!\nI'm backend developer.";

            // when
            long id = sut.insert(name, content);

            // then
            assertThat(id).isPositive();

            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT name, content, size_bytes FROM file_content WHERE id = :id",
                    new MapSqlParameterSource("id", id)
            );
            assertThat(row.get("name")).isEqualTo(name);
            assertThat(row.get("content")).isEqualTo(content);

            int expectedBytes = content.getBytes(StandardCharsets.UTF_8).length;
            assertThat(((Number) row.get("size_bytes")).longValue()).isEqualTo(expectedBytes);
        }

        @Test
        @DisplayName("성공 케이스 : 특수문자/멀티라인/따옴표 본문도 안전하게 저장된다")
        void insert_with_special_chars() {
            // given
            String name = "quotes&unicode.txt";
            String content = """
                    Hello "World" — 테스트입니다.
                    줄바꿈\n도 있고, 작은따옴표(')와 큰따옴표(")도 있습니다.
                    이모지도 😀 있어요.
                    """;

            // when
            long id = sut.insert(name, content);

            // then
            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT name, content FROM file_content WHERE id = :id",
                    new MapSqlParameterSource("id", id)
            );
            assertThat(row.get("name")).isEqualTo(name);
            assertThat(row.get("content")).isEqualTo(content);
        }

        @Test
        @DisplayName("성공 케이스 : 큰 본문(여러 만 자)도 TEXT 컬럼에 저장된다")
        void insert_large_content() {
            // given (약 수만 자 규모)
            String name = "large.txt";
            String unit = "0123456789abcdef\n";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 20_000; i++) sb.append(unit);
            String content = sb.toString();

            // when
            long id = sut.insert(name, content);

            // then
            Integer count = jdbc.getJdbcTemplate().queryForObject(
                    "SELECT COUNT(*) FROM file_content WHERE id = " + id, Integer.class);
            assertThat(count).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("실패 케이스")
    class Failure {

        @Test
        @DisplayName("실패 케이스 : name이 null이면 제약 위반 예외가 발생한다")
        void insert_null_name() {
            assertThatThrownBy(() -> sut.insert(null, "content"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            // then: 행이 생성되지 않음
            Integer cnt = jdbc.getJdbcTemplate().queryForObject("SELECT COUNT(*) FROM file_content", Integer.class);
            assertThat(cnt).isEqualTo(0);
        }

        @Test
        @DisplayName("실패 케이스 : content가 null이면 제약 위반 예외가 발생한다")
        void insert_null_content() {
            assertThatThrownBy(() -> sut.insert("name.txt", null))
                    .isInstanceOf(DataIntegrityViolationException.class);
            Integer cnt = jdbc.getJdbcTemplate().queryForObject("SELECT COUNT(*) FROM file_content", Integer.class);
            assertThat(cnt).isEqualTo(0);
        }
    }
}
