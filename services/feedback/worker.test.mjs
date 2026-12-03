import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import worker from "./worker.mjs";

const migration = readFileSync(new URL("./migrations/0001_create_feedback.sql", import.meta.url), "utf8");
const id = "843cf59f-fd2c-45be-83d6-bd2867da5e99";
const url = "https://feedback.example/feedback";
const report = { id, category: "bug", message: "متن نمایش داده نمی‌شود.", appVersion: "1.2.3-dev" };

function inbox(t, allowed = true) {
    const db = new DatabaseSync(":memory:");
    db.exec(migration);
    t.after(() => db.close());
    return {
        env: {
            INBOX: {
                prepare(sql) {
                    const statement = db.prepare(sql);
                    return { bind: (...values) => ({ run: () => statement.run(...values) }) };
                },
            },
            FEEDBACK_RATE_LIMIT: {
                limit({ key }) {
                    assert.equal(key, "192.0.2.1");
                    return { success: allowed };
                },
            },
        },
        db,
        rows: () => db.prepare("SELECT category, message, app_version, email FROM feedback").all(),
    };
}

function submit(env, body) {
    return worker.fetch(new Request(url, {
        method: "POST",
        headers: { "Content-Type": "application/json", "CF-Connecting-IP": "192.0.2.1" },
        body: JSON.stringify(body),
    }), env);
}

test("stores a Persian anonymous report and deduplicates a retry", async (t) => {
    const { env, rows } = inbox(t);
    assert.equal((await submit(env, report)).status, 204);
    assert.equal((await submit(env, report)).status, 204);
    assert.deepEqual(rows().map((row) => ({ ...row })), [
        { category: "bug", message: report.message, app_version: report.appVersion, email: null },
    ]);
});

test("stores a supplied reply address privately", async (t) => {
    const { env, rows } = inbox(t);
    const email = "reader@example.org";
    assert.equal((await submit(env, { ...report, category: "suggestion", email })).status, 204);
    assert.equal(rows()[0].email, email);
    assert.equal((await worker.fetch(new Request(url), env)).status, 405);
});

test("rejects malformed or oversized reports without a database write", async (t) => {
    const { env, rows } = inbox(t);
    for (const body of [
        null, [], { ...report, email: "wrong" }, { ...report, email: 123 },
        { ...report, message: " " }, { ...report, message: "x".repeat(4001) },
        { ...report, category: "invalid" }, { ...report, id: "invalid" },
        { ...report, padding: "x".repeat(33_000) },
    ]) {
        assert.equal((await submit(env, body)).status, 400);
    }
    assert.equal(rows().length, 0);
});

test("rate limits excessive requests before storage", async (t) => {
    const { env, rows } = inbox(t, false);
    const response = await submit(env, report);
    assert.equal(response.status, 429);
    assert.equal(response.headers.get("Retry-After"), "60");
    assert.equal(rows().length, 0);
});

test("does not acknowledge a failed database write", async (t) => {
    const { env, db } = inbox(t);
    db.exec("DROP TABLE feedback");
    await assert.rejects(submit(env, report));
});
