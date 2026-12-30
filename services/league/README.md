# League server

A Cloudflare Worker with a private D1 database. It holds the weekly tables of
up to 25 players and the friend groups. Points are computed by the app
(`Progress.kt`, `weeklyPoints`); the server only cuts impossible values, so
a modified app can still invent plausible points.

## What is stored

- A keyed hash of the Google account id, never the id, email, name or photo; for a guest a random key instead
- The chosen emblem and color, as numbers the app translates
- Optionally a typed name for friend groups, and who hid it
- From older apps: a first name from their list, as a number, and whether strangers may see it
- Points per week, kept for eight weeks
- A hash of each session token, valid for 180 days; for an active guest it is renewed
- Friend groups and their members

`DELETE /account` removes every row of a player. Rate limits use the
connection address and do not store it. The weekly cleaning removes guests whose
last session is gone, because nobody can reach them again. Changing `ACCOUNT_KEY` disconnects
every player from their history, so back it up.

## Addresses

All bodies are JSON. Every address except `/health`, `/login` and `/guest` needs
`Authorization: Bearer <token>`. `week` is the Monday of the player's local week.

| Address | Body | Answer |
|---|---|---|
| `GET /health` | | plain text |
| `POST /login` | `idToken`, `emblem`, `color`, optional `firstName`, `namePublic` | `token`, `emblem`, `color` |
| `POST /guest` | `emblem`, `color`, optional `firstName`, `namePublic` | `token`, `emblem`, `color` |
| `POST /link` | `idToken` | 204, 403 for a bad Google token. A guest becomes that account, or joins into it when it already plays |
| `GET /league?week=` | | `week`, `guest`, `me`, `table`, `lastWeek`, `lastWeekFinal`, `groups` |
| `PUT /score` | `week`, `points` | 204 |
| `PUT /profile` | `emblem`, `color`, optional `name`, `firstName`, `namePublic` | 204, 422 for a refused name |
| `POST /groups` | `name` | `code`, or 409 at three groups |
| `POST /groups/join` | `code` | 204, 404 for an unknown code, 409 with `reason`: `group_full` or `too_many_groups` |
| `POST /groups/leave` | `code` | 204 |
| `POST /groups/hide-name` | `ref` of a group member | 204. Hides the name for this player, and for everybody at the second player |
| `POST /logout`, `DELETE /account` | | 204 |

`lastWeekFinal` turns true on Monday 12:00 UTC; until then the ranking of last week can change.

Friend groups always carry `firstName`; `table` and `lastWeek` only when the player set `namePublic`.

Other answers: 400 bad value, 401 sign in again, 429 wait a minute.
Ranges: `emblem` 0-35, `color` 0-23, `firstName` 0-107 or null, group `name` 0-11. Extend a list only at its end.

## Deploy

1. Create the database and put its id into `wrangler.toml`.

   ```sh
   npx wrangler d1 create zabankhan-league
   npx wrangler d1 migrations apply zabankhan-league --remote
   ```

2. Put the OAuth client ids of the Android, iOS and desktop sign-in into
   `GOOGLE_CLIENT_IDS`. While it is empty, every login is refused.
3. Set the hash key once, from a password manager, then deploy.

   ```sh
   openssl rand -hex 32
   npx wrangler secret put ACCOUNT_KEY
   npx wrangler deploy
   ```

On every later release, apply the migrations before `npx wrangler deploy`: the
new code reads the new columns.

## Verify

```sh
node --test worker.test.mjs
```

Also start it with `npx wrangler dev --local`: the real runtime refuses some
code that Node accepts.
