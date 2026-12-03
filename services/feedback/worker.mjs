const maxBodyBytes = 32 * 1024;
const categories = new Set(["bug", "suggestion", "criticism"]);
const uuid = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i;
const emailAddress = /^[^@\s]+@[^@\s.]+(?:\.[^@\s.]+)+$/u;

export default {
    async fetch(request, env) {
        if (new URL(request.url).pathname !== "/feedback") return new Response(null, { status: 404 });
        if (request.method !== "POST") {
            return new Response(null, { status: 405, headers: { Allow: "POST" } });
        }

        const contentType = request.headers.get("Content-Type")?.split(";", 1)[0].trim().toLowerCase();
        if (contentType !== "application/json") return new Response(null, { status: 415 });

        const address = request.headers.get("CF-Connecting-IP") ?? "unknown";
        if (!(await env.FEEDBACK_RATE_LIMIT.limit({ key: address })).success) {
            return new Response(null, { status: 429, headers: { "Retry-After": "60" } });
        }

        let input;
        try {
            input = await readReport(request.body);
        } catch {
            return new Response(null, { status: 400 });
        }
        if (!input || typeof input !== "object" || Array.isArray(input)) {
            return new Response(null, { status: 400 });
        }

        const { id, category, appVersion } = input;
        const message = typeof input.message === "string" ? input.message.trim() : "";
        const email = typeof input.email === "string" ? input.email.trim() : null;
        if (
            typeof id !== "string" || !uuid.test(id) ||
            !categories.has(category) ||
            message.length < 1 || message.length > 4000 ||
            typeof appVersion !== "string" || !/^[a-z0-9][a-z0-9.+-]{0,63}$/i.test(appVersion) ||
            (input.email != null && typeof input.email !== "string") ||
            (email && (email.length > 254 || !emailAddress.test(email)))
        ) {
            return new Response(null, { status: 400 });
        }

        // A retry after a network timeout can reuse the same request ID.
        await env.INBOX.prepare(
            "INSERT INTO feedback (id, category, message, app_version, email) VALUES (?, ?, ?, ?, ?) " +
            "ON CONFLICT(id) DO NOTHING"
        ).bind(id.toLowerCase(), category, message, appVersion, email || null).run();

        return new Response(null, { status: 204 });
    },
};

async function readReport(body) {
    if (!body) return null;
    const reader = body.getReader();
    const decoder = new TextDecoder("utf-8", { fatal: true });
    let text = "";
    let bytes = 0;
    try {
        for (;;) {
            const { done, value } = await reader.read();
            if (done) return JSON.parse(text + decoder.decode());
            bytes += value.byteLength;
            if (bytes > maxBodyBytes) return null;
            text += decoder.decode(value, { stream: true });
        }
    } finally {
        await reader.cancel();
    }
}
