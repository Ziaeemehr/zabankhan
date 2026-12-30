-- A name the player typed. Only friend groups see it; first_name stays for apps that still send a list number.
ALTER TABLE players ADD COLUMN name TEXT;

-- Who hid whose name. One row hides it for that person, two hide it for everybody.
CREATE TABLE hidden_names (
    player_id INTEGER NOT NULL REFERENCES players (id) ON DELETE CASCADE,
    hidden_by INTEGER NOT NULL REFERENCES players (id) ON DELETE CASCADE,
    PRIMARY KEY (player_id, hidden_by)
);
CREATE INDEX hidden_names_by_hider ON hidden_names (hidden_by);
