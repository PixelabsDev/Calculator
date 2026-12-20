import { getGoogleAccessToken } from "./auth.js";
import { checkRateLimit, getClientIp, recordRateLimitHit } from "./rateLimit.js";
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

// Cloudflare can attach URL metadata to console events. Only emit HTTP logs
// for the bare endpoint. Never pass request data or caught errors to console.
function observeFetch(handle) {
  return async (request, env) => {
    const loggable = request.url === new URL(request.url).origin + "/";
    const reportError = (event) => {
      if (loggable) console.error({ event });
    };
    try {
      const response = await handle(request, env, reportError);
      if (loggable) console.log({ event: "feedback.http", status: response.status });
      return response;
    } catch {
      reportError("feedback.unexpected_error");
      throw new Error("Feedback handler failed");
    }
  };
}

// Only the daily cron can request cleanup. One Durable Object per sheet
// serializes the read/delete pair even across Worker isolates and retries.
export class RetentionCoordinator {
  constructor(_state, env, fetchFn = fetch, nowProvider = () => Date.now()) {
    this.env = env;
    this.fetchFn = fetchFn;
    this.nowProvider = nowProvider;
    this.running = null;
  }

  async cleanup() {
    const env = this.env;
    const nowMs = this.nowProvider();
    let stage = "auth";
    try {
      const token = await getGoogleAccessToken(env.GOOGLE_SERVICE_ACCOUNT_JSON, this.fetchFn, nowMs);
      stage = "sheets";
      const result = await purgeExpiredFeedbackRows(env.SPREADSHEET_ID, token, {
        sheetName: env.SHEET_NAME,
        fetchFn: this.fetchFn,
        nowMs,
      });
      console.log({ event: "retention.coordinator_complete", deletedRows: result.deletedRows });
      return result;
    } catch {
      console.error({ event: "retention.coordinator_error", stage });
      throw new Error("Retention coordinator failed");
    }
  }

  async fetch() {
    if (!this.running) {
      this.running = this.cleanup().finally(() => { this.running = null; });
    }
    return Response.json(await this.running);
  }
}

export function createWorkerHandler({ fetchFn = fetch, nowProvider = () => Date.now() } = {}) {
  return {
    fetch: observeFetch(async (request, env, reportError) => {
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
      } catch {
        reportError("feedback.kv_read_error");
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
            message: "Too many feedback submissions. Please try again later.",
            retryAfter: rateState.retryAfterSeconds,
          },
          429,
          { "Retry-After": String(rateState.retryAfterSeconds) }
        );
      }

      if (!env?.GOOGLE_SERVICE_ACCOUNT_JSON || !env?.SPREADSHEET_ID) {
        reportError("feedback.configuration_error");
        return jsonResponse(
          { status: "error", error: "server_misconfigured", message: "Backend secrets are not configured." },
          500
        );
      }

      let stage = "auth";
      try {
        const accessToken = await getGoogleAccessToken(env.GOOGLE_SERVICE_ACCOUNT_JSON, fetchFn, nowMs);
        stage = "sheets";
        const appendResult = await appendFeedbackRow(env.SPREADSHEET_ID, accessToken, validation.data, {
          sheetName: env.SHEET_NAME,
          kv: env.RATE_LIMIT_KV,
          fetchFn,
          now: new Date(nowMs),
        });
        // The Sheet append is committed. A counter failure cannot undo it.
        try {
          await recordRateLimitHit(env.RATE_LIMIT_KV, rateState, nowMs);
        } catch {
          reportError("feedback.kv_write_error");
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
      } catch {
        reportError(stage === "auth" ? "feedback.auth_error" : "feedback.sheets_error");
        return jsonResponse(
          {
            status: "error",
            error: "upstream_error",
            message: "Unable to record feedback at this time. Please use Email or Copy instead.",
          },
          502
        );
      }
    }),

    async scheduled(_event, env, ctx) {
      const task = (async () => {
        console.log({ event: "retention.cron_start" });
        if (!env?.GOOGLE_SERVICE_ACCOUNT_JSON || !env?.SPREADSHEET_ID) {
          console.error({ event: "retention.cron_skipped" });
          return { skipped: true, deletedRows: 0 };
        }
        const coordinator = env.RETENTION_COORDINATOR;
        const target = coordinator.get(coordinator.idFromName(env.SPREADSHEET_ID));
        const response = await target.fetch("https://retention.internal/cleanup");
        if (!response.ok) throw new Error("Retention coordinator failed");
        const result = await response.json();
        console.log({ event: "retention.cron_complete" });
        return result;
      })().catch(() => {
        console.error({ event: "retention.cron_error" });
        throw new Error("Scheduled retention failed");
      });

      if (ctx && typeof ctx.waitUntil === "function") {
        ctx.waitUntil(task);
      }
      return task;
    },
  };
}

export default createWorkerHandler();
