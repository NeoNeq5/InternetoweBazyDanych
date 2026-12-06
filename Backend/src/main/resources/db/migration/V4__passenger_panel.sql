-- ==========================================
-- SESJE UZYTKOWNIKOW (HTTP-ONLY COOKIE)
-- ==========================================

CREATE TABLE user_sessions (
    token_hash TEXT PRIMARY KEY,
    user_id    BIGINT NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_user_sessions_user_id ON user_sessions (user_id);
CREATE INDEX idx_user_sessions_expires_at ON user_sessions (expires_at);

-- ==========================================
-- DOMYSLNA TARYFA BILETOW CZASOWYCH
-- ==========================================

INSERT INTO ticket_types (name, price, validity_minutes, is_active)
SELECT v.name, v.price, v.validity_minutes, true
FROM (
    VALUES
        ('15 minut',   4.40::NUMERIC(10, 2),   15),
        ('30 minut',   5.60::NUMERIC(10, 2),   30),
        ('60 minut',   6.80::NUMERIC(10, 2),   60),
        ('90 minut',   8.40::NUMERIC(10, 2),   90),
        ('24 godziny', 16.00::NUMERIC(10, 2), 1440)
) AS v(name, price, validity_minutes)
WHERE NOT EXISTS (SELECT 1 FROM ticket_types);
