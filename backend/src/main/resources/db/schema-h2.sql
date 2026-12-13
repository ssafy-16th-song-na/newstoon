CREATE TABLE IF NOT EXISTS article (
    article_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_provider VARCHAR(32) NOT NULL,
    source_article_key VARCHAR(2048) NOT NULL CHECK (TRIM(source_article_key) <> ''),
    source_revision VARCHAR(100),
    source_lang VARCHAR(2) NOT NULL,
    title VARCHAR(1024) NOT NULL CHECK (TRIM(title) <> ''),
    body CLOB NOT NULL CHECK (CHAR_LENGTH(TRIM(body)) > 0),
    publisher VARCHAR(255) NOT NULL CHECK (TRIM(publisher) <> ''),
    author VARCHAR(255),
    published_date DATE NOT NULL,
    source_url VARCHAR(2048) NOT NULL CHECK (source_url LIKE 'https://_%'),
    license_code VARCHAR(32) NOT NULL,
    license_url VARCHAR(2048) NOT NULL CHECK (license_url LIKE 'https://_%'),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_article_source UNIQUE (source_provider, source_article_key),
    CONSTRAINT ck_article_source CHECK (
        (source_provider = 'POLICY_BRIEFING' AND source_lang = 'KO' AND license_code = 'KOGL_1')
        OR (source_provider = 'GLOBAL_VOICES' AND source_lang = 'EN' AND license_code = 'CC_BY'
            AND author IS NOT NULL AND TRIM(author) <> '')
    )
);

CREATE TABLE IF NOT EXISTS newstoon (
    toon_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    article_id BIGINT NOT NULL UNIQUE REFERENCES article(article_id),
    title VARCHAR(512) NOT NULL CHECK (TRIM(title) <> ''),
    summary VARCHAR(2048) NOT NULL CHECK (TRIM(summary) <> ''),
    category VARCHAR(16) NOT NULL CHECK (category IN ('POLICY', 'ECONOMY', 'IT', 'SOCIETY', 'GLOBAL')),
    adaptation VARCHAR(512) NOT NULL CHECK (TRIM(adaptation) <> ''),
    view_count BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS newstoon_cut (
    cut_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    toon_id BIGINT NOT NULL REFERENCES newstoon(toon_id),
    cut_order SMALLINT NOT NULL CHECK (cut_order BETWEEN 1 AND 4),
    image_url VARCHAR(2048) NOT NULL,
    alt_text VARCHAR(1024) NOT NULL CHECK (TRIM(alt_text) <> ''),
    bubble_type VARCHAR(16) NOT NULL,
    speaker_name VARCHAR(100),
    -- H2의 VARCHAR 길이는 UTF-16 단위다. API의 글자 수 제한은 코드 포인트 기준으로 검사한다.
    caption_text VARCHAR(96) NOT NULL,
    note VARCHAR(72),
    CONSTRAINT ck_cut_caption CHECK (REGEXP_LIKE(caption_text, '(?s)\A.{1,48}\z') AND REGEXP_LIKE(caption_text, '\S')),
    CONSTRAINT ck_cut_note CHECK (REGEXP_LIKE(note, '(?s)\A.{1,36}\z') AND REGEXP_LIKE(note, '\S')),
    CONSTRAINT uq_cut_position UNIQUE (toon_id, cut_order),
    CONSTRAINT ck_cut_speaker CHECK (
        (bubble_type = 'NARRATION' AND speaker_name IS NULL)
        OR (bubble_type IN ('SPEECH', 'THOUGHT') AND speaker_name IS NOT NULL AND TRIM(speaker_name) <> '')
    )
);

CREATE TABLE IF NOT EXISTS users (
    user_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email VARCHAR_IGNORECASE(254) NOT NULL UNIQUE CHECK (TRIM(email) <> ''),
    password_hash VARCHAR(255) NOT NULL CHECK (TRIM(password_hash) <> ''),
    nickname VARCHAR(100) NOT NULL CHECK (TRIM(nickname) <> ''),
    role VARCHAR(16) NOT NULL DEFAULT 'USER' CHECK (role IN ('USER', 'ADMIN')),
    preferred_style_key VARCHAR(100),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
