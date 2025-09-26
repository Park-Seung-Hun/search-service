package com.search.service;

import com.search.SearchTestBase;
import com.search.dto.SearchHit;
import com.search.dto.SearchParam;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.util.List;

import static com.search.dto.SearchParam.SortBy.*;
import static org.assertj.core.api.Assertions.assertThat;

class FileContentDbReaderTest extends SearchTestBase {
    @Autowired
    FileContentDbReader reader;
    @Autowired
    FileContentDbWriter writer;
    @Autowired
    NamedParameterJdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.getJdbcTemplate().update("TRUNCATE file_content RESTART IDENTITY");

        // 1) greetings.txt  (기존)
        writer.insert("greetings.txt", """
                Hello world!
                My Name is Park.
                I'm backend developer.
                Glad to meet you
                Happy Birth Day TO you~
                """);

        // 2) test1.txt  (기존)
        writer.insert("test1.txt", """
                Hello world!
                hello world!
                hell world!
                HELL world!
                """);

        // 3) test2.txt  (기존)
        writer.insert("test2.txt", """
                H world!
                Hello WOrld!
                WORLD HELLOP!
                """);

        // 4) logs.txt  (부분일치/대소문자 테스트, 'to' 다량 + 'TO' 1회, world 없음)
        writer.insert("logs.txt", """
                2025-01-01 10:00:00 INFO starting to load modules...
                2025-01-01 10:00:01 INFO connected to service
                2025-01-01 10:00:02 WARN retry to connect
                2025-01-01 10:00:03 INFO done, go to next step
                2025-01-01 10:00:04 ERROR Fail TO proceed
                """);

        // 5) poem.txt  (hello 다량; match_count 정렬에 유리, world 포함)
        StringBuilder poem = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            poem.append("hello hello hello world\n");
        }
        writer.insert("poem.txt", poem.toString());
    }

    @Nested
    class SingleKeywordTest {

        @Test
        @DisplayName("[exact=false, case=false, regex=false] keyword=to")
        void s1_partial_ci() {
            var p = new SearchParam(List.of("To"), false, false, false, NAME, 0, 50);
            var hits = reader.search(p);
            assertThat(hits).extracting(SearchHit::name)
                    .contains("greetings.txt", "logs.txt");
        }

        @Test
        @DisplayName("[exact=false, case=true, regex=false] keyword=TO")
        void s2_partial_cs() {
            var p = new SearchParam(List.of("TO"), true, false, false, NAME, 0, 50);
            var hits = reader.search(p);
            assertThat(hits).extracting(SearchHit::name)
                    .contains("greetings.txt", "logs.txt")
                    .doesNotContain("test1.txt", "test2.txt", "poem.txt");
        }

        @Test
        @DisplayName("[exact=false, case=false, regex=true] keyword=hello")
        void s3_regex_ci_literal() {
            var p = new SearchParam(List.of("hello"), false, false, true, NAME, 0, 50);
            var hits = reader.search(p);
            assertThat(hits).extracting(SearchHit::name)
                    .contains("poem.txt", "test1.txt", "test2.txt", "greetings.txt");
        }

        @Test
        @DisplayName("[exact=true, case=false, regex=false] keyword=hello (FTS)")
        void s4_exact_ci_fts() {
            var p = new SearchParam(List.of("hello"), false, true, false, NAME, 0, 50);
            var hits = reader.search(p);
            assertThat(hits).extracting(SearchHit::name)
                    .contains("poem.txt", "test1.txt", "test2.txt");
        }

        @Test
        @DisplayName("[exact=true, case=true, regex=false] keyword=Hello (FTS+regex)")
        void s5_exact_cs_fts_plus_regex() {
            var p = new SearchParam(List.of("Hello"), true, true, false, NAME, 0, 50);
            var hits = reader.search(p);
            assertThat(hits).extracting(SearchHit::name)
                    .contains("greetings.txt", "test1.txt", "test2.txt")
                    .doesNotContain("poem.txt");
        }

        @Test
        @DisplayName("[exact=true, case=false, regex=false | sort=MATCH_COUNT] keyword=hello")
        void s6_sort_by_match_count() {
            var p = new SearchParam(List.of("hello"), false, true, false, MATCH_COUNT, 0, 50);
            var hits = reader.search(p);
            assertThat(hits.get(0).name()).isEqualTo("poem.txt");
            var test1 = hits.stream().filter(h -> h.name().equals("test1.txt")).findFirst().orElseThrow();
            var test2 = hits.stream().filter(h -> h.name().equals("test2.txt")).findFirst().orElseThrow();
            assertThat(test1.matchCount()).isGreaterThan(test2.matchCount());
        }

        // 7. name 정렬
        @Test
        @DisplayName("[exact=true, case=false, regex=false | sort=NAME] keyword=hello")
        void s7_sort_by_name() {
            var p = new SearchParam(List.of("hello"), false, true, false, NAME, 0, 50);
            var hits = reader.search(p);
            assertThat(hits).isNotEmpty();
            assertThat(hits.get(0).name()).isEqualTo("greetings.txt");
            assertThat(hits).extracting(SearchHit::name)
                    .contains("poem.txt", "test1.txt", "test2.txt");
        }

        // 8. BYTE_SIZE(SIZE) 정렬
        @Test
        @DisplayName("[exact=true, case=false, regex=false | sort=SIZE] keyword=hello")
        void s8_sort_by_size() {
            var p = new SearchParam(List.of("hello"), false, true, false, SIZE, 0, 50);
            var hits = reader.search(p);
            assertThat(hits).isNotEmpty();
            assertThat(hits.get(0).name()).isEqualTo("poem.txt");
        }
    }

    @Nested
    class MultiKeywordTest {
        // 1) 정확 단어 false, 대소문자 구분 false, 정규표현식 false
        @Test
        @DisplayName("[exact=false, case=false, regex=false] keywords=[to,you]")
        void exactFalse_caseFalse_regexFalse() {
            var p = new SearchParam(List.of("to", "you"), false, false, false, NAME, 0, 50);
            var hits = reader.search(p);
            // 둘 다 포함하는 것은 greetings.txt 뿐
            assertThat(hits).extracting(SearchHit::name)
                    .containsExactly("greetings.txt");
        }

        // 2) 정확 단어 false, 대소문자 구분 true, 정규표현식 false
        @Test
        @DisplayName("[exact=false, case=true, regex=false] keywords=[TO,you]")
        void exactFalse_caseTrue_regexFalse() {
            var p = new SearchParam(List.of("TO", "you"), true, false, false, NAME, 0, 50);
            var hits = reader.search(p);
            // 'TO'(대문자)와 'you' 둘 다 포함하는 것은 greetings.txt 뿐 (logs는 you 없음)
            assertThat(hits).extracting(SearchHit::name)
                    .containsExactly("greetings.txt");
        }

        // 3) 정확 단어 false, 대소문자 구분 false, 정규표현식 true
        @Test
        @DisplayName("[exact=false, case=false, regex=true] keywords=[hello,world]")
        void exactFalse_caseFalse_regexTrue() {
            var p = new SearchParam(List.of("hello", "world"), false, false, true, NAME, 0, 50);
            var hits = reader.search(p);
            // 리터럴 정규식 CI로 부분일치: greetings/test1/test2/poem 모두 포함, logs 제외
            assertThat(hits).extracting(SearchHit::name)
                    .contains("greetings.txt", "test1.txt", "test2.txt", "poem.txt")
                    .doesNotContain("logs.txt");
        }

        // 4) 정확 단어 true, 대소문자 구분 false, 정규표현식 false (FTS+regex)
        @Test
        @DisplayName("[exact=true, case=false, regex=false] keywords=[hello, world!]")
        void exactTrue_caseFalse_regexFalse_fts() {
            var p = new SearchParam(List.of("hello", "world!"), false, true, false, NAME, 0, 50);
            var hits = reader.search(p);
            assertThat(hits).extracting(SearchHit::name)
                    .contains("greetings.txt", "test1.txt", "test2.txt", "poem.txt")
                    .doesNotContain("logs.txt");
        }

        // 5) 정확 단어 true, 대소문자 구분 true, 정규표현식 false (FTS + 케이스 검증)
        @Test
        @Disabled
        @DisplayName("[exact=true, case=true, regex=false] keywords=[Hello, world!]")
        void exactTrue_caseTrue_regexFalse_ftsPlusRegex() {
            var p = new SearchParam(List.of("Hello", "world!"), true, true, false, NAME, 0, 50);
            var hits = reader.search(p);
            assertThat(hits).extracting(SearchHit::name)
                    .contains("greetings.txt", "test1.txt")
                    .doesNotContain("test2.txt", "poem.txt", "logs.txt");
        }

        // 6) MATCH_COUNT 정렬 (멀티 키워드)
        @Test
        @DisplayName("[exact=true, case=false, regex=false | sort=MATCH_COUNT] keywords=[hello,world]")
        void sortByMatchCount_multi() {
            var p = new SearchParam(List.of("hello", "world"), false, true, false, MATCH_COUNT, 0, 50);
            var hits = reader.search(p);
            // poem이 가장 많은 매칭(여러 줄에 다수 hello + world) → 1위
            assertThat(hits).isNotEmpty();
            assertThat(hits.get(0).name()).isEqualTo("poem.txt");
            // test1은 test2/greetings보다 match_count가 커야 함
            var test1 = hits.stream().filter(h -> h.name().equals("test1.txt")).findFirst().orElseThrow();
            var test2 = hits.stream().filter(h -> h.name().equals("test2.txt")).findFirst().orElseThrow();
            var greets = hits.stream().filter(h -> h.name().equals("greetings.txt")).findFirst().orElseThrow();
            assertThat(test1.matchCount()).isGreaterThan(test2.matchCount());
            assertThat(test1.matchCount()).isGreaterThan(greets.matchCount());
        }

        // 7) NAME 정렬 (멀티 키워드)
        @Test
        @DisplayName("[exact=true, case=false, regex=false | sort=NAME] keywords=[hello,world]")
        void sortByName_multi() {
            var p = new SearchParam(List.of("hello", "world"), false, true, false, NAME, 0, 50);
            var hits = reader.search(p);
            // 알파벳 오름차순: greetings → poem → test1 → test2 ...
            assertThat(hits).isNotEmpty();
            assertThat(hits.get(0).name()).isEqualTo("greetings.txt");
            assertThat(hits).extracting(SearchHit::name)
                    .contains("poem.txt", "test1.txt", "test2.txt");
        }

        // 8) SIZE(바이트) 정렬 (멀티 키워드)
        @Test
        @DisplayName("[exact=true, case=false, regex=false | sort=SIZE] keywords=[hello,world]")
        void sortBySize_multi() {
            var p = new SearchParam(List.of("hello", "world"), false, true, false, SIZE, 0, 50);
            var hits = reader.search(p);
            // 본문이 가장 큰 poem.txt가 먼저
            assertThat(hits).isNotEmpty();
            assertThat(hits.get(0).name()).isEqualTo("poem.txt");
        }
    }
}