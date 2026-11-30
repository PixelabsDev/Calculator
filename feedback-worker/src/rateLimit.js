export const RATE_LIMIT_MAX_REQUESTS = 3;
export const RATE_LIMIT_WINDOW_SECONDS = 600;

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
  const existing = await kv.get(key, "json");

  if (!existing || typeof existing.count !== "number" || typeof existing.resetAt !== "number" || nowMs >= existing.resetAt) {
    return {
      allowed: true,
      key,
      currentCount: 0,
      resetAt: nowMs + RATE_LIMIT_WINDOW_SECONDS * 1000,
    };
  }

  if (existing.count >= RATE_LIMIT_MAX_REQUESTS) {
    return {
      allowed: false,
      key,
      currentCount: existing.count,
      resetAt: existing.resetAt,
      retryAfterSeconds: RATE_LIMIT_WINDOW_SECONDS,
    };
  }

  return {
    allowed: true,
    key,
    currentCount: existing.count,
    resetAt: existing.resetAt,
  };
}

export async function recordRateLimitHit(kv, state, nowMs = Date.now()) {
  const nextCount = state.currentCount + 1;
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
