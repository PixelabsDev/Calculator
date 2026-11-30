const SHEETS_API_BASE = "https://sheets.googleapis.com/v4/spreadsheets";
export const RETENTION_DAYS = 90;
const RETENTION_MS = RETENTION_DAYS * 24 * 60 * 60 * 1000;

/**
 * Builds the 10-column row preserving the existing 9-column sheet order (A:I)
 * and appending Locale in Column J:
 * [Timestamp (ISO), Type, Title, Description, Email, Device, OS Version, App Version, Mode, Locale]
 */
export function buildSheetRow(payload, timestampIso) {
  const d = payload.diagnostics || {};
  return [
    timestampIso,
    payload.category || "Feedback",
    payload.title || "User Feedback",
    payload.description || "",
    payload.contactEmail || "",
    d.deviceModel || "N/A",
    d.os || "N/A",
    d.appVersion || "N/A",
    d.angleMode || "N/A",
    d.locale || "N/A",
  ];
}

function escapeSheetTitleForA1(title) {
  const escaped = String(title).replace(/'/g, "''");
  return `'${escaped}'`;
}

export async function resolveTargetSheet(spreadsheetId, accessToken, preferredSheetName, fetchFn = fetch) {
  const url = `${SHEETS_API_BASE}/${encodeURIComponent(spreadsheetId)}?fields=sheets.properties(sheetId,title,index)`;
  const resp = await fetchFn(url, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  const data = await resp.json().catch(() => ({}));
  if (!resp.ok || !Array.isArray(data.sheets) || data.sheets.length === 0) {
    throw new Error(`Failed to fetch spreadsheet metadata (${resp.status}): ${data.error?.message || "unknown error"}`);
  }

  const propertiesList = data.sheets.map((s) => s.properties).filter(Boolean);
  if (preferredSheetName) {
    const matched = propertiesList.find((p) => p.title === preferredSheetName);
    if (!matched) {
      throw new Error(`Sheet tab "${preferredSheetName}" not found in spreadsheet`);
    }
    return { sheetId: matched.sheetId, title: matched.title };
  }

  const sorted = [...propertiesList].sort((a, b) => (a.index ?? 0) - (b.index ?? 0));
  return { sheetId: sorted[0].sheetId, title: sorted[0].title };
}

export async function appendFeedbackRow(spreadsheetId, accessToken, payload, { sheetName, fetchFn = fetch, now = new Date() } = {}) {
  const target = await resolveTargetSheet(spreadsheetId, accessToken, sheetName, fetchFn);
  const timestampIso = now.toISOString();
  const row = buildSheetRow(payload, timestampIso);

  const rangeA1 = `${escapeSheetTitleForA1(target.title)}!A:J`;
  const url =
    `${SHEETS_API_BASE}/${encodeURIComponent(spreadsheetId)}/values/${encodeURIComponent(rangeA1)}:append` +
    `?valueInputOption=USER_ENTERED&insertDataOption=INSERT_ROWS`;

  const resp = await fetchFn(url, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      majorDimension: "ROWS",
      values: [row],
    }),
  });

  const data = await resp.json().catch(() => ({}));
  if (!resp.ok) {
    throw new Error(`Google Sheets append failed (${resp.status}): ${data.error?.message || "unknown error"}`);
  }

  return {
    updatedRange: data.updates?.updatedRange || rangeA1,
    timestamp: timestampIso,
  };
}

export function parseSheetTimestamp(rawValue) {
  if (rawValue === null || rawValue === undefined) return null;
  if (typeof rawValue === "number" && Number.isFinite(rawValue)) {
    // Support Unix ms timestamps if ever stored
    if (rawValue > 1e11) return rawValue;
    // Support Google Sheets serial date numbers (days since 1899-12-30 UTC)
    if (rawValue > 20000) return Math.round((rawValue - 25569) * 86400 * 1000);
    return null;
  }

  const raw = String(rawValue).trim();
  if (!raw) return null;

  const isoDirect = Date.parse(raw);
  if (!Number.isNaN(isoDirect)) {
    return isoDirect;
  }

  // Fallback matching legacy Apps Script ("yyyy-MM-dd HH:mm:ss" -> "yyyy/MM/dd HH:mm:ss")
  const slashFallback = Date.parse(raw.replace(/-/g, "/"));
  return Number.isNaN(slashFallback) ? null : slashFallback;
}

/**
 * Given Column A values starting from Sheet Row 2 (0-based rowIndex = 1),
 * returns coalesced [startIndex, endIndex) intervals ordered from highest index
 * down so batch deleteDimension requests do not shift earlier indices.
 */
export function collectExpiredRowRanges(columnAValues, cutoffMs) {
  if (!Array.isArray(columnAValues) || columnAValues.length === 0) {
    return [];
  }

  const expiredIndices = [];
  for (let i = 0; i < columnAValues.length; i++) {
    const cell = Array.isArray(columnAValues[i]) ? columnAValues[i][0] : columnAValues[i];
    const ts = parseSheetTimestamp(cell);
    if (ts !== null && ts < cutoffMs) {
      expiredIndices.push(i + 1); // +1 skips header row at index 0
    }
  }

  if (expiredIndices.length === 0) {
    return [];
  }

  const ranges = [];
  let start = expiredIndices[0];
  let end = start + 1;
  for (let i = 1; i < expiredIndices.length; i++) {
    const idx = expiredIndices[i];
    if (idx === end) {
      end += 1;
    } else {
      ranges.push({ startIndex: start, endIndex: end });
      start = idx;
      end = idx + 1;
    }
  }
  ranges.push({ startIndex: start, endIndex: end });

  // Descending order ensures each deleteDimension leaves smaller indices intact
  return ranges.reverse();
}

export async function purgeExpiredFeedbackRows(spreadsheetId, accessToken, { sheetName, fetchFn = fetch, nowMs = Date.now() } = {}) {
  const target = await resolveTargetSheet(spreadsheetId, accessToken, sheetName, fetchFn);
  const rangeA1 = `${escapeSheetTitleForA1(target.title)}!A2:A`;
  const readUrl = `${SHEETS_API_BASE}/${encodeURIComponent(spreadsheetId)}/values/${encodeURIComponent(rangeA1)}?valueRenderOption=FORMATTED_VALUE`;

  const readResp = await fetchFn(readUrl, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  const readData = await readResp.json().catch(() => ({}));
  if (!readResp.ok) {
    throw new Error(`Google Sheets read failed (${readResp.status}): ${readData.error?.message || "unknown error"}`);
  }

  const values = Array.isArray(readData.values) ? readData.values : [];
  const cutoffMs = nowMs - RETENTION_MS;
  const deleteRanges = collectExpiredRowRanges(values, cutoffMs);

  if (deleteRanges.length === 0) {
    return { deletedRows: 0, sheetTitle: target.title };
  }

  const requests = deleteRanges.map(({ startIndex, endIndex }) => ({
    deleteDimension: {
      range: {
        sheetId: target.sheetId,
        dimension: "ROWS",
        startIndex,
        endIndex,
      },
    },
  }));

  const batchUrl = `${SHEETS_API_BASE}/${encodeURIComponent(spreadsheetId)}:batchUpdate`;
  const batchResp = await fetchFn(batchUrl, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ requests }),
  });

  const batchData = await batchResp.json().catch(() => ({}));
  if (!batchResp.ok) {
    throw new Error(`Google Sheets cleanup failed (${batchResp.status}): ${batchData.error?.message || "unknown error"}`);
  }

  const deletedRows = deleteRanges.reduce((sum, r) => sum + (r.endIndex - r.startIndex), 0);
  return { deletedRows, sheetTitle: target.title };
}
