const GOOGLE_SHEETS_SCOPE = "https://www.googleapis.com/auth/spreadsheets";
const DEFAULT_TOKEN_URI = "https://oauth2.googleapis.com/token";

let cachedToken = null;

function base64UrlEncodeBytes(bytes) {
  let binary = "";
  const chunkSize = 0x8000;
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunkSize));
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function base64UrlEncodeJson(obj) {
  const encoded = new TextEncoder().encode(JSON.stringify(obj));
  return base64UrlEncodeBytes(encoded);
}

function pemToArrayBuffer(pem) {
  const normalized = String(pem || "").replace(/\\n/g, "\n");
  const stripped = normalized
    .replace(/-----BEGIN [^-]+-----/g, "")
    .replace(/-----END [^-]+-----/g, "")
    .replace(/\s+/g, "");
  if (!stripped) {
    throw new Error("Service account private_key is empty or invalid");
  }
  const binary = atob(stripped);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

export function parseServiceAccount(rawJson) {
  if (!rawJson || typeof rawJson !== "string") {
    throw new Error("Missing GOOGLE_SERVICE_ACCOUNT_JSON secret");
  }
  const parsed = JSON.parse(rawJson);
  if (!parsed || typeof parsed.client_email !== "string" || typeof parsed.private_key !== "string") {
    throw new Error("GOOGLE_SERVICE_ACCOUNT_JSON must contain client_email and private_key");
  }
  return {
    clientEmail: parsed.client_email.trim(),
    privateKey: parsed.private_key,
    tokenUri: typeof parsed.token_uri === "string" && parsed.token_uri.startsWith("https://")
      ? parsed.token_uri
      : DEFAULT_TOKEN_URI,
  };
}

export async function importServiceAccountKey(pem) {
  const keyData = pemToArrayBuffer(pem);
  return crypto.subtle.importKey(
    "pkcs8",
    keyData,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
}

export async function createSignedJwt(serviceAccount, nowSeconds = Math.floor(Date.now() / 1000)) {
  const header = { alg: "RS256", typ: "JWT" };
  const payload = {
    iss: serviceAccount.clientEmail,
    scope: GOOGLE_SHEETS_SCOPE,
    aud: serviceAccount.tokenUri,
    iat: nowSeconds,
    exp: nowSeconds + 3600,
  };
  const signingInput = `${base64UrlEncodeJson(header)}.${base64UrlEncodeJson(payload)}`;
  const key = await importServiceAccountKey(serviceAccount.privateKey);
  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(signingInput)
  );
  return `${signingInput}.${base64UrlEncodeBytes(new Uint8Array(signature))}`;
}

export function clearTokenCache() {
  cachedToken = null;
}

export async function getGoogleAccessToken(rawServiceAccountJson, fetchFn = fetch, nowMs = Date.now()) {
  const sa = parseServiceAccount(rawServiceAccountJson);
  if (
    cachedToken &&
    cachedToken.clientEmail === sa.clientEmail &&
    nowMs < cachedToken.expiresAtMs - 60_000
  ) {
    return cachedToken.accessToken;
  }

  const assertion = await createSignedJwt(sa, Math.floor(nowMs / 1000));
  const formBody = new URLSearchParams({
    grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
    assertion,
  });

  const resp = await fetchFn(sa.tokenUri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: formBody.toString(),
  });

  const data = await resp.json().catch(() => ({}));
  if (!resp.ok || typeof data.access_token !== "string") {
    throw new Error(`OAuth2 token exchange failed (${resp.status}): ${data.error_description || data.error || "unknown error"}`);
  }

  const expiresInSec = Number.isFinite(data.expires_in) ? Number(data.expires_in) : 3600;
  cachedToken = {
    clientEmail: sa.clientEmail,
    accessToken: data.access_token,
    expiresAtMs: nowMs + expiresInSec * 1000,
  };
  return data.access_token;
}
