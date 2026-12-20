export const RATE_LIMIT_MAX_REQUESTS = 3;
export const RATE_LIMIT_WINDOW_SECONDS = 600;
const MAX_LOCAL_CACHE_ENTRIES = 1000;

// In-isolate layer absorbs Cloudflare KV read-cache lag across rapid bursts from the same edge POP.
const localRateCache = new Map();

export function clearLocalRateLimitCache() {
  localRateCache.clear();
}

function readActiveWindow(entry, nowMs) {
  if (!entry || typeof entry.count !== "number" || typeof entry.resetAt !== "number" || nowMs >= entry.resetAt) {
    return null;
  }
  return entry;
}

export function getClientIp(request) {
  const cfIp = request.headers.get("CF-Connecting-IP");
  if (cfIp && cfIp.trim()) {
    return cfIp.trim();
  }
  const forwardedFor = request.headers.get("X-Forwarded-For");
  if (forwardedFor && forwardedFor.trim()) {
    return forwardedFor.split(",")[0].trim();
  }
  return "anonymous";
}

async function buildRateLimitKey(ip) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(ip));
  const hex = Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
  return `rl:feedback:${hex}`;
}

export async function checkRateLimit(kv, clientIp, nowMs = Date.now()) {
  if (!kv) {
    throw new Error("Missing RATE_LIMIT_KV namespace binding");
  }
  const key = await buildRateLimitKey(clientIp);
  const kvActive = readActiveWindow(await kv.get(key, "json"), nowMs);
  const localRaw = localRateCache.get(key);
  const localActive = readActiveWindow(localRaw, nowMs);
  if (localRaw && !localActive) {
    localRateCache.delete(key);
  }

  if (!kvActive && !localActive) {
    return {
      allowed: true,
      key,
      currentCount: 0,
      resetAt: nowMs + RATE_LIMIT_WINDOW_SECONDS * 1000,
    };
  }

  const currentCount = Math.max(kvActive?.count ?? 0, localActive?.count ?? 0);
  const resetAt = kvActive && localActive
    ? Math.min(kvActive.resetAt, localActive.resetAt)
    : (kvActive?.resetAt ?? localActive.resetAt);

  if (currentCount >= RATE_LIMIT_MAX_REQUESTS) {
    return {
      allowed: false,
      key,
      currentCount,
      resetAt,
      retryAfterSeconds: Math.max(1, Math.ceil((resetAt - nowMs) / 1000)),
    };
  }

  return {
    allowed: true,
    key,
    currentCount,
    resetAt,
  };
}

export async function recordRateLimitHit(kv, state, nowMs = Date.now()) {
  const nextCount = state.currentCount + 1;
  if (localRateCache.size >= MAX_LOCAL_CACHE_ENTRIES) {
    localRateCache.clear();
  }
  localRateCache.set(state.key, { count: nextCount, resetAt: state.resetAt });

  const remainingSec = Math.ceil((state.resetAt - nowMs) / 1000);
  // Cloudflare KV requires expirationTtl >= 60 seconds
  const expirationTtl = Math.max(60, Math.min(RATE_LIMIT_WINDOW_SECONDS, remainingSec > 0 ? remainingSec : RATE_LIMIT_WINDOW_SECONDS));
  await kv.put(
    state.key,
    JSON.stringify({ count: nextCount, resetAt: state.resetAt }),
    { expirationTtl }
  );
  return nextCount;
}
