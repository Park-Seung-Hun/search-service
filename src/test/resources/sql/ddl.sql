-- 안전하게 초기화
DROP TABLE IF EXISTS file_content CASCADE;
DROP SEQUENCE IF EXISTS file_content_sequence;

-- 확장 (권한 필요)
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- JPA @SequenceGenerator 와 일치
CREATE SEQUENCE file_content_sequence START WITH 1 INCREMENT BY 1;

-- 테이블
CREATE TABLE file_content
(
    id         BIGINT PRIMARY KEY DEFAULT nextval('file_content_sequence'),
    name       TEXT NOT NULL,
    content    TEXT NOT NULL,
    size_bytes BIGINT GENERATED ALWAYS AS (octet_length(content)) STORED,
    tsv        tsvector GENERATED ALWAYS AS (to_tsvector('simple', content)) STORED
);

-- 인덱스
CREATE INDEX idx_file_content_name ON file_content (name);
CREATE INDEX idx_file_content_size ON file_content (size_bytes);
CREATE INDEX idx_file_content_tsv ON file_content USING GIN (tsv);
CREATE INDEX idx_file_content_trgm ON file_content USING GIN (content gin_trgm_ops);
