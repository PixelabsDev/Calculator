import test from "node:test";
import assert from "node:assert/strict";

import { clearTokenCache, createSignedJwt } from "../src/auth.js";
import { validateFeedbackPayload } from "../src/validation.js";
import { RetentionCoordinator, createWorkerHandler } from "../src/index.js";
import { clearLocalRateLimitCache } from "../src/rateLimit.js";
import {
  buildSheetRow,
  clearHeaderCache,
  collectExpiredRowRanges,
  normalizeSpreadsheetId,
  parseSheetTimestamp,
} from "../src/sheets.js";

function createMemoryKv() {
  const store = new Map();
  return {
    store,
    async get(key, type) {
      const entry = store.get(key);
      if (!entry) return null;
      return type === "json" ? JSON.parse(entry.value) : entry.value;
    },
    async put(key, value, options = {}) {
      store.set(key, { value, options });
    },
  };
}

async function generateEphemeralServiceAccount() {
  const keyPair = await crypto.subtle.generateKey(
    {
      name: "RSASSA-PKCS1-v1_5",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256",
    },
    true,
    ["sign", "verify"]
  );
  const pkcs8 = new Uint8Array(await crypto.subtle.exportKey("pkcs8", keyPair.privateKey));
  const b64 = Buffer.from(pkcs8).toString("base64").match(/.{1,64}/g).join("\n");
  const pem = `-----BEGIN PRIVATE KEY-----\n${b64}\n-----END PRIVATE KEY-----`;
  return {
    publicKey: keyPair.publicKey,
    serviceAccountJson: JSON.stringify({
      client_email: "feedback-bot@example.iam.gserviceaccount.com",
      private_key: pem,
      token_uri: "https://oauth2.googleapis.com/token",
    }),
  };
}

function decodeBase64UrlToBuffer(segment) {
  const padded = segment.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (segment.length % 4)) % 4);
  return Buffer.from(padded, "base64");
}

test("Web Crypto RS256 JWT signs claims verifiable with RSA public key", async () => {
  const { publicKey, serviceAccountJson } = await generateEphemeralServiceAccount();
  const sa = JSON.parse(serviceAccountJson);
  const nowSec = 1_760_000_000;

  const jwt = await createSignedJwt(
    { clientEmail: sa.client_email, privateKey: sa.private_key, tokenUri: sa.token_uri },
    nowSec
  );

  const [headerB64, payloadB64, sigB64] = jwt.split(".");
  assert.ok(headerB64 && payloadB64 && sigB64);

  const header = JSON.parse(decodeBase64UrlToBuffer(headerB64).toString("utf8"));
  const payload = JSON.parse(decodeBase64UrlToBuffer(payloadB64).toString("utf8"));
  assert.deepEqual(header, { alg: "RS256", typ: "JWT" });
  assert.equal(payload.iss, sa.client_email);
  assert.equal(payload.scope, "https://www.googleapis.com/auth/spreadsheets");
  assert.equal(payload.iat, nowSec);
  assert.equal(payload.exp, nowSec + 3600);

  const verified = await crypto.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    publicKey,
    decodeBase64UrlToBuffer(sigB64),
    new TextEncoder().encode(`${headerB64}.${payloadB64}`)
  );
  assert.equal(verified, true);
});

test("Worker handles OPTIONS CORS, 405 methods, 400 validation, and 429 IP rate limiting", async () => {
  clearTokenCache();
  clearHeaderCache();
  clearLocalRateLimitCache();
  const { serviceAccountJson } = await generateEphemeralServiceAccount();
  const kv = createMemoryKv();
  const appendedPayloads = [];
  const headerWrites = [];
  const formatBatchUpdates = [];
  let nowMs = Date.UTC(2026, 10, 30, 10, 0, 0);

  const mockFetch = async (url, init = {}) => {
    if (url.startsWith("https://oauth2.googleapis.com/token")) {
      return new Response(JSON.stringify({ access_token: "ya29.test-token", expires_in: 3600 }), { status: 200 });
    }
    if (url.includes("?fields=sheets.properties")) {
      return new Response(JSON.stringify({
        sheets: [{ properties: { sheetId: 0, title: "Feedback", index: 0 } }],
      }), { status: 200 });
    }
    if (url.includes("?fields=sheets(properties(")) {
      return new Response(JSON.stringify({
        sheets: [{
          properties: { sheetId: 0, title: "Feedback", index: 0, gridProperties: { rowCount: 1000, columnCount: 26 } },
          bandedRanges: [{ bandedRangeId: 11 }],
          conditionalFormats: [{}, {}],
        }],
      }), { status: 200 });
    }
    if (url.endsWith(":batchUpdate")) {
      formatBatchUpdates.push(JSON.parse(init.body));
      return new Response(JSON.stringify({ replies: [] }), { status: 200 });
    }
    if (url.includes("A1%3AJ1") && (!init.method || init.method === "GET")) {
      return new Response(JSON.stringify({
        values: [["Timestamp", "Type", "Title", "Description", "Email", "Device", "OS Version", "App Version", "Mode"]],
      }), { status: 200 });
    }
    if (url.includes("J1") && init.method === "PUT") {
      headerWrites.push(JSON.parse(init.body));
      return new Response(JSON.stringify({ updatedRange: "'Feedback'!J1" }), { status: 200 });
    }
    if (url.includes(":append")) {
      appendedPayloads.push(JSON.parse(init.body));
      return new Response(JSON.stringify({
        updates: { updatedRange: "'Feedback'!A42:J42", updatedRows: 1, updatedColumns: 10 },
      }), { status: 200 });
    }
    throw new Error(`Unexpected fetch URL: ${url}`);
  };

  const handler = createWorkerHandler({ fetchFn: mockFetch, nowProvider: () => nowMs });
  const env = {
    RATE_LIMIT_KV: kv,
    GOOGLE_SERVICE_ACCOUNT_JSON: serviceAccountJson,
    SPREADSHEET_ID: "sheet-id-123",
  };

  // 1. OPTIONS CORS preflight
  const optRes = await handler.fetch(new Request("https://worker.dev", { method: "OPTIONS" }), env);
  assert.equal(optRes.status, 204);
  assert.equal(optRes.headers.get("Access-Control-Allow-Origin"), "*");

  // 2. GET rejected with 405
  const getRes = await handler.fetch(new Request("https://worker.dev", { method: "GET" }), env);
  assert.equal(getRes.status, 405);

  // 3. Description < 5 trimmed chars -> 400
  const shortRes = await handler.fetch(
    new Request("https://worker.dev", {
      method: "POST",
      headers: { "CF-Connecting-IP": "198.51.100.7", "Content-Type": "application/json" },
      body: JSON.stringify({ description: "  hi  " }),
    }),
    env
  );
  assert.equal(shortRes.status, 400);

  // 4. Description > 1000 chars -> 400
  const longRes = await handler.fetch(
    new Request("https://worker.dev", {
      method: "POST",
      headers: { "CF-Connecting-IP": "198.51.100.7", "Content-Type": "application/json" },
      body: JSON.stringify({ description: "a".repeat(1001) }),
    }),
    env
  );
  assert.equal(longRes.status, 400);

  // 5. Invalid contactEmail -> 400
  const badEmailRes = await handler.fetch(
    new Request("https://worker.dev", {
      method: "POST",
      headers: { "CF-Connecting-IP": "198.51.100.7", "Content-Type": "application/json" },
      body: JSON.stringify({ description: "Valid message", contactEmail: "not-an-email" }),
    }),
    env
  );
  assert.equal(badEmailRes.status, 400);

  // Validation failures above must not have consumed rate limit slots
  assert.equal(appendedPayloads.length, 0);

  // 6. Three valid submissions from same IP -> 200; 4th -> 429 with Retry-After: 600
  for (let i = 1; i <= 3; i++) {
    const okRes = await handler.fetch(
      new Request("https://worker.dev", {
        method: "POST",
        headers: { "CF-Connecting-IP": "198.51.100.7", "Content-Type": "application/json" },
        body: JSON.stringify({
          category: "🐛 Bug Report",
          title: "German paste",
          description: i === 1 ? "=1/0 fails on German locale" : `Feedback message #${i}`,
          contactEmail: "tester@example.com",
          includeDiagnostics: true,
          diagnostics: {
            appVersion: "19.9.2 (190902)",
            os: "Android 15 (API 35)",
            deviceModel: "Google Pixel 8",
            locale: "de-DE",
            angleMode: "DEG",
          },
        }),
      }),
      env
    );
    assert.equal(okRes.status, 200);
    const body = await okRes.json();
    assert.equal(body.status, "success");
  }

  // Verify J1 header and 10-column Sheet formatting batchUpdate ran once (cached in KV afterwards)
  assert.equal(headerWrites.length, 1);
  assert.deepEqual(headerWrites[0].values, [["Locale"]]);
  assert.equal(formatBatchUpdates.length, 1);
  const fmtReqs = formatBatchUpdates[0].requests;
  const bandingReq = fmtReqs.find((r) => r.addBanding);
  assert.equal(bandingReq.addBanding.bandedRange.range.endColumnIndex, 10);
  assert.equal(bandingReq.addBanding.bandedRange.range.endRowIndex, 1000);
  const filterReq = fmtReqs.find((r) => r.setBasicFilter);
  assert.equal(filterReq.setBasicFilter.filter.range.endColumnIndex, 10);
  assert.equal(filterReq.setBasicFilter.filter.range.endRowIndex, 1000);
  assert.equal(fmtReqs.filter((r) => r.addConditionalFormatRule).length, 4);
  assert.equal(await kv.get("meta:sheet-format-v2"), "1");
  assert.deepEqual(appendedPayloads[0].values[0], [
    "2026-11-30T10:00:00.000Z",
    "🐛 Bug Report",
    "German paste",
    "'=1/0 fails on German locale",
    "tester@example.com",
    "Google Pixel 8",
    "Android 15 (API 35)",
    "19.9.2 (190902)",
    "DEG",
    "de-DE",
  ]);

  const rateLimitedRes = await handler.fetch(
    new Request("https://worker.dev", {
      method: "POST",
      headers: { "CF-Connecting-IP": "198.51.100.7", "Content-Type": "application/json" },
      body: JSON.stringify({ description: "Fourth rapid attempt" }),
    }),
    env
  );
  assert.equal(rateLimitedRes.status, 429);
  assert.equal(rateLimitedRes.headers.get("Retry-After"), "600");

  // 7. Different IP still succeeds
  const otherIpRes = await handler.fetch(
    new Request("https://worker.dev", {
      method: "POST",
      headers: { "CF-Connecting-IP": "203.0.113.99", "Content-Type": "application/json" },
      body: JSON.stringify({ description: "Other user feedback" }),
    }),
    env
  );
  assert.equal(otherIpRes.status, 200);

  // 8. After 601 seconds, original IP is allowed again
  nowMs += 601_000;
  const resetRes = await handler.fetch(
    new Request("https://worker.dev", {
      method: "POST",
      headers: { "CF-Connecting-IP": "198.51.100.7", "Content-Type": "application/json" },
      body: JSON.stringify({ description: "After cooldown window" }),
    }),
    env
  );
  assert.equal(resetRes.status, 200);

  // 9. Isolate rate cache enforces 429 on 4th rapid request even if KV get lags behind
  clearLocalRateLimitCache();
  const laggingKv = {
    async get() {
      return { count: 1, resetAt: nowMs + 600_000 };
    },
    async put() {},
  };
  const lagEnv = { ...env, RATE_LIMIT_KV: laggingKv };
  for (let i = 1; i <= 2; i++) {
    const r = await handler.fetch(
      new Request("https://worker.dev", {
        method: "POST",
        headers: { "CF-Connecting-IP": "198.51.100.55", "Content-Type": "application/json" },
        body: JSON.stringify({ description: `Lag cache burst #${i}` }),
      }),
      lagEnv
    );
    assert.equal(r.status, 200);
  }
  const lagBlocked = await handler.fetch(
    new Request("https://worker.dev", {
      method: "POST",
      headers: { "CF-Connecting-IP": "198.51.100.55", "Content-Type": "application/json" },
      body: JSON.stringify({ description: "Lag cache burst #3 should 429" }),
    }),
    lagEnv
  );
  assert.equal(lagBlocked.status, 429);
});

test("Scheduled 90-day retention cleanup coalesces expired row ranges in reverse order", async (t) => {
  const logs = [];
  t.mock.method(console, "log", (...args) => logs.push(args));
  clearTokenCache();
  const { serviceAccountJson } = await generateEphemeralServiceAccount();
  const nowMs = Date.UTC(2026, 10, 30, 2, 0, 0); // 2026-11-30T02:00:00Z
  let batchUpdateBody = null;
  let deleteCount = 0;

  const mockFetch = async (url, init = {}) => {
    if (url.startsWith("https://oauth2.googleapis.com/token")) {
      return new Response(JSON.stringify({ access_token: "ya29.cron-token", expires_in: 3600 }), { status: 200 });
    }
    if (url.includes("?fields=sheets.properties")) {
      return new Response(JSON.stringify({
        sheets: [{ properties: { sheetId: 77, title: "Feedback", index: 0 } }],
      }), { status: 200 });
    }
    if (url.includes("/values/")) {
      // Rows starting at sheet row 2 (index 1..6)
      return new Response(JSON.stringify({
        values: [
          ["2026-08-15T12:00:00.000Z"], // idx 1 -> >90d -> DELETE
          ["2026-08-20 08:30:00"],      // idx 2 -> legacy format >90d -> DELETE
          ["2026-11-01T10:00:00.000Z"], // idx 3 -> recent -> KEEP
          ["2026-07-01T00:00:00.000Z"], // idx 4 -> >90d -> DELETE
          ["invalid-date"],             // idx 5 -> unparseable -> KEEP
          ["2026-11-29T18:00:00.000Z"], // idx 6 -> recent -> KEEP
        ],
      }), { status: 200 });
    }
    if (url.endsWith(":batchUpdate")) {
      deleteCount++;
      batchUpdateBody = JSON.parse(init.body);
      return new Response(JSON.stringify({ replies: [] }), { status: 200 });
    }
    throw new Error(`Unexpected fetch URL: ${url}`);
  };

  const handler = createWorkerHandler({ fetchFn: mockFetch, nowProvider: () => nowMs });
  const env = { GOOGLE_SERVICE_ACCOUNT_JSON: serviceAccountJson, SPREADSHEET_ID: "sheet-id-123" };
  const coordinator = new RetentionCoordinator(null, env, mockFetch, () => nowMs);
  env.RETENTION_COORDINATOR = { idFromName: id => id, get: () => coordinator };
  const [result, concurrent] = await Promise.all([handler.scheduled({}, env), handler.scheduled({}, env)]);
  assert.deepEqual(result, concurrent);
  assert.equal(deleteCount, 1);
  assert.equal(result.deletedRows, 3);
  assert.deepEqual(logs, [
    [{ event: "retention.cron_start" }],
    [{ event: "retention.cron_start" }],
    [{ event: "retention.coordinator_complete", deletedRows: 3 }],
    [{ event: "retention.cron_complete" }],
    [{ event: "retention.cron_complete" }],
  ]);
  assert.deepEqual(batchUpdateBody.requests, [
    { deleteDimension: { range: { sheetId: 77, dimension: "ROWS", startIndex: 4, endIndex: 5 } } },
    { deleteDimension: { range: { sheetId: 77, dimension: "ROWS", startIndex: 1, endIndex: 3 } } },
  ]);

  // Helper smoke check
  assert.equal(buildSheetRow({ description: "hello" }, "2026-11-30T00:00:00Z").length, 10);
  assert.ok(parseSheetTimestamp("2026-08-20 08:30:00") !== null);
  assert.deepEqual(collectExpiredRowRanges([], nowMs), []);
  assert.equal(
    normalizeSpreadsheetId('  "https://docs.google.com/spreadsheets/d/abc123_XYZ-9/edit#gid=0" \n'),
    "abc123_XYZ-9"
  );
  assert.equal(normalizeSpreadsheetId("  plainSheetId_42  \n"), "plainSheetId_42");
});

test("Saved feedback survives KV failure and POST never runs retention", async () => {
  clearTokenCache();
  clearHeaderCache();
  clearLocalRateLimitCache();
  const { serviceAccountJson } = await generateEphemeralServiceAccount();
  const kv = createMemoryKv();
  await kv.put("meta:sheet-format-v2", "1");

  const nowMs = Date.UTC(2026, 10, 30, 18, 0, 0);
  let sheetMetaCalls = 0;
  let appends = 0;
  kv.put = async () => { throw new Error("Counter write failed"); };

  const mockFetch = async (url, init = {}) => {
    if (url.startsWith("https://oauth2.googleapis.com/token")) {
      return new Response(JSON.stringify({ access_token: "ya29.bg-token", expires_in: 3600 }), { status: 200 });
    }
    if (url.includes("?fields=sheets.properties")) {
      sheetMetaCalls += 1;
      return new Response(JSON.stringify({
        sheets: [{ properties: { sheetId: 55, title: "Feedback", index: 0 } }],
      }), { status: 200 });
    }
    if (url.includes("A1%3AJ1") && (!init.method || init.method === "GET")) {
      return new Response(JSON.stringify({
        values: [["Timestamp", "Type", "Title", "Description", "Email", "Device", "OS Version", "App Version", "Mode", "Locale"]],
      }), { status: 200 });
    }
    if (url.includes(":append")) {
      appends++;
      return new Response(JSON.stringify({
        updates: { updatedRange: "'Feedback'!A10:J10", updatedRows: 1, updatedColumns: 10 },
      }), { status: 200 });
    }
    throw new Error(`Unexpected fetch URL: ${url}`);
  };

  const handler = createWorkerHandler({ fetchFn: mockFetch, nowProvider: () => nowMs });
  const env = {
    RATE_LIMIT_KV: kv,
    GOOGLE_SERVICE_ACCOUNT_JSON: serviceAccountJson,
    SPREADSHEET_ID: "sheet-id-123",
  };

  const bgPromises = [];
  const ctx = { waitUntil(p) { bgPromises.push(p); } };

  const res1 = await handler.fetch(
    new Request("https://worker.dev", {
      method: "POST",
      headers: { "CF-Connecting-IP": "198.51.100.88", "Content-Type": "application/json" },
      body: JSON.stringify({ description: "Verify background purge" }),
    }),
    env,
    ctx
  );
  assert.equal(res1.status, 200);
  assert.equal(bgPromises.length, 0);
  assert.equal(sheetMetaCalls, 1);
  assert.equal(appends, 1);
});

test("Diagnostics require affirmative consent", () => {
  for (const flag of [false, undefined, "true"]) {
    const result = validateFeedbackPayload({
      description: "A report", diagnostics: { appVersion: "secret", deviceModel: "phone" },
      includeDiagnostics: flag,
    });
    assert.equal(result.data.diagnostics.appVersion, "N/A");
    assert.equal(result.data.diagnostics.deviceModel, "N/A (Omitted by user)");
  }
});

test("HTTP and retention failures expose only fixed events and safe status fields", async (t) => {
  clearTokenCache();
  clearLocalRateLimitCache();
  const logs = [];
  for (const method of ["log", "warn", "error"]) {
    t.mock.method(console, method, (...args) => logs.push(args));
  }
  const { serviceAccountJson } = await generateEphemeralServiceAccount();
  const env = {
    GOOGLE_SERVICE_ACCOUNT_JSON: serviceAccountJson,
    SPREADSHEET_ID: "private-sheet",
    RATE_LIMIT_KV: createMemoryKv(),
  };
  const fetchFn = async url => url.startsWith("https://oauth2.googleapis.com/")
    ? Response.json({ access_token: "mock-only", expires_in: 3600 })
    : Response.json({ error: { message: "private upstream details" } }, { status: 403 });
  const handler = createWorkerHandler({ fetchFn });
  const coordinator = new RetentionCoordinator(null, env, fetchFn);
  env.RETENTION_COORDINATOR = { idFromName: id => id, get: () => coordinator };
  const request = () => new Request("https://worker.dev/", {
    method: "POST",
    headers: { "CF-Connecting-IP": "192.0.2.1" },
    body: JSON.stringify({ description: "private details", contactEmail: "test@example.org" }),
  });
  assert.equal((await handler.fetch(request(), env)).status, 502);
  await assert.rejects(handler.scheduled({}, env), { message: "Scheduled retention failed" });
  env.RATE_LIMIT_KV.get = async () => { throw new Error("private KV details"); };
  assert.equal((await handler.fetch(request(), env)).status, 500);
  for (const path of ["/private", "/?key=private"]) {
    assert.equal((await handler.fetch(new Request("https://worker.dev" + path), env)).status, 405);
  }
  assert.deepEqual(logs, [
    [{ event: "feedback.sheets_error" }],
    [{ event: "feedback.http", status: 502 }],
    [{ event: "retention.cron_start" }],
    [{ event: "retention.coordinator_error", stage: "sheets" }],
    [{ event: "retention.cron_error" }],
    [{ event: "feedback.kv_read_error" }],
    [{ event: "feedback.http", status: 500 }],
  ]);
  clearTokenCache();
});
