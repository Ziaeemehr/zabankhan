import { googleSubject } from "./google.mjs";

const HOUR = 3_600_000;
const DAY = 24 * HOUR;
// How long after Monday 00:00 UTC the old week is still running somewhere.
const LATE_HOURS = 12;
const SEATS = 25;
const MAX_FRIENDS = 30;
const MAX_GROUPS = 3;
const SESSION_DAYS = 180;
const KEEP_WEEKS = 8;
// Stands in google_key for a player without a Google account; a real key is plain hex.
const GUEST = "guest:";
const MAX_BODY_BYTES = 8 * 1024;
// The app owns the translated names; the server only checks the ranges.
const EMBLEMS = 36;
const COLORS = 24;
const FIRST_NAMES = 108;
const GROUP_NAMES = 12;
const NAME_LETTERS = 20;
// So many group members hiding a name hide it for everybody: nobody reviews names by hand.
const HIDERS = 2;
// Letters and digits that cannot be mistaken for each other.
const CODE_LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

// Daily ceiling of weeklyPoints in Progress.kt: 100 cards x 3, 3 x 60 minutes,
// 5 lessons x 10, daily plan 10, streak 10. Exams have no cap there; ten a day count here.
const MAX_DAILY_POINTS = 300 + 180 + 50 + 10 + 10 + 100;

class Refused extends Error {
    constructor(status, headers) {
        super(String(status));
        this.status = status;
        this.headers = headers;
    }
}

const routes = {
    "GET /health": () => new Response("Zabankhan OK\n", {
        headers: { "Content-Type": "text/plain; charset=utf-8", "Cache-Control": "no-store" },
    }),
    "POST /login": login,
    "POST /guest": guest,
    "POST /link": withPlayer(link),
    "GET /league": withPlayer(league),
    "PUT /score": withPlayer(putScore),
    "PUT /profile": withPlayer(putProfile),
    "POST /logout": withPlayer(logout),
    "DELETE /account": withPlayer(deleteAccount),
    "POST /groups": withPlayer(createGroup),
    "POST /groups/join": withPlayer(joinGroup),
    "POST /groups/leave": withPlayer(leaveGroup),
    "POST /groups/hide-name": withPlayer(hideName),
};

export default {
    async fetch(request, env) {
        const { pathname } = new URL(request.url);
        const route = routes[`${request.method} ${pathname}`];
        try {
            if (!route) {
                const allowed = Object.keys(routes).filter((key) => key.endsWith(` ${pathname}`)).map((key) => key.split(" ")[0]);
                throw allowed.length ? new Refused(405, { Allow: allowed.join(", ") }) : new Refused(404);
            }
            return await route(request, env, Date.now());
        } catch (error) {
            if (error instanceof Refused) return new Response(null, { status: error.status, headers: error.headers });
            // No detail leaves the server, and none is logged: messages could carry a token.
            return new Response(null, { status: 500 });
        }
    },

    async scheduled(_event, env, _context) {
        await cleanUp(env.LEAGUE, Date.now());
    },
};

async function cleanUp(db, now) {
    await db.batch([
        db.prepare("DELETE FROM scores WHERE week < ?").bind(isoDate(now - KEEP_WEEKS * 7 * DAY)),
        db.prepare("DELETE FROM sessions WHERE expires_at < ?").bind(now),
        // Without a session nobody can reach a guest again.
        db.prepare(`DELETE FROM players WHERE google_key LIKE '${GUEST}%' AND NOT EXISTS (SELECT 1 FROM sessions WHERE player_id = players.id)`),
        db.prepare("DELETE FROM friend_groups WHERE NOT EXISTS (SELECT 1 FROM friend_members WHERE group_id = friend_groups.id)"),
    ]);
}

async function login(request, env, now) {
    await limit(env.LOGIN_LIMIT, request.headers.get("CF-Connecting-IP") ?? "unknown");
    const { idToken, ...input } = await readJson(request);
    if (typeof idToken !== "string") throw new Refused(400);
    const profile = readProfile(input);

    const subject = await googleSubject(idToken, (env.GOOGLE_CLIENT_IDS ?? "").split(",").filter(Boolean), now);
    if (!subject) throw new Refused(401);
    const key = await hmac(env.ACCOUNT_KEY, subject);

    // An existing player keeps their emblem, but who sees their first name follows what they just chose.
    // An app from before first names sends none, and then the stored one stays.
    const update = "firstName" in input
        ? "first_name = excluded.first_name, name_public = excluded.name_public" : "google_key = excluded.google_key";
    const player = await env.LEAGUE.prepare(
        "INSERT INTO players (google_key, emblem, color, first_name, name_public, created_at) VALUES (?, ?, ?, ?, ?, ?) " +
        `ON CONFLICT (google_key) DO UPDATE SET ${update} RETURNING id, emblem, color`
    ).bind(key, ...profile, now).first();
    const token = hex(crypto.getRandomValues(new Uint8Array(32)));
    await env.LEAGUE.prepare("INSERT INTO sessions (token_hash, player_id, expires_at) VALUES (?, ?, ?)")
        .bind(await sha256(token), player.id, now + SESSION_DAYS * DAY).run();
    return json({ token, emblem: player.emblem, color: player.color });
}

/** A player without a Google account: only this session leads to it. */
async function guest(request, env, now) {
    await limit(env.GUEST_LIMIT, request.headers.get("CF-Connecting-IP") ?? "unknown");
    const profile = readProfile(await readJson(request));
    const key = GUEST + hex(crypto.getRandomValues(new Uint8Array(32)));
    const token = hex(crypto.getRandomValues(new Uint8Array(32)));
    const db = env.LEAGUE;
    await db.batch([
        db.prepare("INSERT INTO players (google_key, emblem, color, first_name, name_public, created_at) VALUES (?, ?, ?, ?, ?, ?)")
            .bind(key, ...profile, now),
        db.prepare("INSERT INTO sessions (token_hash, player_id, expires_at) SELECT ?, id, ? FROM players WHERE google_key = ?")
            .bind(await sha256(token), now + SESSION_DAYS * DAY, key),
    ]);
    return json({ token, emblem: profile[0], color: profile[1] });
}

/** Ties a guest to a Google account. An account that already plays takes over the guest's points and groups. */
async function link(request, env, now, player) {
    const { idToken } = await readJson(request);
    if (typeof idToken !== "string") throw new Refused(400);
    const subject = await googleSubject(idToken, (env.GOOGLE_CLIENT_IDS ?? "").split(",").filter(Boolean), now);
    // Not 401: the app would take that for a dead session and forget the guest.
    if (!subject) throw new Refused(403);
    const key = await hmac(env.ACCOUNT_KEY, subject);
    const db = env.LEAGUE;
    const owner = await db.prepare("SELECT id FROM players WHERE google_key = ?").bind(key).first();
    // A repeated request after a lost answer.
    if (owner?.id === player.id) return new Response(null, { status: 204 });
    if (!player.guest) throw new Refused(400);
    if (!owner) {
        await db.prepare("UPDATE players SET google_key = ? WHERE id = ?").bind(key, player.id).run();
        return new Response(null, { status: 204 });
    }
    const move = (table) => db.prepare(`UPDATE OR IGNORE ${table} SET player_id = ?1 WHERE player_id = ?2`).bind(owner.id, player.id);
    const remove = (table, column) => db.prepare(`DELETE FROM ${table} WHERE ${column} = ?`).bind(player.id);
    await db.batch([
        db.prepare(
            "UPDATE scores SET points = MAX(points, (SELECT g.points FROM scores g WHERE g.player_id = ?2 AND g.week = scores.week)) " +
            "WHERE player_id = ?1 AND week IN (SELECT week FROM scores WHERE player_id = ?2)"
        ).bind(owner.id, player.id),
        db.prepare("UPDATE players SET name = COALESCE(name, (SELECT name FROM players WHERE id = ?2)) WHERE id = ?1").bind(owner.id, player.id),
        // A name hidden from others stays hidden after the move.
        move("hidden_names"),
        db.prepare("UPDATE OR IGNORE hidden_names SET hidden_by = ?1 WHERE hidden_by = ?2 AND player_id <> ?1").bind(owner.id, player.id),
        remove("hidden_names", "player_id"), remove("hidden_names", "hidden_by"),
        move("scores"), move("friend_members"), move("sessions"),
        remove("scores", "player_id"), remove("friend_members", "player_id"), remove("players", "id"),
    ]);
    return new Response(null, { status: 204 });
}

/** Tables of this week and of the week before. */
async function league(request, env, now, player) {
    const week = readWeek(new URL(request.url).searchParams.get("week"), now);
    const previous = isoDate(Date.parse(week) - 7 * DAY);
    const [current, last, groups] = await env.LEAGUE.batch([
        table(env.LEAGUE, week, player.id),
        table(env.LEAGUE, previous, player.id),
        env.LEAGUE.prepare(
            "SELECT g.id, g.code, g.name AS group_name, p.id AS player, p.emblem, p.color, p.first_name, COALESCE(s.points, 0) AS points, m.rowid AS ref, " +
            // The owner of a name always sees it, and never learns that it is hidden.
            "CASE WHEN p.id = mine.player_id OR (SELECT COUNT(*) + ? * COALESCE(SUM(h.hidden_by = mine.player_id), 0) " +
            "FROM hidden_names h WHERE h.player_id = p.id) < ? THEN p.name END AS name " +
            "FROM friend_members mine JOIN friend_groups g ON g.id = mine.group_id " +
            "JOIN friend_members m ON m.group_id = g.id JOIN players p ON p.id = m.player_id " +
            "LEFT JOIN scores s ON s.player_id = p.id AND s.week = ? " +
            "WHERE mine.player_id = ? ORDER BY g.id, points DESC, s.updated_at, p.id"
        ).bind(HIDERS, HIDERS, week, player.id),
    ]);
    const friends = new Map();
    for (const row of groups.results) {
        if (!friends.has(row.id)) friends.set(row.id, { code: row.code, name: row.group_name, members: [] });
        friends.get(row.id).members.push({ ...member(row, player.id), name: row.name, ref: row.ref });
    }
    return json({
        week,
        guest: player.guest,
        me: { emblem: player.emblem, color: player.color, firstName: player.first_name, namePublic: player.name_public === 1, name: player.name },
        table: current.results.map((row) => member(row, player.id)),
        // Players west of UTC can still add points until then.
        lastWeekFinal: now >= Date.parse(week) + LATE_HOURS * HOUR,
        lastWeek: last.results.map((row) => member(row, player.id)),
        groups: [...friends.values()],
    });
}

/** Players of a weekly table are strangers, so a first name leaves the server only when its owner made it public. */
function table(db, week, player) {
    return db.prepare(
        "SELECT p.id AS player, p.emblem, p.color, CASE WHEN p.name_public = 1 THEN p.first_name END AS first_name, s.points FROM scores mine " +
        `JOIN scores s ON s.week = mine.week AND s.seat BETWEEN mine.seat / ${SEATS} * ${SEATS} AND mine.seat / ${SEATS} * ${SEATS} + ${SEATS - 1} ` +
        "JOIN players p ON p.id = s.player_id WHERE mine.week = ? AND mine.player_id = ? " +
        "ORDER BY s.points DESC, s.updated_at, p.id"
    ).bind(week, player);
}

/** Internal player ids stay on the server. */
const member = (row, me) => ({ emblem: row.emblem, color: row.color, firstName: row.first_name, points: row.points, me: row.player === me });

async function putScore(request, env, now, player) {
    const { week: requested, points } = await readJson(request);
    const week = readWeek(requested, now);
    // One extra day covers clocks ahead of UTC.
    const days = Math.min(7, Math.floor((now - Date.parse(week)) / DAY) + 2);
    if (!Number.isInteger(points) || points < 0) throw new Refused(400);
    if (points === 0) return new Response(null, { status: 204 });

    // One statement, so two first scores cannot take the same seat. A second device never lowers the score.
    await env.LEAGUE.prepare(
        "INSERT INTO scores (week, player_id, seat, points, updated_at) " +
        "SELECT ?1, ?2, COALESCE(MAX(seat) + 1, 0), ?3, ?4 FROM scores WHERE week = ?1 " +
        "ON CONFLICT (week, player_id) DO UPDATE SET points = excluded.points, updated_at = excluded.updated_at " +
        "WHERE excluded.points > points"
    ).bind(week, player.id, Math.min(points, days * MAX_DAILY_POINTS), now).run();
    return new Response(null, { status: 204 });
}

async function putProfile(request, env, _now, player) {
    // An app from before first names sends none: keep the stored one.
    const { name = player.name, ...input } = await readJson(request);
    const profile = readProfile({ firstName: player.first_name, namePublic: player.name_public === 1, ...input });
    await env.LEAGUE.prepare("UPDATE players SET emblem = ?, color = ?, first_name = ?, name_public = ?, name = ? WHERE id = ?")
        .bind(...profile, readName(name), player.id).run();
    return new Response(null, { status: 204 });
}

async function logout(_request, env, _now, player) {
    await env.LEAGUE.prepare("DELETE FROM sessions WHERE token_hash = ?").bind(player.tokenHash).run();
    return new Response(null, { status: 204 });
}

async function deleteAccount(_request, env, _now, player) {
    const db = env.LEAGUE;
    const remove = (table, column) => db.prepare(`DELETE FROM ${table} WHERE ${column} = ?`).bind(player.id);
    await db.batch([
        endLonelyGroups(db, player.id), remove("friend_members", "player_id"),
        remove("hidden_names", "player_id"), remove("hidden_names", "hidden_by"),
        remove("sessions", "player_id"), remove("scores", "player_id"), remove("players", "id"),
    ]);
    return new Response(null, { status: 204 });
}

async function createGroup(request, env, now, player) {
    await limit(env.GROUP_LIMIT, String(player.id));
    const { name } = await readJson(request);
    if (!inRange(name, GROUP_NAMES)) throw new Refused(400);
    const code = groupCode();
    const db = env.LEAGUE;
    const [created] = await db.batch([
        db.prepare(
            "INSERT INTO friend_groups (code, name, created_at) SELECT ?1, ?2, ?3 " +
            `WHERE (SELECT COUNT(*) FROM friend_members WHERE player_id = ?4) < ${MAX_GROUPS}`
        ).bind(code, name, now, player.id),
        db.prepare("INSERT INTO friend_members (group_id, player_id) SELECT id, ? FROM friend_groups WHERE code = ?")
            .bind(player.id, code),
    ]);
    if (!created.meta.changes) throw new Refused(409);
    return json({ code });
}

async function joinGroup(request, env, _now, player) {
    await limit(env.GROUP_LIMIT, String(player.id));
    const code = await readCode(request);
    const db = env.LEAGUE;
    const joined = await db.prepare(
        "INSERT INTO friend_members (group_id, player_id) SELECT g.id, ?2 FROM friend_groups g WHERE g.code = ?1 " +
        `AND (SELECT COUNT(*) FROM friend_members WHERE group_id = g.id) < ${MAX_FRIENDS} ` +
        `AND (SELECT COUNT(*) FROM friend_members WHERE player_id = ?2) < ${MAX_GROUPS} ` +
        "ON CONFLICT DO NOTHING"
    ).bind(code, player.id).run();
    if (joined.meta.changes) return new Response(null, { status: 204 });

    const group = await db.prepare(
        "SELECT (SELECT COUNT(*) FROM friend_members WHERE group_id = g.id) AS size, " +
        "EXISTS (SELECT 1 FROM friend_members WHERE group_id = g.id AND player_id = ?2) AS already " +
        "FROM friend_groups g WHERE g.code = ?1"
    ).bind(code, player.id).first();
    if (!group) throw new Refused(404);
    if (group.already) return new Response(null, { status: 204 });
    return json({ reason: group.size >= MAX_FRIENDS ? "group_full" : "too_many_groups" }, 409);
}

async function leaveGroup(request, env, _now, player) {
    const code = await readCode(request);
    const db = env.LEAGUE;
    await db.batch([
        endLonelyGroups(db, player.id, "AND code = ?2", code),
        db.prepare("DELETE FROM friend_members WHERE player_id = ? AND group_id = (SELECT id FROM friend_groups WHERE code = ?)")
            .bind(player.id, code),
    ]);
    return new Response(null, { status: 204 });
}

/** Hides the name of one member from this player. `ref` names a membership, so ids stay on the server. */
async function hideName(request, env, _now, player) {
    const { ref } = await readJson(request);
    if (!Number.isInteger(ref)) throw new Refused(400);
    await env.LEAGUE.prepare(
        "INSERT OR IGNORE INTO hidden_names (player_id, hidden_by) SELECT m.player_id, ?1 FROM friend_members m " +
        "JOIN friend_members mine ON mine.group_id = m.group_id AND mine.player_id = ?1 WHERE m.rowid = ?2 AND m.player_id <> ?1"
    ).bind(player.id, ref).run();
    return new Response(null, { status: 204 });
}

/** Deletes the groups in which this player is the only member; the membership goes with them. */
const endLonelyGroups = (db, player, filter = "", ...values) => db.prepare(
    "DELETE FROM friend_groups WHERE id IN (SELECT group_id FROM friend_members WHERE player_id = ?1) " +
    `AND NOT EXISTS (SELECT 1 FROM friend_members WHERE group_id = friend_groups.id AND player_id <> ?1) ${filter}`
).bind(player, ...values);

function withPlayer(handler) {
    return async (request, env, now) => {
        const token = /^Bearer ([a-f0-9]{64})$/.exec(request.headers.get("Authorization") ?? "")?.[1];
        if (!token) throw new Refused(401);
        const tokenHash = await sha256(token);
        const player = await env.LEAGUE.prepare(
            "SELECT p.id, p.emblem, p.color, p.first_name, p.name_public, p.name, p.google_key, s.expires_at FROM sessions s JOIN players p ON p.id = s.player_id " +
            "WHERE s.token_hash = ? AND s.expires_at > ?"
        ).bind(tokenHash, now).first();
        if (!player) throw new Refused(401);
        await limit(env.PLAYER_LIMIT, String(player.id));
        const { google_key, expires_at, ...rest } = player;
        const guest = google_key.startsWith(GUEST);
        // A guest cannot sign in again, so the session of an active one must not run out.
        if (guest && expires_at < now + SESSION_DAYS / 2 * DAY) {
            await env.LEAGUE.prepare("UPDATE sessions SET expires_at = ? WHERE token_hash = ?").bind(now + SESSION_DAYS * DAY, tokenHash).run();
        }
        return handler(request, env, now, { ...rest, guest, tokenHash });
    };
}

async function limit(limiter, key) {
    if (!(await limiter.limit({ key })).success) throw new Refused(429, { "Retry-After": "60" });
}

/** Weeks start on Monday in the player's own time zone, so UTC-12 to UTC+14 must all pass. */
function readWeek(week, now) {
    if (typeof week !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(week)) throw new Refused(400);
    const start = Date.parse(week);
    if (Number.isNaN(start) || isoDate(start) !== week || new Date(start).getUTCDay() !== 1) throw new Refused(400);
    if (now < start - 14 * HOUR || now >= start + 7 * DAY + LATE_HOURS * HOUR) throw new Refused(400);
    return week;
}

async function readCode(request) {
    const { code } = await readJson(request);
    const normal = typeof code === "string" ? code.trim().toUpperCase() : "";
    if (normal.length !== 6 || [...normal].some((letter) => !CODE_LETTERS.includes(letter))) throw new Refused(400);
    return normal;
}

async function readJson(request) {
    const type = request.headers.get("Content-Type")?.split(";", 1)[0].trim().toLowerCase();
    if (type !== "application/json") throw new Refused(415);
    if (!request.body) throw new Refused(400);
    const reader = request.body.getReader();
    const chunks = [];
    let bytes = 0;
    for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        bytes += value.byteLength;
        if (bytes > MAX_BODY_BYTES) {
            await reader.cancel();
            throw new Refused(413);
        }
        chunks.push(value);
    }
    let input;
    try {
        input = JSON.parse(await new Blob(chunks).text());
    } catch {
        throw new Refused(400);
    }
    if (!input || typeof input !== "object" || Array.isArray(input)) throw new Refused(400);
    return input;
}

const inRange = (value, size) => Number.isInteger(value) && value >= 0 && value < size;

/** The four profile columns, in table order. Without a first name nothing can be public. */
function readProfile({ emblem, color, firstName = null, namePublic = false }) {
    if (!inRange(emblem, EMBLEMS) || !inRange(color, COLORS)) throw new Refused(400);
    if (firstName !== null && !inRange(firstName, FIRST_NAMES)) throw new Refused(400);
    if (typeof namePublic !== "boolean") throw new Refused(400);
    return [emblem, color, firstName, firstName !== null && namePublic ? 1 : 0];
}

/** Null for no name. Refuses with 422 what could carry a contact, an address or a trick of invisible characters. */
function readName(name) {
    if (name === null) return null;
    if (typeof name !== "string") throw new Refused(400);
    // Persian needs the zero-width non-joiner; every other invisible character is refused.
    const clean = name.normalize("NFC").trim().replace(/\s+/g, " ");
    if (!clean) return null;
    const digits = clean.match(/\p{Nd}/gu)?.length ?? 0;
    if ([...clean].length > NAME_LETTERS || digits > 4 || !/\p{L}/u.test(clean) || /[^\p{L}\p{M}\p{Nd} \u200c'’._-]/u.test(clean)
        || /\p{L}\.\p{L}{2,}/u.test(clean) || /\p{M}{4,}/u.test(clean)) throw new Refused(422);
    return clean;
}

const isoDate = (ms) => new Date(ms).toISOString().slice(0, 10);
const json = (value, status = 200) => Response.json(value, { status, headers: { "Cache-Control": "no-store" } });
const hex = (bytes) => [...new Uint8Array(bytes)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
const utf8 = (text) => new TextEncoder().encode(text);
const sha256 = async (text) => hex(await crypto.subtle.digest("SHA-256", utf8(text)));

async function hmac(secret, text) {
    // An empty key would make the stored account keys guessable.
    if (!secret || secret.length < 32) throw new Error("ACCOUNT_KEY is missing");
    const key = await crypto.subtle.importKey("raw", utf8(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
    return hex(await crypto.subtle.sign("HMAC", key, utf8(text)));
}

function groupCode() {
    let code = "";
    while (code.length < 6) {
        const byte = crypto.getRandomValues(new Uint8Array(1))[0];
        // Drop the uneven tail so every letter is equally likely.
        if (byte < 256 - (256 % CODE_LETTERS.length)) code += CODE_LETTERS[byte % CODE_LETTERS.length];
    }
    return code;
}
