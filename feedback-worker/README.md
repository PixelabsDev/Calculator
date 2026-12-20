# Pixelabs Calculator Feedback Worker

Cloudflare Worker backend replacing Google Apps Script for the in-app feedback dialog.

## Features
- **Zero Heavy Dependencies:** Native Web Crypto (`crypto.subtle`) RS256 JWT signing for Google OAuth2 (`https://www.googleapis.com/auth/spreadsheets`).
- **Anonymous IP Rate Limiting (`RATE_LIMIT_KV`):** Enforces 3 submissions per 10 minutes (`600s` TTL) keyed by hashed `CF-Connecting-IP`.
- **Payload Validation & Sanitization:** Trimmed `description` (`5..1000` chars), validated `contactEmail`, formula-prefix escaping (`USER_ENTERED` safe), CORS support (`OPTIONS`), and `405` on non-`POST` requests.
- **Legacy Sheet Compatibility (`A:J`):** Appends `[Timestamp (ISO), Type, Title, Description, Email, Device, OS Version, App Version, Mode, Locale]` below the last row without altering historical entries.
- **90-Day Auto-Delete Cron (`0 2 * * *`):** Daily scheduled handler removes feedback entries older than 90 days cleanly using `spreadsheets.batchUpdate` (`deleteDimension`), matching legacy `Code.gs` retention behavior.

Only the scheduled job performs retention. Wrangler deploys a SQLite-backed Durable Object for coordinating overlapping jobs per spreadsheet. It stores no feedback. Disable any legacy Apps Script purge trigger on the same sheet before switching. Keep the sheet dedicated to this Worker and avoid manual row reordering during cleanup.

## Setup & Deployment

1. Create the KV namespace and copy its ID into `wrangler.toml`:
   ```bash
   cd feedback-worker
   npx wrangler kv namespace create RATE_LIMIT_KV
   ```
   Replace `REPLACE_WITH_RATE_LIMIT_KV_ID` in `wrangler.toml` with the generated namespace `id`.

2. Upload Cloudflare Secrets (ensure your Google Service Account email has **Editor** permission on the spreadsheet):
   ```bash
   npx wrangler secret put SPREADSHEET_ID
   npx wrangler secret put GOOGLE_SERVICE_ACCOUNT_JSON
   ```
   Optional: if targeting a tab other than the first sheet:
   ```bash
   npx wrangler secret put SHEET_NAME
   ```

3. Run tests and deploy:
   ```bash
   npm test
   npx wrangler deploy
   ```

## Local Verification (`curl`)

```bash
WORKER_URL="https://pixelabs-calculator-feedback.akhileshsingh65804.workers.dev"

# 1. Invalid short description (400)
curl -i -X POST "$WORKER_URL" \
  -H "Content-Type: application/json" \
  -d '{"description":"hi"}'

# 2. Valid submission (200)
curl -i -X POST "$WORKER_URL" \
  -H "Content-Type: application/json" \
  -d '{
    "category":"🐛 Bug Report",
    "title":"Verification Test",
    "description":"Testing Cloudflare Worker Google Sheets append flow.",
    "contactEmail":"tester@example.com",
    "includeDiagnostics":true,
    "diagnostics":{
      "appVersion":"19.9.2 (190902)",
      "os":"Android 15 (API 35)",
      "deviceModel":"Google Pixel 8",
      "locale":"en-US",
      "angleMode":"DEG"
    }
  }'

# 3. Trigger IP rate limit (4th request within 600s -> 429 + Retry-After in remaining seconds)
for i in 1 2 3 4; do
  curl -s -o /dev/null -w "Request $i -> HTTP %{http_code}\n" \
    -X POST "$WORKER_URL" \
    -H "Content-Type: application/json" \
    -d "{\"description\":\"Rate limit test submission #$i\"}"
done
```
