-- An optional number from the app's list of first names. Only friend groups see it unless the player makes it public.
ALTER TABLE players ADD COLUMN first_name INTEGER;
ALTER TABLE players ADD COLUMN name_public INTEGER NOT NULL DEFAULT 0;
