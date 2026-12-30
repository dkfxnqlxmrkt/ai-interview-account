-- 계정 서비스의 첫 스키마 (AIS-100). backend의 V1~V11을 모두 적용한 계정 테이블 9개와 같다.
-- AIS-101에서 backend의 행을 그대로 옮기므로 열 순서와 제약 이름까지 맞췄다.

CREATE TABLE users (
    idx          BIGSERIAL PRIMARY KEY,
    name         VARCHAR(100) NOT NULL,
    email        VARCHAR(255) NOT NULL UNIQUE,
    phone_number VARCHAR(20) UNIQUE,
    birth_date   DATE,
    gender       VARCHAR(10),
    role         VARCHAR(20) NOT NULL DEFAULT 'ROLE_USER',
    created_at   TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_users_gender CHECK (gender IN ('M', 'F'))
);

-- 일반 로그인. 연속 실패하면 locked_at을 기록해 잠근다.
CREATE TABLE user_credentials (
    idx                BIGSERIAL PRIMARY KEY,
    user_idx           BIGINT NOT NULL REFERENCES users(idx) ON DELETE CASCADE,
    login_id           VARCHAR(50) NOT NULL UNIQUE,
    password           VARCHAR(255) NOT NULL,
    updated_at         TIMESTAMP NOT NULL DEFAULT NOW(),
    failed_login_count INT NOT NULL DEFAULT 0,
    locked_at          TIMESTAMP
);

CREATE TABLE oauth2_providers (
    idx        SERIAL PRIMARY KEY,
    name       VARCHAR(50) NOT NULL UNIQUE,
    activation BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO oauth2_providers (name, activation) VALUES ('GOOGLE', TRUE);

CREATE TABLE user_oauth_connections (
    idx            BIGSERIAL PRIMARY KEY,
    user_idx       BIGINT NOT NULL REFERENCES users(idx) ON DELETE CASCADE,
    provider_idx   INT NOT NULL REFERENCES oauth2_providers(idx),
    oauth2_user_id VARCHAR(255) NOT NULL,
    created_at     TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_user_provider UNIQUE (user_idx, provider_idx),
    CONSTRAINT uq_provider_oauth2_user UNIQUE (provider_idx, oauth2_user_id)
);

-- 원문 대신 SHA-256 해시를 저장한다. parent_idx는 재발급으로 이 토큰을 만든 직전 토큰이다.
CREATE TABLE refresh_tokens (
    idx            BIGSERIAL PRIMARY KEY,
    user_idx       BIGINT NOT NULL REFERENCES users(idx) ON DELETE CASCADE,
    token_hash     VARCHAR(64) NOT NULL UNIQUE,
    expires_at     TIMESTAMP NOT NULL,
    revoked_at     TIMESTAMP,
    created_at     TIMESTAMP NOT NULL DEFAULT NOW(),
    remember_me    BOOLEAN NOT NULL,
    max_expires_at TIMESTAMP NOT NULL,
    parent_idx     BIGINT REFERENCES refresh_tokens(idx) ON DELETE SET NULL,
    CONSTRAINT chk_refresh_tokens_expiry CHECK (expires_at <= max_expires_at)
);
CREATE INDEX idx_refresh_tokens_user_idx ON refresh_tokens (user_idx);
CREATE INDEX idx_refresh_tokens_expires_at ON refresh_tokens (expires_at);
CREATE INDEX idx_refresh_tokens_parent_idx ON refresh_tokens (parent_idx);

-- Google 로그인 뒤 프론트엔드가 토큰으로 바꾸는 일회용 코드
CREATE TABLE oauth2_authorization_codes (
    idx        BIGSERIAL PRIMARY KEY,
    user_idx   BIGINT NOT NULL REFERENCES users(idx) ON DELETE CASCADE,
    code_hash  VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

-- 이메일 인증 코드 (이메일·용도당 1행)
CREATE TABLE email_verifications (
    idx             BIGSERIAL PRIMARY KEY,
    email           VARCHAR(255) NOT NULL,
    code_hash       VARCHAR(64) NOT NULL,
    expires_at      TIMESTAMP NOT NULL,
    failed_attempts INT NOT NULL DEFAULT 0,
    sent_at         TIMESTAMP NOT NULL,
    verified_at     TIMESTAMP,
    created_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    purpose         VARCHAR(20) NOT NULL,
    CONSTRAINT chk_email_verifications_purpose CHECK (purpose IN ('SIGNUP', 'FIND_LOGIN_ID', 'RESET_PASSWORD')),
    CONSTRAINT uq_email_verifications_email_purpose UNIQUE (email, purpose)
);

-- 기존 계정의 비밀번호 확인을 기다리는 Google 연결 요청
CREATE TABLE oauth2_link_requests (
    idx            BIGSERIAL PRIMARY KEY,
    user_idx       BIGINT NOT NULL REFERENCES users(idx) ON DELETE CASCADE,
    provider_idx   INT NOT NULL REFERENCES oauth2_providers(idx),
    oauth2_user_id VARCHAR(255) NOT NULL,
    token_hash     VARCHAR(64) NOT NULL UNIQUE,
    expires_at     TIMESTAMP NOT NULL,
    created_at     TIMESTAMP NOT NULL DEFAULT NOW()
);

-- 탈퇴 소식. 회원 삭제와 같은 트랜잭션으로 저장하고, 브로커가 받은 것을 확인한 뒤 지운다.
CREATE TABLE user_withdrawn_outbox (
    idx        BIGSERIAL PRIMARY KEY,
    event_id   UUID NOT NULL UNIQUE,
    trace_id   VARCHAR(64) NOT NULL,
    user_idx   BIGINT NOT NULL, -- 메시지 키. 이미 지워진 회원이라 외래 키가 없다
    message    TEXT NOT NULL,   -- 보낼 JSON 본문. 다시 보내도 같은 내용이다
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
