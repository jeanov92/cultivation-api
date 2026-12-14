-- H2 commits DDL separately. Leave the original cultivation_session untouched.
CREATE TABLE IF NOT EXISTS domain_migration (
    revision INTEGER PRIMARY KEY,
    applied_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    session_count BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS record_identity (
    public_id UUID PRIMARY KEY,
    record_kind VARCHAR(32) NOT NULL,
    retired BOOLEAN DEFAULT FALSE NOT NULL
);

CREATE TABLE IF NOT EXISTS cultivation_calendar (
    singleton INTEGER PRIMARY KEY CHECK (singleton = 1),
    time_zone VARCHAR(255) NOT NULL,
    catalog_known_from DATE
);

CREATE TABLE IF NOT EXISTS cultivation (
    id UUID PRIMARY KEY REFERENCES record_identity(public_id),
    version BIGINT NOT NULL,
    name VARCHAR(255) NOT NULL,
    description CLOB,
    purpose CLOB,
    created_on DATE,
    goals JSON,
    preferences JSON,
    commitments JSON,
    notes CLOB,
    meta JSON NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_cultivation_name ON cultivation(name);

CREATE TABLE IF NOT EXISTS active_period (
    cultivation_id UUID NOT NULL REFERENCES cultivation(id),
    position_index INTEGER NOT NULL,
    active_from DATE NOT NULL,
    active_until DATE,
    PRIMARY KEY (cultivation_id, position_index),
    UNIQUE (cultivation_id, active_from),
    CHECK (active_until IS NULL OR active_until > active_from)
);

CREATE TABLE IF NOT EXISTS practice_day (
    id UUID PRIMARY KEY REFERENCES record_identity(public_id),
    version BIGINT NOT NULL,
    cultivation_id UUID NOT NULL REFERENCES cultivation(id),
    day_number INTEGER CHECK (day_number > 0),
    practice_date DATE,
    journal JSON,
    notes CLOB,
    meta JSON NOT NULL,
    UNIQUE (id, cultivation_id)
);

CREATE SEQUENCE IF NOT EXISTS session_local_id START WITH 1;
CREATE TABLE IF NOT EXISTS practice_session (
    id BIGINT PRIMARY KEY,
    public_id UUID NOT NULL UNIQUE REFERENCES record_identity(public_id),
    version BIGINT NOT NULL,
    cultivation_id UUID NOT NULL REFERENCES cultivation(id),
    day_id UUID,
    session_date DATE,
    status VARCHAR(16) CHECK (status IN ('planned', 'completed')),
    started_at VARCHAR(40),
    ended_at VARCHAR(40),
    time_zone VARCHAR(255),
    total_minutes INTEGER CHECK (total_minutes > 0),
    break_minutes INTEGER CHECK (break_minutes >= 0),
    effective_minutes INTEGER CHECK (effective_minutes >= 0),
    minute_sources JSON,
    journal JSON,
    notes CLOB,
    meta JSON NOT NULL,
    legacy_notes CLOB,
    legacy_minutes INTEGER,
    FOREIGN KEY (day_id, cultivation_id) REFERENCES practice_day(id, cultivation_id),
    CHECK (break_minutes <= total_minutes AND effective_minutes <= total_minutes),
    CHECK (total_minutes - break_minutes = effective_minutes)
);
CREATE INDEX IF NOT EXISTS ix_session_cultivation_date ON practice_session(cultivation_id, session_date);

CREATE TABLE IF NOT EXISTS session_activity (
    session_id BIGINT NOT NULL REFERENCES practice_session(id) ON DELETE CASCADE,
    position_index INTEGER NOT NULL,
    name VARCHAR(255) NOT NULL,
    activity_type CLOB,
    effective_minutes INTEGER CHECK (effective_minutes >= 0),
    exercise CLOB,
    language CLOB,
    difficulty CLOB,
    help_level INTEGER CHECK (help_level BETWEEN 0 AND 4),
    resolution_status CLOB,
    concepts JSON,
    training_type CLOB,
    dance_style CLOB,
    tools JSON,
    attributes JSON,
    notes CLOB,
    PRIMARY KEY (session_id, position_index)
);

CREATE TABLE IF NOT EXISTS planned_rest (
    id UUID PRIMARY KEY REFERENCES record_identity(public_id),
    version BIGINT NOT NULL,
    target_date DATE NOT NULL,
    planned_at TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    cancelled_at TIMESTAMP(9) WITH TIME ZONE,
    time_zone VARCHAR(255) NOT NULL,
    scope VARCHAR(16) NOT NULL,
    cultivation_id UUID REFERENCES cultivation(id),
    request_key VARCHAR(128) NOT NULL UNIQUE,
    meta JSON NOT NULL,
    active_scope VARCHAR(48) GENERATED ALWAYS AS
        (CASE WHEN cancelled_at IS NULL THEN COALESCE(CAST(cultivation_id AS VARCHAR), 'global') END),
    CHECK ((scope = 'global' AND cultivation_id IS NULL)
        OR (scope = 'cultivation' AND cultivation_id IS NOT NULL)),
    CHECK (cancelled_at >= planned_at),
    UNIQUE (target_date, active_scope)
);
