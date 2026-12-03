CREATE TABLE feedback (
    id TEXT PRIMARY KEY NOT NULL,
    category TEXT NOT NULL CHECK (category IN ('bug', 'suggestion', 'criticism')),
    message TEXT NOT NULL,
    app_version TEXT NOT NULL,
    email TEXT,
    received_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);

CREATE INDEX feedback_by_received_at ON feedback (received_at DESC);
