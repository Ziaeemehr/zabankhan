import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { before, test } from "node:test";
import * as entry from "./worker.mjs";

const worker = entry.default;
const MAX_DAILY_POINTS = 650;

const migration = ["0001_create_league", "0002_emblems", "0003_first_names", "0004_typed_names"]
    .map((name) => readFileSync(new URL(`./migrations/${name}.sql`, import.meta.url), "utf8")).join("\n");
const WEDNESDAY = Date.parse("2026-12-30T10:00:00Z");
const WEEK = "2026-12-28";
const HOUR = 3_600_000;
const CLIENT = "app.apps.googleusercontent.com";
const RSA = { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]) };
let google, stranger;

before(async () => {
    google = await crypto.subtle.generateKey(RSA, true, ["sign", "verify"]);
    stranger = await crypto.subtle.generateKey(RSA, true, ["sign", "verify"]);
    const jwk = await crypto.subtle.exportKey("jwk", google.publicKey);
    globalThis.fetch = async (url) => {
        assert.equal(String(url), "https://www.googleapis.com/oauth2/v3/certs");
        return Response.json({ keys: [{ ...jwk, kid: "k1" }] }, { headers: { "Cache-Control": "max-age=3600" } });
    };
});

const base64url = (data) => Buffer.from(data).toString("base64url");

async function idToken(sub, claims = {}, { header = {}, key = google.privateKey } = {}) {
    const seconds = Math.floor(Date.now() / 1000);
    const head = base64url(JSON.stringify({ alg: "RS256", kid: "k1", ...header }));
    const body = base64url(JSON.stringify({
        iss: "https://accounts.google.com", aud: CLIENT, sub, iat: seconds, exp: seconds + 3600,
        email: "reader@example.org", name: "Real Name", ...claims,
    }));
    return `${head}.${body}.${base64url(await crypto.subtle.sign(RSA.name, key, Buffer.from(`${head}.${body}`)))}`;
}

function d1(db) {
    const statement = (sql, values = []) => {
        const run = () => {
            const prepared = db.prepare(sql);
            if (prepared.columns().length) return { results: prepared.all(...values), meta: {} };
            return { results: [], meta: { changes: Number(prepared.run(...values).changes) } };
        };
        return { bind: (...next) => statement(sql, next), run, all: run, first: () => run().results[0] ?? null };
    };
    return {
        prepare: statement,
        batch(list) {
            db.exec("BEGIN");
            try {
                const results = list.map((item) => item.run());
                db.exec("COMMIT");
                return results;
            } catch (error) {
                db.exec("ROLLBACK");
                throw error;
            }
        },
    };
}

function setup(t, now = WEDNESDAY) {
    t.mock.timers.enable({ apis: ["Date"], now });
    const db = new DatabaseSync(":memory:");
    db.exec("PRAGMA foreign_keys = ON");
    db.exec(migration);
    t.after(() => db.close());
    const open = { limit: async () => ({ success: true }) };
    const env = {
        LEAGUE: d1(db), LOGIN_LIMIT: open, GUEST_LIMIT: open, PLAYER_LIMIT: open, GROUP_LIMIT: open,
        GOOGLE_CLIENT_IDS: `other.apps.googleusercontent.com,${CLIENT}`, ACCOUNT_KEY: "test-key-".repeat(5),
    };
    const call = (method, path, token, body) => worker.fetch(new Request(`https://league.test${path}`, {
        method,
        headers: { ...(token && { Authorization: `Bearer ${token}` }), ...(body && { "Content-Type": "application/json" }) },
        body: body && JSON.stringify(body),
    }), env);
    const login = async (sub, emblem = 1, color = 2) =>
        (await (await call("POST", "/login", null, { idToken: await idToken(sub), emblem, color })).json()).token;
    const score = async (token, points, week = WEEK) => (await call("PUT", "/score", token, { week, points })).status;
    const league = async (token, week = WEEK) => (await call("GET", `/league?week=${week}`, token)).json();
    const guest = async (emblem = 1, color = 2) => (await (await call("POST", "/guest", null, { emblem, color })).json()).token;
    return { db, env, call, login, guest, score, league };
}

test("the entry file exports only the handler", () => {
    // workerd refuses to start when an entry file also exports plain values.
    assert.deepEqual(Object.keys(entry), ["default"]);
});

test("health and unknown addresses", async (t) => {
    const { call } = setup(t);
    assert.equal(await (await call("GET", "/health")).text(), "Zabankhan OK\n");
    const wrong = await call("POST", "/health");
    assert.equal(wrong.status, 405);
    assert.equal(wrong.headers.get("Allow"), "GET");
    assert.equal((await call("GET", "/")).status, 404);
});

test("login refuses forged, expired and foreign tokens", async (t) => {
    const { call, db } = setup(t);
    const seconds = WEDNESDAY / 1000;
    const good = await idToken("a");
    const bad = {
        signature: await idToken("a", {}, { key: stranger.privateKey }),
        expired: await idToken("a", { iat: seconds - 7200, exp: seconds - 3600 }),
        future: await idToken("a", { iat: seconds + 3600, exp: seconds + 7200 }),
        noExpiry: await idToken("a", { exp: undefined }),
        audience: await idToken("a", { aud: "evil.apps.googleusercontent.com" }),
        issuer: await idToken("a", { iss: "https://evil.example" }),
        unsigned: await idToken("a", {}, { header: { alg: "none" } }),
        unknownKey: await idToken("a", {}, { header: { kid: "k2" } }),
        swappedClaims: [good.split(".")[0], (await idToken("b")).split(".")[1], good.split(".")[2]].join("."),
        garbage: "x.y",
    };
    for (const [name, token] of Object.entries(bad)) {
        assert.equal((await call("POST", "/login", null, { idToken: token, emblem: 0, color: 0 })).status, 401, name);
    }
    assert.equal((await call("POST", "/login", null, { idToken: good, emblem: 36, color: 0 })).status, 400);
    assert.equal(db.prepare("SELECT COUNT(*) AS n FROM players").get().n, 0);
});

test("login keeps one player per account and stores nothing readable from Google", async (t) => {
    const { db, login, league } = setup(t);
    const first = await login("google-subject-1", 3, 4);
    const second = await login("google-subject-1", 5, 6);
    assert.notEqual(first, second);
    assert.deepEqual((await league(second)).me, { emblem: 3, color: 4, firstName: null, namePublic: false, name: null });
    const stored = JSON.stringify([db.prepare("SELECT * FROM players").all(), db.prepare("SELECT * FROM sessions").all()]);
    for (const secret of ["google-subject-1", "reader@example.org", "Real Name", first, second]) assert.ok(!stored.includes(secret));
});

test("a missing server secret stops login", async (t) => {
    const { env, call } = setup(t);
    env.ACCOUNT_KEY = "";
    assert.equal((await call("POST", "/login", null, { idToken: await idToken("a"), emblem: 0, color: 0 })).status, 500);
});

test("every player address needs a live session", async (t) => {
    const { call, login } = setup(t);
    const token = await login("a");
    for (const [method, path] of [["GET", `/league?week=${WEEK}`], ["PUT", "/score"], ["PUT", "/profile"], ["POST", "/logout"], ["POST", "/link"],
        ["DELETE", "/account"], ["POST", "/groups"], ["POST", "/groups/join"], ["POST", "/groups/leave"], ["POST", "/groups/hide-name"]]) {
        assert.equal((await call(method, path)).status, 401, path);
        assert.equal((await call(method, path, "0".repeat(64))).status, 401, path);
    }
    assert.equal((await call("POST", "/logout", token)).status, 204);
    assert.equal((await call("GET", `/league?week=${WEEK}`, token)).status, 401);
    const old = await login("a");
    t.mock.timers.setTime(WEDNESDAY + 181 * 24 * HOUR);
    assert.equal((await call("GET", "/league?week=2027-06-28", old)).status, 401);
});

test("scores rank players, never go down and stay possible", async (t) => {
    const { login, score, league } = setup(t);
    const a = await login("a", 1, 1), b = await login("b", 2, 2);
    assert.deepEqual((await league(a)).table, []);
    assert.equal(await score(a, 0), 204);
    assert.deepEqual((await league(a)).table, []);
    await score(a, 100);
    await score(b, 150);
    await score(b, 90);
    assert.deepEqual((await league(a)).table, [
        { emblem: 2, color: 2, firstName: null, points: 150, me: false }, { emblem: 1, color: 1, firstName: null, points: 100, me: true },
    ]);
    // Wednesday: three days, plus one for clocks ahead of UTC.
    assert.equal(await score(a, 4 * MAX_DAILY_POINTS), 204);
    assert.equal(await score(a, 1e9), 204);
    assert.equal((await league(a)).table[0].points, 4 * MAX_DAILY_POINTS);
    for (const points of [-1, 1.5, "20", null]) assert.equal(await score(a, points), 400, String(points));
});

test("the 26th player opens a second table", async (t) => {
    const { login, score, league } = setup(t);
    const tokens = [];
    for (let i = 0; i < 26; i++) {
        tokens.push(await login(`player-${i}`));
        await score(tokens[i], 10 + i);
    }
    assert.equal((await league(tokens[0])).table.length, 25);
    assert.equal((await league(tokens[25])).table.length, 1);
});

test("weeks follow local Mondays and last week stays readable", async (t) => {
    const monday = Date.parse(WEEK);
    const { login, score, league } = setup(t, monday - 14 * HOUR);
    const token = await login("a");
    assert.equal(await score(token, 20), 204);
    t.mock.timers.setTime(monday - 14 * HOUR - 1);
    assert.equal(await score(token, 21), 400);
    t.mock.timers.setTime(monday + 7 * 24 * HOUR + 12 * HOUR - 1);
    assert.equal(await score(token, 30), 204);
    assert.equal(await score(token, 5, "2027-01-04"), 204);
    const next = await league(token, "2027-01-04");
    assert.equal(next.table[0].points, 5);
    assert.equal(next.lastWeek[0].points, 30);
    assert.equal(next.lastWeekFinal, false);
    t.mock.timers.setTime(monday + 7 * 24 * HOUR + 12 * HOUR);
    assert.equal((await league(token, "2027-01-04")).lastWeekFinal, true);
    for (const week of [WEEK, "2027-01-05", "2027-13-01", "2027-02-29", "x"]) assert.equal(await score(token, 40, week), 400, week);
});

test("friends join by code, within limits, and the group ends with its last member", async (t) => {
    const { db, call, login, score, league } = setup(t);
    const a = await login("a", 1), b = await login("b", 2);
    const { code } = await (await call("POST", "/groups", a, { name: 3 })).json();
    assert.match(code, /^[A-HJ-NP-Z2-9]{6}$/);
    assert.equal((await call("POST", "/groups/join", b, { code: "ZZZZZZ" })).status, 404);
    assert.equal((await call("POST", "/groups/join", b, { code: "' OR 1" })).status, 400);
    assert.equal((await call("POST", "/groups/join", b, { code: ` ${code.toLowerCase()} ` })).status, 204);
    assert.equal((await call("POST", "/groups/join", b, { code })).status, 204);
    await score(b, 12);
    const [group] = (await league(a)).groups;
    assert.deepEqual([group.code, group.name, group.members.map((m) => [m.emblem, m.points, m.me])], [code, 3, [[2, 12, false], [1, 0, true]]]);

    for (let i = 0; i < 28; i++) assert.equal((await call("POST", "/groups/join", await login(`friend-${i}`), { code })).status, 204);
    const late = await call("POST", "/groups/join", await login("late"), { code });
    assert.deepEqual([late.status, await late.json()], [409, { reason: "group_full" }]);
    assert.equal((await call("POST", "/groups/join", a, { code })).status, 204);

    for (const status of [200, 200, 409]) assert.equal((await call("POST", "/groups", a, { name: 0 })).status, status);
    const other = await (await call("POST", "/groups", b, { name: 0 })).json();
    const many = await call("POST", "/groups/join", a, other);
    assert.deepEqual([many.status, await many.json()], [409, { reason: "too_many_groups" }]);
    await call("POST", "/groups/leave", b, other);
    for (const own of (await league(a)).groups.slice(1)) await call("POST", "/groups/leave", a, { code: own.code });
    assert.equal(db.prepare("SELECT COUNT(*) AS n FROM friend_groups").get().n, 1);
});

test("deleting an account removes every row of that player only", async (t) => {
    const { db, call, login, score } = setup(t);
    const a = await login("a"), b = await login("b");
    await score(a, 10);
    await score(b, 20);
    await call("POST", "/groups", a, { name: 1 });
    const shared = await (await call("POST", "/groups", a, { name: 2 })).json();
    await call("POST", "/groups/join", b, shared);
    assert.equal((await call("DELETE", "/account", a)).status, 204);
    const count = (table) => db.prepare(`SELECT COUNT(*) AS n FROM ${table}`).get().n;
    assert.deepEqual(["players", "sessions", "scores", "friend_groups", "friend_members"].map(count), [1, 1, 1, 1, 1]);
    assert.equal((await call("DELETE", "/account", a)).status, 401);
});

test("deleted ids are never reused", async (t) => {
    const { db, call, login } = setup(t);
    assert.equal((await call("DELETE", "/account", await login("a"))).status, 204);
    await login("b");
    assert.equal(db.prepare("SELECT id FROM players").get().id, 2);
});

test("a player can change the name", async (t) => {
    const { call, login, league } = setup(t);
    const token = await login("a");
    assert.equal((await call("PUT", "/profile", token, { emblem: 35, color: 23 })).status, 204);
    assert.deepEqual((await league(token)).me, { emblem: 35, color: 23, firstName: null, namePublic: false, name: null });
    assert.equal((await call("PUT", "/profile", token, { emblem: 35, color: 24 })).status, 400);
});

test("strangers see a first name only when its owner made it public", async (t) => {
    const { call, login, score, league } = setup(t);
    const a = await login("a", 1), b = await login("b", 2);
    await score(a, 10);
    await score(b, 20);
    const { code } = await (await call("POST", "/groups", a, { name: 0 })).json();
    await call("POST", "/groups/join", b, { code });
    const seen = async () => {
        const { table, groups } = await league(b);
        return [table, groups[0].members].map((rows) => rows.find((row) => !row.me).firstName);
    };
    const save = async (profile) => (await call("PUT", "/profile", a, { emblem: 1, color: 2, ...profile })).status;

    assert.deepEqual(await seen(), [null, null]);
    assert.equal(await save({ firstName: 107 }), 204);
    assert.deepEqual(await seen(), [null, 107]);
    // The owner's own row shows what others see.
    assert.equal((await league(a)).table.find((row) => row.me).firstName, null);
    assert.equal(await save({ firstName: 107, namePublic: true }), 204);
    assert.deepEqual(await seen(), [107, 107]);
    assert.deepEqual((await league(a)).me, { emblem: 1, color: 2, firstName: 107, namePublic: true, name: null });
    // The app from before first names sends neither field.
    assert.equal(await save({}), 204);
    assert.deepEqual(await seen(), [107, 107]);
    assert.equal(await save({ firstName: null, namePublic: true }), 204);
    assert.deepEqual((await league(a)).me, { emblem: 1, color: 2, firstName: null, namePublic: false, name: null });
    for (const bad of [{ firstName: 108 }, { firstName: -1 }, { firstName: "Sara" }, { namePublic: 1 }]) assert.equal(await save(bad), 400);
});

test("signing in again applies the name choice just made", async (t) => {
    const { call, league } = setup(t);
    const enter = async (choice) => {
        const answer = await call("POST", "/login", null, { idToken: await idToken("a"), emblem: 1, color: 2, ...choice });
        return (await league((await answer.json()).token)).me;
    };
    const me = { emblem: 1, color: 2, name: null };
    assert.deepEqual(await enter({ firstName: 5, namePublic: true }), { ...me, firstName: 5, namePublic: true });
    assert.deepEqual(await enter({}), { ...me, firstName: 5, namePublic: true });
    assert.deepEqual(await enter({ firstName: 6, namePublic: false }), { ...me, firstName: 6, namePublic: false });
    assert.deepEqual(await enter({ firstName: null, namePublic: false }), { ...me, firstName: null, namePublic: false });
});

test("limits and malformed bodies", async (t) => {
    const { env, call, login } = setup(t);
    const token = await login("a");
    assert.equal((await call("PUT", "/score", token, { week: WEEK, points: 1, pad: "x".repeat(9000) })).status, 413);
    assert.equal((await call("PUT", "/score", token)).status, 415);
    assert.equal((await call("PUT", "/score", token, [1])).status, 400);
    const closed = { limit: async () => ({ success: false }) };
    env.GROUP_LIMIT = closed;
    assert.equal((await call("POST", "/groups/join", token, { code: "ABCDEF" })).status, 429);
    env.PLAYER_LIMIT = closed;
    assert.equal((await call("GET", `/league?week=${WEEK}`, token)).status, 429);
    env.GUEST_LIMIT = closed;
    assert.equal((await call("POST", "/guest", null, { emblem: 1, color: 1 })).status, 429);
    env.LOGIN_LIMIT = closed;
    assert.equal((await call("POST", "/login", null, {})).status, 429);
});

test("cleaning removes old weeks and dead sessions", async (t) => {
    const { db, env, login, score } = setup(t);
    await score(await login("a"), 10);
    await worker.scheduled({}, env);
    assert.equal(db.prepare("SELECT COUNT(*) AS n FROM scores").get().n, 1);
    t.mock.timers.setTime(WEDNESDAY + 200 * 24 * HOUR);
    await worker.scheduled({}, env);
    assert.equal(db.prepare("SELECT COUNT(*) AS n FROM scores").get().n, 0);
    assert.equal(db.prepare("SELECT COUNT(*) AS n FROM sessions").get().n, 0);
    assert.equal(db.prepare("SELECT COUNT(*) AS n FROM players").get().n, 1);
});

test("a guest plays without Google and can connect it later", async (t) => {
    const { db, call, login, guest, score, league } = setup(t);
    assert.equal((await call("POST", "/guest", null, { emblem: 36, color: 0 })).status, 400);
    const a = await guest(3, 4), b = await login("b");
    await score(a, 10);
    await score(b, 20);
    assert.deepEqual((await league(b)).table.map((row) => row.points), [20, 10]);
    assert.equal((await league(a)).guest, true);
    assert.equal((await league(b)).guest, false);

    const forged = await idToken("a", {}, { key: stranger.privateKey });
    assert.equal((await call("POST", "/link", a, { idToken: forged })).status, 403);
    assert.equal((await league(a)).guest, true);
    for (let i = 0; i < 2; i++) assert.equal((await call("POST", "/link", a, { idToken: await idToken("a") })).status, 204);
    assert.equal((await call("POST", "/link", a, { idToken: await idToken("other") })).status, 400);
    const again = await league(await login("a", 9, 9));
    assert.deepEqual([again.guest, again.me.emblem, again.table[1].points], [false, 3, 10]);
    assert.equal(db.prepare("SELECT COUNT(*) AS n FROM players").get().n, 2);
});

test("a guest joins into an account that already plays", async (t) => {
    const { db, call, login, guest, score, league } = setup(t);
    const old = await login("a", 5, 6), a = await guest(1, 1);
    await score(old, 30, "2026-12-28");
    await score(a, 50);
    t.mock.timers.setTime(WEDNESDAY + 7 * 24 * HOUR);
    await score(a, 7, "2027-01-04");
    const shared = await (await call("POST", "/groups", old, { name: 1 })).json();
    await call("POST", "/groups/join", a, shared);
    await call("POST", "/groups", a, { name: 2 });
    assert.equal((await call("POST", "/link", a, { idToken: await idToken("a") })).status, 204);
    const now = await league(a, "2027-01-04");
    assert.deepEqual([now.guest, now.me.emblem, now.table.map((row) => row.points), now.lastWeek.map((row) => row.points)], [false, 5, [7], [50]]);
    assert.deepEqual(now.groups.map((group) => group.members.length), [1, 1]);
    assert.equal(db.prepare("SELECT COUNT(*) AS n FROM players").get().n, 1);
});

test("an active guest stays, a lost one is cleaned away", async (t) => {
    const { db, env, call, login, guest, score, league } = setup(t);
    const active = await guest(), lost = await guest();
    await login("a");
    await score(lost, 5);
    await call("POST", "/groups", lost, { name: 1 });
    t.mock.timers.setTime(WEDNESDAY + 98 * 24 * HOUR);
    assert.equal((await league(active, "2027-04-05")).guest, true);
    t.mock.timers.setTime(WEDNESDAY + 196 * 24 * HOUR);
    await worker.scheduled({}, env);
    assert.equal((await league(active, "2027-07-12")).guest, true);
    const count = (table) => db.prepare(`SELECT COUNT(*) AS n FROM ${table}`).get().n;
    assert.deepEqual(["players", "sessions", "scores", "friend_groups", "friend_members"].map(count), [2, 1, 0, 0, 0]);
});

test("only friends see a typed name, and hiding it needs no moderator", async (t) => {
    const { call, login, score, league } = setup(t);
    const [a, b, c, stranger] = [await login("a"), await login("b"), await login("c"), await login("d")];
    for (const token of [a, b, c, stranger]) await score(token, 10);
    const { code } = await (await call("POST", "/groups", a, { name: 0 })).json();
    for (const token of [b, c]) await call("POST", "/groups/join", token, { code });
    const save = async (name) => (await call("PUT", "/profile", a, { emblem: 1, color: 2, name })).status;
    const row = async (token, find = (m) => m.name === "رها‌جان") => (await league(token)).groups[0].members.find(find);

    assert.equal(await save("  رها‌جان "), 204);
    assert.equal((await league(a)).me.name, "رها‌جان");
    assert.ok(!JSON.stringify([(await league(b)).table, (await league(stranger))]).includes("رها"));
    // An app that knows no typed names keeps it.
    assert.equal((await call("PUT", "/profile", a, { emblem: 3, color: 2 })).status, 204);
    const { ref } = await row(b);
    const hide = async (token, target = ref) => (await call("POST", "/groups/hide-name", token, { ref: target })).status;

    assert.equal(await hide(stranger), 204);
    assert.equal(await hide(a), 204);
    assert.equal(await hide(b, "1"), 400);
    assert.ok(await row(c));
    await hide(b); await hide(b);
    assert.equal(await row(b), undefined);
    assert.ok(await row(c));
    await save("رها‌جان");
    assert.equal(await row(b), undefined);
    const late = await login("e");
    await call("POST", "/groups/join", late, { code });
    assert.ok(await row(late));
    await hide(c);
    assert.equal(await row(late), undefined);
    assert.ok(await row(a));

    for (const bad of ["x".repeat(21), "a@b", "t.me/x", "zaban.com", "09123456789", "۰۹۱۲۳۴۵", "\u202eabc", "123", "a\u200bb", "<b>"]) assert.equal(await save(bad), 422, bad);
    for (const good of ["Zoé 2", "O’Neil", "J. K.", "Анна", "علی ۱۲", "x".repeat(20)]) assert.equal(await save(good), 204, good);
    assert.equal(await save(5), 400);
    assert.equal(await save(" "), 204);
    assert.equal((await league(a)).me.name, null);
});

test("a linked guest brings the name along, and what was hidden stays hidden", async (t) => {
    const { call, login, guest, league } = setup(t);
    await login("a");
    const a = await guest(), b = await login("b");
    await call("PUT", "/profile", a, { emblem: 1, color: 1, name: "Kim" });
    const { code } = await (await call("POST", "/groups", a, { name: 0 })).json();
    await call("POST", "/groups/join", b, { code });
    const other = async () => (await league(b)).groups[0].members.find((m) => !m.me);
    await call("POST", "/groups/hide-name", b, { ref: (await other()).ref });
    assert.equal((await call("POST", "/link", a, { idToken: await idToken("a") })).status, 204);
    assert.equal((await league(a)).me.name, "Kim");
    assert.equal((await other()).name, null);
});
