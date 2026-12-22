CREATE TABLE IF NOT EXISTS article (
    article_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_provider VARCHAR(32) NOT NULL,
    source_article_key VARCHAR(2048) NOT NULL CHECK (TRIM(source_article_key) <> ''),
    source_revision VARCHAR(100),
    source_lang VARCHAR(2) NOT NULL,
    title VARCHAR(1024) NOT NULL CHECK (TRIM(title) <> ''),
    body TEXT NOT NULL CHECK (CHAR_LENGTH(TRIM(body)) > 0),
    publisher VARCHAR(255) NOT NULL CHECK (TRIM(publisher) <> ''),
    author VARCHAR(255),
    published_date DATE NOT NULL,
    source_url VARCHAR(2048) NOT NULL CHECK (source_url LIKE 'https://_%'),
    license_code VARCHAR(32) NOT NULL,
    license_url VARCHAR(2048) NOT NULL CHECK (license_url LIKE 'https://_%'),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_article_source UNIQUE (source_provider, source_article_key),
    CONSTRAINT ck_article_source_v2 CHECK (
    (source_provider = 'POLICY_BRIEFING' AND source_lang = 'KO' AND license_code = 'KOGL_1')
    OR (source_provider = 'GLOBAL_VOICES' AND source_lang = 'EN' AND license_code = 'CC_BY'
        AND author IS NOT NULL AND TRIM(author) <> '')
    OR (source_provider = 'BANK_OF_KOREA' AND source_lang = 'KO'
        AND license_code = 'SOURCE_TERMS' AND source_url LIKE 'https://www.bok.or.kr/%')
    OR (source_provider = 'NOAA' AND source_lang = 'EN'
        AND license_code = 'SOURCE_TERMS' AND source_url LIKE 'https://arctic.noaa.gov/%')
    )
);

-- RAG 자료는 기사에 귀속한다. 정정 전 자료는 현재 기사 차수와 일치할 때만 조회한다.
CREATE TABLE IF NOT EXISTS article_document (
    document_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    article_id BIGINT NOT NULL REFERENCES article(article_id),
    source_revision VARCHAR(100),
    document_key VARCHAR(128) NOT NULL CHECK (TRIM(document_key) <> ''),
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('ARTICLE', 'SUPPLEMENT')),
    title VARCHAR(1024) NOT NULL CHECK (TRIM(title) <> ''),
    publisher VARCHAR(255) NOT NULL CHECK (TRIM(publisher) <> ''),
    source_url VARCHAR(2048) NOT NULL CHECK (source_url LIKE 'https://_%'),
    updated_on DATE NOT NULL,
    details_json TEXT NOT NULL CHECK (CHAR_LENGTH(TRIM(details_json)) > 0),
    version BIGINT DEFAULT 1 NOT NULL CHECK (version > 0),
    CONSTRAINT uq_document_key UNIQUE (article_id, document_key),
    CONSTRAINT uq_document_url UNIQUE (article_id, source_url)
);

-- 갱신과 재색인은 해당 문서의 문단만 같은 트랜잭션에서 교체한다.
CREATE TABLE IF NOT EXISTS article_passage (
    document_id BIGINT NOT NULL REFERENCES article_document(document_id) ON DELETE CASCADE,
    document_version BIGINT NOT NULL CHECK (document_version > 0),
    passage_id VARCHAR(128) NOT NULL,
    part_no INTEGER NOT NULL CHECK (part_no > 0),
    locator VARCHAR(1024) NOT NULL,
    passage_text VARCHAR(1024) NOT NULL,
    encoder VARCHAR(64) NOT NULL,
    features TEXT NOT NULL,
    PRIMARY KEY (document_id, passage_id, part_no)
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

-- #60 이전에 만들어진 DB의 생성 경로는 추정하지 않는다.
ALTER TABLE newstoon ADD COLUMN IF NOT EXISTS generation_source VARCHAR(16)
    CHECK (generation_source IN ('PREGENERATED', 'GMS', 'LOCAL'));
ALTER TABLE newstoon ADD COLUMN IF NOT EXISTS storyboard_json TEXT;
ALTER TABLE newstoon ADD COLUMN IF NOT EXISTS batch_execution_id BIGINT;

CREATE TABLE IF NOT EXISTS newstoon_cut (
    cut_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    toon_id BIGINT NOT NULL REFERENCES newstoon(toon_id),
    cut_order SMALLINT NOT NULL CHECK (cut_order BETWEEN 1 AND 4),
    image_url VARCHAR(2048) NOT NULL,
    alt_text VARCHAR(1024) NOT NULL CHECK (TRIM(alt_text) <> ''),
    bubble_type VARCHAR(16) NOT NULL,
    speaker_name VARCHAR(100),
    caption_text VARCHAR(96) NOT NULL,
    note VARCHAR(72),
    CONSTRAINT ck_cut_caption CHECK (char_length(caption_text) BETWEEN 1 AND 48 AND caption_text ~ '[^[:space:]]'),
    CONSTRAINT ck_cut_note CHECK (char_length(note) BETWEEN 1 AND 36 AND note ~ '[^[:space:]]'),
    CONSTRAINT uq_cut_position UNIQUE (toon_id, cut_order),
    CONSTRAINT ck_cut_speaker CHECK (
        (bubble_type = 'NARRATION' AND speaker_name IS NULL)
        OR (bubble_type IN ('SPEECH', 'THOUGHT') AND speaker_name IS NOT NULL AND TRIM(speaker_name) <> '')
    )
);

CREATE TABLE IF NOT EXISTS users (
    user_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email VARCHAR(254) NOT NULL CHECK (TRIM(email) <> ''),
    password_hash VARCHAR(255) NOT NULL CHECK (TRIM(password_hash) <> ''),
    nickname VARCHAR(100) NOT NULL CHECK (TRIM(nickname) <> ''),
    role VARCHAR(16) NOT NULL DEFAULT 'USER' CHECK (role IN ('USER', 'ADMIN')),
    preferred_style_key VARCHAR(100),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_users_email_ci ON users (lower(email));

-- 기존 로컬 DB의 회원도 정상 상태로 시작한다. 정지 해제 후에도 이전 토큰은 다시 사용할 수 없다.
ALTER TABLE users ADD COLUMN IF NOT EXISTS status VARCHAR(16) DEFAULT 'ACTIVE' NOT NULL
    CHECK (status IN ('ACTIVE', 'SUSPENDED'));
ALTER TABLE users ADD COLUMN IF NOT EXISTS auth_version BIGINT DEFAULT 0 NOT NULL CHECK (auth_version >= 0);

ALTER TABLE users ADD COLUMN IF NOT EXISTS reader_name VARCHAR(60) DEFAULT '' NOT NULL;
ALTER TABLE users ADD COLUMN IF NOT EXISTS phone VARCHAR(20) DEFAULT '' NOT NULL;
ALTER TABLE users ADD COLUMN IF NOT EXISTS gender VARCHAR(16) DEFAULT 'UNSPECIFIED' NOT NULL;
ALTER TABLE users ADD COLUMN IF NOT EXISTS bio VARCHAR(160) DEFAULT '' NOT NULL;
ALTER TABLE users ADD COLUMN IF NOT EXISTS preferred_categories VARCHAR(80) DEFAULT '' NOT NULL;
ALTER TABLE users ADD COLUMN IF NOT EXISTS notice_opt_in BOOLEAN DEFAULT TRUE NOT NULL;
ALTER TABLE users ADD COLUMN IF NOT EXISTS email_opt_in BOOLEAN DEFAULT FALSE NOT NULL;

-- 기존 회원과 선택을 해제한 회원은 미응답(NULL)으로 남긴다.
ALTER TABLE users ADD COLUMN IF NOT EXISTS age_group VARCHAR(3)
    CHECK (age_group IN ('10s', '20s', '30s', '40s', '50p'));

-- 기본 newstoon_cut을 교체하지 않는다. 검증된 네 컷과 이미지 묶음을 한 행으로 확정한다.
CREATE TABLE IF NOT EXISTS newstoon_variant (
    generation_id VARCHAR(36) PRIMARY KEY,
    toon_id BIGINT NOT NULL REFERENCES newstoon(toon_id) ON DELETE CASCADE,
    source_revision VARCHAR(100),
    prompt_version VARCHAR(64) NOT NULL,
    style_key VARCHAR(32) NOT NULL,
    cache_key CHAR(64) NOT NULL,
    owner_id BIGINT REFERENCES users(user_id) ON DELETE CASCADE,
    generation_source VARCHAR(16) NOT NULL CHECK (generation_source IN ('PREGENERATED', 'LOCAL')),
    cuts_json TEXT NOT NULL CHECK (CHAR_LENGTH(TRIM(cuts_json)) > 0),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    UNIQUE (toon_id, cache_key),
    CHECK ((style_key = 'CUSTOM' AND owner_id IS NOT NULL AND generation_source = 'LOCAL')
        OR (style_key <> 'CUSTOM' AND owner_id IS NULL))
);

CREATE TABLE IF NOT EXISTS variant_daily (
    user_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    usage_day DATE NOT NULL,
    used_count INTEGER NOT NULL CHECK (used_count BETWEEN 1 AND 3),
    PRIMARY KEY (user_id, usage_day)
);

-- 한 보기 세션은 여러 기사를 공유하지만 로그인 주체는 바뀌지 않는다.
CREATE TABLE IF NOT EXISTS view_session (
    view_session_id VARCHAR(36) PRIMARY KEY,
    user_id BIGINT REFERENCES users(user_id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS view_event (
    view_session_id VARCHAR(36) NOT NULL REFERENCES view_session(view_session_id),
    toon_id BIGINT NOT NULL REFERENCES newstoon(toon_id) ON DELETE CASCADE,
    event_type VARCHAR(6) NOT NULL CHECK (event_type IN ('START', 'FINISH')),
    occurred_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    received_at TIMESTAMP(6) WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    PRIMARY KEY (view_session_id, toon_id, event_type)
);

-- PostgreSQL의 마이크로초 미만 나머지. 자정 경계에서 반올림으로 집계일이 달라지지 않게 한다.
ALTER TABLE view_event ADD COLUMN IF NOT EXISTS sub_micro_nanos SMALLINT DEFAULT 0 NOT NULL
    CHECK (sub_micro_nanos BETWEEN 0 AND 999);
CREATE INDEX IF NOT EXISTS ix_view_event_time ON view_event(event_type, occurred_at, toon_id);

-- 일별 집계에 반영된 START만 기간 내 연령대 분포에 포함한다.
ALTER TABLE view_event ADD COLUMN IF NOT EXISTS aggregated_date DATE;
CREATE INDEX IF NOT EXISTS ix_view_event_aggregated ON view_event(aggregated_date, toon_id);

-- 결과가 0행인 날에도 집계 여부와 마지막 성공 시각을 보존한다.
CREATE TABLE IF NOT EXISTS daily_view_refresh (
    start_date DATE PRIMARY KEY,
    aggregated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

-- KST 시작일별 건수를 저장하고 기간 도달률은 합산한 뒤 계산한다.
CREATE TABLE IF NOT EXISTS daily_view_statistics (
    start_date DATE NOT NULL,
    source_provider VARCHAR(32) NOT NULL,
    category VARCHAR(16) NOT NULL,
    toon_id BIGINT NOT NULL REFERENCES newstoon(toon_id) ON DELETE CASCADE,
    starts BIGINT NOT NULL CHECK (starts > 0),
    finishes BIGINT NOT NULL CHECK (finishes >= 0 AND finishes <= starts),
    PRIMARY KEY (start_date, source_provider, category, toon_id)
);

CREATE TABLE IF NOT EXISTS toon_vote (
    toon_id BIGINT NOT NULL REFERENCES newstoon(toon_id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    choice VARCHAR(1) NOT NULL CHECK (choice IN ('A', 'B')),
    PRIMARY KEY (toon_id, user_id)
);

CREATE TABLE IF NOT EXISTS user_like (
    like_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    toon_id BIGINT NOT NULL REFERENCES newstoon(toon_id) ON DELETE CASCADE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_user_like UNIQUE (user_id, toon_id)
);

CREATE TABLE IF NOT EXISTS user_bookmark (
    bookmark_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    toon_id BIGINT NOT NULL REFERENCES newstoon(toon_id) ON DELETE CASCADE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_user_bookmark UNIQUE (user_id, toon_id)
);

CREATE INDEX IF NOT EXISTS ix_bookmark_recent ON user_bookmark(user_id, bookmark_id DESC);

CREATE TABLE IF NOT EXISTS toon_comment (
    comment_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    toon_id BIGINT NOT NULL REFERENCES newstoon(toon_id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    content VARCHAR(600) NOT NULL CHECK (TRIM(content) <> ''),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS ix_comment_recent ON toon_comment(toon_id, comment_id DESC);

-- 기사 저장이 롤백되어도 외부 호출 기록은 보존한다. 생성 중에는 article_id가 없을 수 있다.
CREATE TABLE IF NOT EXISTS ai_usage (
    attempt_id VARCHAR(36) PRIMARY KEY,
    operation_id VARCHAR(64) NOT NULL,
    generation_request_id VARCHAR(36) NOT NULL,
    batch_execution_id BIGINT,
    source_provider VARCHAR(32) NOT NULL,
    source_article_key VARCHAR(2048) NOT NULL,
    source_revision VARCHAR(100),
    article_id BIGINT,
    purpose VARCHAR(16) NOT NULL CHECK (purpose IN ('STORYBOARD', 'IMAGE', 'CHAT', 'EMBEDDING')),
    cut_no SMALLINT CHECK (cut_no BETWEEN 1 AND 4),
    provider VARCHAR(32) NOT NULL,
    requested_model VARCHAR(128) NOT NULL,
    response_model VARCHAR(128),
    started_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    finished_at TIMESTAMP WITH TIME ZONE,
    outcome VARCHAR(24) NOT NULL CHECK (outcome IN ('PENDING', 'SUCCESS', 'INVALID_RESPONSE', 'REQUEST_FAILED')),
    input_tokens INT CHECK (input_tokens >= 0),
    output_tokens INT CHECK (output_tokens >= 0),
    total_tokens INT CHECK (total_tokens >= 0),
    image_count INT CHECK (image_count >= 0),
    image_size VARCHAR(32),
    image_quality VARCHAR(32),
    price_version VARCHAR(64),
    price_unit VARCHAR(16) CHECK (price_unit IN ('TOKEN', 'IMAGE')),
    currency VARCHAR(16),
    unit_price DECIMAL(24, 12) CHECK (unit_price >= 0),
    output_price DECIMAL(24, 12) CHECK (output_price >= 0),
    estimated_cost DECIMAL(36, 12) CHECK (estimated_cost >= 0),
    cost_status VARCHAR(16) NOT NULL,
    CONSTRAINT ck_ai_usage_cost CHECK (
        (cost_status = 'UNKNOWN' AND estimated_cost IS NULL)
        OR (cost_status = 'ESTIMATED' AND estimated_cost IS NOT NULL AND price_version IS NOT NULL
            AND price_unit IS NOT NULL AND currency IS NOT NULL AND unit_price IS NOT NULL)
    )
);

CREATE INDEX IF NOT EXISTS idx_usage_source ON ai_usage(source_provider, source_article_key, source_revision);
CREATE INDEX IF NOT EXISTS idx_usage_generation ON ai_usage(generation_request_id);
CREATE INDEX IF NOT EXISTS idx_usage_operation ON ai_usage(operation_id);
CREATE INDEX IF NOT EXISTS idx_usage_execution ON ai_usage(batch_execution_id);

-- 로컬 관리자 시연의 한도 검사와 PENDING 기록 사이에 다른 전송이 끼어들지 않도록 한다.
CREATE TABLE IF NOT EXISTS gms_dispatch_lock (
    id SMALLINT PRIMARY KEY CHECK (id = 1)
);
INSERT INTO gms_dispatch_lock (id) VALUES (1) ON CONFLICT (id) DO NOTHING;

-- 실패 시에만 남는 비공개 재개 자료. -1은 기사 지문, 0은 검증된 대본, 1~4는 정규화한 JPEG다.
CREATE TABLE IF NOT EXISTS generation_checkpoint (
    request_id VARCHAR(36) NOT NULL,
    part SMALLINT NOT NULL CHECK (part BETWEEN -1 AND 4),
    payload BYTEA NOT NULL,
    PRIMARY KEY (request_id, part)
);

-- 미수신 확인 후에도 시도 당시의 결과와 비용 기록은 보존한다.
ALTER TABLE ai_usage ADD COLUMN IF NOT EXISTS not_sent_confirmed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE ai_usage ADD COLUMN IF NOT EXISTS not_sent_confirmed_by VARCHAR(255);

CREATE TABLE IF NOT EXISTS reader_notification_read (
    user_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    item_key VARCHAR(64) NOT NULL,
    PRIMARY KEY (user_id, item_key)
);

CREATE TABLE IF NOT EXISTS notice (
    notice_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    category VARCHAR(16) NOT NULL CHECK (category IN ('SERVICE', 'UPDATE', 'MAINTENANCE', 'POLICY')),
    title VARCHAR(400) NOT NULL CHECK (TRIM(title) <> ''),
    content VARCHAR(20000) NOT NULL CHECK (TRIM(content) <> ''),
    author VARCHAR(100) NOT NULL CHECK (TRIM(author) <> ''),
    is_pinned BOOLEAN DEFAULT FALSE NOT NULL,
    status VARCHAR(16) DEFAULT 'DRAFT' NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED')),
    views BIGINT DEFAULT 0 NOT NULL CHECK (views >= 0),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_notice_home ON notice(status, is_pinned DESC, created_at DESC, notice_id DESC);
