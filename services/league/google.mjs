const KEYS_URL = "https://www.googleapis.com/oauth2/v3/certs";
const ISSUERS = new Set(["accounts.google.com", "https://accounts.google.com"]);
const LEEWAY_SECONDS = 60;
let cached = { keys: [], expires: 0 };

/** The stable Google account id of a valid ID token, or null. Google outages throw. */
export async function googleSubject(token, audiences, now) {
    const parts = token.split(".");
    if (parts.length !== 3) return null;
    let header, claims, signature;
    try {
        header = JSON.parse(new TextDecoder().decode(decode(parts[0])));
        claims = JSON.parse(new TextDecoder().decode(decode(parts[1])));
        signature = decode(parts[2]);
    } catch {
        return null;
    }
    if (header?.alg !== "RS256" || typeof header.kid !== "string") return null;
    const seconds = now / 1000;
    if (
        !ISSUERS.has(claims?.iss) || !audiences.includes(claims.aud) ||
        !(claims.exp > seconds - LEEWAY_SECONDS) || !(claims.iat < seconds + LEEWAY_SECONDS) ||
        typeof claims.sub !== "string" || !claims.sub
    ) return null;

    const jwk = (await googleKeys(now)).find((key) => key.kid === header.kid);
    if (!jwk) return null;
    const algorithm = { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" };
    const key = await crypto.subtle.importKey("jwk", { kty: "RSA", n: jwk.n, e: jwk.e }, algorithm, false, ["verify"]);
    const signed = new TextEncoder().encode(`${parts[0]}.${parts[1]}`);
    return await crypto.subtle.verify(algorithm, key, signature, signed) ? claims.sub : null;
}

async function googleKeys(now) {
    if (now < cached.expires) return cached.keys;
    const response = await fetch(KEYS_URL);
    if (!response.ok) throw new Error("Google keys unavailable");
    const age = Number(/max-age=(\d+)/.exec(response.headers.get("Cache-Control") ?? "")?.[1] ?? 300);
    cached = { keys: (await response.json()).keys, expires: now + age * 1000 };
    return cached.keys;
}

function decode(text) {
    if (!/^[\w-]+$/.test(text)) throw new Error("Not base64url");
    return Uint8Array.from(atob(text.replace(/-/g, "+").replace(/_/g, "/")), (letter) => letter.charCodeAt(0));
}
