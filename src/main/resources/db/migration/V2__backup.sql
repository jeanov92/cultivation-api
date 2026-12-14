-- Serialize the transition from an empty database to its first personal records.
CREATE TABLE IF NOT EXISTS restore_guard (
    singleton INTEGER PRIMARY KEY CHECK (singleton = 1)
);
INSERT INTO restore_guard (singleton)
    SELECT 1 WHERE NOT EXISTS (SELECT 1 FROM restore_guard);

CREATE TABLE IF NOT EXISTS journal_item (
    id UUID PRIMARY KEY REFERENCES record_identity(public_id),
    cultivation_id UUID REFERENCES cultivation(id),
    item_kind VARCHAR(16) NOT NULL CHECK (item_kind IN ('entry','reference')),
    content CLOB NOT NULL
);
