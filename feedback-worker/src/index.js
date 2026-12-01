import { getGoogleAccessToken } from "./auth.js";
import { checkRateLimit, getClientIp, recordRateLimitHit, RATE_LIMIT_WINDOW_SECONDS } from "./rateLimit.js";
import { appendFeedbackRow, purgeExpiredFeedbackRows } from "./sheets.js";
import { validateFeedbackPayload } from "./validation.js";

const MAX_BODY_BYTES = 32 * 1024;

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Accept",
  "Access-Control-Max-Age": "86400",
};

function jsonResponse(body, status, extraHeaders = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...CORS_HEADERS,
      ...extraHeaders,
    },
  });
}

export function createWorkerHandler({ fetchFn = fetch, nowProvider = () => Date.now() } = {}) {
  async function runRetentionCleanup(env, { accessToken = null, target = null, nowMs = nowProvider() } = {}) {
    const token = accessToken || (await getGoogleAccessToken(env.GOOGLE_SERVICE_ACCOUNT_JSON, fetchFn, nowMs));
    const result = await purgeExpiredFeedbackRows(env.SPREADSHEET_ID, token, {
      sheetName: env.SHEET_NAME,
      target,
      fetchFn,
      nowMs,
    });
    console.log(`Retention cleanup finished on "${result.sheetTitle}": deleted ${result.deletedRows} rows.`);
    return result;
  }

  return {
    async fetch(request, env, ctx) {
      if (request.method === "OPTIONS") {
        return new Response(null, { status: 204, headers: CORS_HEADERS });
      }

      if (request.method !== "POST") {
        return jsonResponse(
          { status: "error", error: "method_not_allowed", message: "Method not allowed. Use POST." },
          405,
          { Allow: "POST, OPTIONS" }
        );
      }

      let rawText;
      try {
        rawText = await request.text();
      } catch {
        return jsonResponse(
          { status: "error", error: "bad_request", message: "Failed to read request body." },
          400
        );
      }

      if (new TextEncoder().encode(rawText).byteLength > MAX_BODY_BYTES) {
        return jsonResponse(
          { status: "error", error: "payload_too_large", message: "Request payload exceeds 32 KB limit." },
          400
        );
      }

      let rawBody;
      try {
        rawBody = JSON.parse(rawText);
      } catch {
        return jsonResponse(
          { status: "error", error: "invalid_json", message: "Malformed JSON request body." },
          400
        );
      }

      const validation = validateFeedbackPayload(rawBody);
      if (!validation.valid) {
        return jsonResponse(
          { status: "error", error: "validation_error", message: validation.message },
          400
        );
      }

      const nowMs = nowProvider();
      let rateState;
      try {
        const clientIp = getClientIp(request);
        rateState = await checkRateLimit(env?.RATE_LIMIT_KV, clientIp, nowMs);
      } catch (err) {
        console.error("Rate limiter error:", err);
        return jsonResponse(
          { status: "error", error: "server_error", message: "Rate limit store unavailable." },
          500
        );
      }

      if (!rateState.allowed) {
        return jsonResponse(
          {
            status: "error",
            error: "rate_limit_exceeded",
            message: "Too many feedback submissions. Please wait 10 minutes before trying again.",
            retryAfter: RATE_LIMIT_WINDOW_SECONDS,
          },
          429,
          { "Retry-After": String(RATE_LIMIT_WINDOW_SECONDS) }
        );
      }

      if (!env?.GOOGLE_SERVICE_ACCOUNT_JSON || !env?.SPREADSHEET_ID) {
        return jsonResponse(
          { status: "error", error: "server_misconfigured", message: "Backend secrets are not configured." },
          500
        );
      }

      try {
        const accessToken = await getGoogleAccessToken(env.GOOGLE_SERVICE_ACCOUNT_JSON, fetchFn, nowMs);
        const appendResult = await appendFeedbackRow(env.SPREADSHEET_ID, accessToken, validation.data, {
          sheetName: env.SHEET_NAME,
          kv: env.RATE_LIMIT_KV,
          fetchFn,
          now: new Date(nowMs),
        });
        await recordRateLimitHit(env.RATE_LIMIT_KV, rateState, nowMs);

        // Also purge >90-day rows asynchronously on submission without adding latency to 200 OK
        if (ctx && typeof ctx.waitUntil === "function") {
          ctx.waitUntil(
            runRetentionCleanup(env, {
              accessToken,
              target: appendResult.target,
              nowMs,
            }).catch((cleanupErr) => {
              console.error("Background retention cleanup error:", cleanupErr?.message || cleanupErr);
            })
          );
        }

        return jsonResponse(
          {
            status: "success",
            message: "Feedback recorded successfully",
            updatedRange: appendResult.updatedRange,
            updatedRows: appendResult.updatedRows,
            updatedColumns: appendResult.updatedColumns,
            localeHeader: appendResult.localeHeaderStatus,
            sheetFormat: appendResult.sheetFormatStatus,
            timestamp: appendResult.timestamp,
          },
          200
        );
      } catch (err) {
        console.error("Google Sheets sync error:", err?.message || err);
        return jsonResponse(
          {
            status: "error",
            error: "upstream_error",
            message: "Unable to record feedback at this time. Please use Email or Copy instead.",
          },
          502
        );
      }
    },

    async scheduled(_event, env, ctx) {
      const task = (async () => {
        if (!env?.GOOGLE_SERVICE_ACCOUNT_JSON || !env?.SPREADSHEET_ID) {
          console.warn("Skipping scheduled feedback retention cleanup: secrets are not configured.");
          return { skipped: true, deletedRows: 0 };
        }
        return runRetentionCleanup(env, { nowMs: nowProvider() });
      })();

      if (ctx && typeof ctx.waitUntil === "function") {
        ctx.waitUntil(task);
      }
      return task;
    },
  };
}

export default createWorkerHandler();
