-- AUTOINCREMENT: a deleted id must never return, or a late request could act on a stranger's row.
CREATE TABLE players (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    google_key TEXT NOT NULL UNIQUE,
    animal INTEGER NOT NULL,
    adjective INTEGER NOT NULL,
    created_at INTEGER NOT NULL
);

CREATE TABLE sessions (
    token_hash TEXT PRIMARY KEY NOT NULL,
    player_id INTEGER NOT NULL REFERENCES players (id) ON DELETE CASCADE,
    expires_at INTEGER NOT NULL
);
CREATE INDEX sessions_by_player ON sessions (player_id);

-- A row exists only after the first points of a week, so idle players fill no seats.
CREATE TABLE scores (
    week TEXT NOT NULL,
    player_id INTEGER NOT NULL REFERENCES players (id) ON DELETE CASCADE,
    seat INTEGER NOT NULL,
    points INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    PRIMARY KEY (week, player_id)
);
CREATE UNIQUE INDEX scores_by_seat ON scores (week, seat);
CREATE INDEX scores_by_player ON scores (player_id);

CREATE TABLE friend_groups (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    code TEXT NOT NULL UNIQUE,
    name INTEGER NOT NULL,
    created_at INTEGER NOT NULL
);

CREATE TABLE friend_members (
    group_id INTEGER NOT NULL REFERENCES friend_groups (id) ON DELETE CASCADE,
    player_id INTEGER NOT NULL REFERENCES players (id) ON DELETE CASCADE,
    PRIMARY KEY (group_id, player_id)
);
CREATE INDEX friend_members_by_player ON friend_members (player_id);
