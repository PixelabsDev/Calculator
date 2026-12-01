const SHEETS_API_BASE = "https://sheets.googleapis.com/v4/spreadsheets";
export const RETENTION_DAYS = 90;
const RETENTION_MS = RETENTION_DAYS * 24 * 60 * 60 * 1000;
const BASE_HEADERS = [
  "Timestamp",
  "Type",
  "Title",
  "Description",
  "Email",
  "Device",
  "OS Version",
  "App Version",
  "Mode",
  "Locale",
];

let verifiedHeaderSheetKey = null;
let verifiedFormatSheetKey = null;

export function clearHeaderCache() {
  verifiedHeaderSheetKey = null;
  verifiedFormatSheetKey = null;
}

const SHEET_FORMAT_KV_KEY = "meta:sheet-format-v2";
const COLUMN_WIDTHS_PX = [190, 145, 200, 320, 200, 165, 165, 135, 95, 110];

function rgb(hex) {
  const clean = hex.replace("#", "");
  return {
    red: parseInt(clean.slice(0, 2), 16) / 255,
    green: parseInt(clean.slice(2, 4), 16) / 255,
    blue: parseInt(clean.slice(4, 6), 16) / 255,
  };
}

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

export function normalizeSpreadsheetId(rawId) {
  let cleaned = String(rawId || "").trim();
  let start = 0;
  let end = cleaned.length;
  while (start < end && (cleaned[start] === '"' || cleaned[start] === "'")) {
    start++;
  }
  while (end > start && (cleaned[end - 1] === '"' || cleaned[end - 1] === "'")) {
    end--;
  }
  cleaned = cleaned.slice(start, end).trim();
  const marker = "/spreadsheets/d/";
  const idx = cleaned.indexOf(marker);
  if (idx !== -1) {
    const rest = cleaned.slice(idx + marker.length);
    let stopIdx = 0;
    while (stopIdx < rest.length && rest[stopIdx] !== "/" && rest[stopIdx] !== "?" && rest[stopIdx] !== "#") {
      stopIdx++;
    }
    return rest.slice(0, stopIdx);
  }
  return cleaned;
}

export async function resolveTargetSheet(spreadsheetId, accessToken, preferredSheetName, fetchFn = fetch) {
  const cleanId = normalizeSpreadsheetId(spreadsheetId);
  const url = `${SHEETS_API_BASE}/${encodeURIComponent(cleanId)}?fields=sheets.properties(sheetId,title,index)`;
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

export async function ensureLocaleHeader(spreadsheetId, accessToken, target, fetchFn = fetch) {
  const cleanId = normalizeSpreadsheetId(spreadsheetId);
  const cacheKey = `${cleanId}:${target.sheetId}`;
  if (verifiedHeaderSheetKey === cacheKey) {
    return { status: "cached" };
  }

  const headerRangeA1 = `${escapeSheetTitleForA1(target.title)}!A1:J1`;
  const getUrl = `${SHEETS_API_BASE}/${encodeURIComponent(cleanId)}/values/${encodeURIComponent(headerRangeA1)}`;
  const getResp = await fetchFn(getUrl, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  const getData = await getResp.json().catch(() => ({}));
  if (!getResp.ok) {
    throw new Error(`Google Sheets header check failed (${getResp.status}): ${getData.error?.message || "unknown error"}`);
  }

  const row1 = Array.isArray(getData.values) && Array.isArray(getData.values[0]) ? getData.values[0] : [];
  const colJ = row1[9] !== undefined ? String(row1[9]).trim() : "";

  if (row1.length === 0) {
    const fullHeaderA1 = `${escapeSheetTitleForA1(target.title)}!A1:J1`;
    const putUrl = `${SHEETS_API_BASE}/${encodeURIComponent(cleanId)}/values/${encodeURIComponent(fullHeaderA1)}?valueInputOption=USER_ENTERED`;
    const putResp = await fetchFn(putUrl, {
      method: "PUT",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        range: fullHeaderA1,
        majorDimension: "ROWS",
        values: [BASE_HEADERS],
      }),
    });
    const putData = await putResp.json().catch(() => ({}));
    if (!putResp.ok) {
      throw new Error(`Google Sheets A1:J1 header write failed (${putResp.status}): ${putData.error?.message || "unknown error"}`);
    }
    verifiedHeaderSheetKey = cacheKey;
    return { status: "initialized" };
  }

  if (!colJ) {
    // Write strictly to J1 so existing headers A1:I1 and all formatting stay untouched
    const j1RangeA1 = `${escapeSheetTitleForA1(target.title)}!J1`;
    const putUrl = `${SHEETS_API_BASE}/${encodeURIComponent(cleanId)}/values/${encodeURIComponent(j1RangeA1)}?valueInputOption=USER_ENTERED`;
    const putResp = await fetchFn(putUrl, {
      method: "PUT",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        range: j1RangeA1,
        majorDimension: "ROWS",
        values: [["Locale"]],
      }),
    });
    const putData = await putResp.json().catch(() => ({}));
    if (!putResp.ok) {
      throw new Error(`Google Sheets J1 header write failed (${putResp.status}): ${putData.error?.message || "unknown error"}`);
    }
    verifiedHeaderSheetKey = cacheKey;
    return { status: "added" };
  }

  verifiedHeaderSheetKey = cacheKey;
  return { status: "present" };
}

export async function formatFeedbackSheet(spreadsheetId, accessToken, target, fetchFn = fetch) {
  const cleanId = normalizeSpreadsheetId(spreadsheetId);
  const metaUrl =
    `${SHEETS_API_BASE}/${encodeURIComponent(cleanId)}` +
    `?fields=sheets(properties(sheetId,title,index,gridProperties(rowCount,columnCount)),bandedRanges(bandedRangeId),conditionalFormats)`;

  const metaResp = await fetchFn(metaUrl, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  const metaData = await metaResp.json().catch(() => ({}));
  if (!metaResp.ok || !Array.isArray(metaData.sheets)) {
    throw new Error(`Google Sheets format metadata failed (${metaResp.status}): ${metaData.error?.message || "unknown error"}`);
  }

  const sheetEntry = metaData.sheets.find((s) => s.properties?.sheetId === target.sheetId) || metaData.sheets[0];
  const rowCount = Math.max(sheetEntry?.properties?.gridProperties?.rowCount ?? 1000, 30);
  const colCount = sheetEntry?.properties?.gridProperties?.columnCount ?? 26;
  const existingBandings = Array.isArray(sheetEntry?.bandedRanges) ? sheetEntry.bandedRanges : [];
  const existingCondCount = Array.isArray(sheetEntry?.conditionalFormats) ? sheetEntry.conditionalFormats.length : 0;

  const requests = [];

  if (colCount < BASE_HEADERS.length) {
    requests.push({
      appendDimension: {
        sheetId: target.sheetId,
        dimension: "COLUMNS",
        length: BASE_HEADERS.length - colCount,
      },
    });
  }

  // Freeze header row 1
  requests.push({
    updateSheetProperties: {
      properties: {
        sheetId: target.sheetId,
        gridProperties: { frozenRowCount: 1 },
      },
      fields: "gridProperties.frozenRowCount",
    },
  });

  // Header row height 38px
  requests.push({
    updateDimensionProperties: {
      range: {
        sheetId: target.sheetId,
        dimension: "ROWS",
        startIndex: 0,
        endIndex: 1,
      },
      properties: { pixelSize: 38 },
      fields: "pixelSize",
    },
  });

  // Remove old narrower banded ranges (e.g. legacy 9-col A:I or 30-row cap) before adding unified A:J banding
  for (const band of existingBandings) {
    if (typeof band?.bandedRangeId === "number") {
      requests.push({ deleteBanding: { bandedRangeId: band.bandedRangeId } });
    }
  }

  // Clear manual data-cell background overrides and enforce WRAP + MIDDLE + Roboto across A2:J<rowCount>
  if (rowCount > 1) {
    requests.push({
      repeatCell: {
        range: {
          sheetId: target.sheetId,
          startRowIndex: 1,
          endRowIndex: rowCount,
          startColumnIndex: 0,
          endColumnIndex: BASE_HEADERS.length,
        },
        cell: {
          userEnteredFormat: {
            wrapStrategy: "WRAP",
            verticalAlignment: "MIDDLE",
            textFormat: {
              fontFamily: "Roboto",
              fontSize: 10,
            },
          },
        },
        fields: "userEnteredFormat(backgroundColor,wrapStrategy,verticalAlignment,textFormat.fontFamily,textFormat.fontSize)",
      },
    });
  }

  // Apply unified alternating row banding across A1:J<rowCount>
  requests.push({
    addBanding: {
      bandedRange: {
        range: {
          sheetId: target.sheetId,
          startRowIndex: 0,
          endRowIndex: rowCount,
          startColumnIndex: 0,
          endColumnIndex: BASE_HEADERS.length,
        },
        rowProperties: {
          headerColor: rgb("#25183E"),
          firstBandColor: rgb("#FFFFFF"),
          secondBandColor: rgb("#F6F3FA"),
        },
      },
    },
  });

  // Style header row A1:J1 uniformly (#25183E, bold white centered Roboto)
  requests.push({
    repeatCell: {
      range: {
        sheetId: target.sheetId,
        startRowIndex: 0,
        endRowIndex: 1,
        startColumnIndex: 0,
        endColumnIndex: BASE_HEADERS.length,
      },
      cell: {
        userEnteredFormat: {
          backgroundColor: rgb("#25183E"),
          horizontalAlignment: "CENTER",
          verticalAlignment: "MIDDLE",
          wrapStrategy: "WRAP",
          textFormat: {
            foregroundColor: rgb("#FFFFFF"),
            fontFamily: "Roboto",
            fontSize: 10,
            bold: true,
          },
        },
      },
      fields: "userEnteredFormat(backgroundColor,textFormat,horizontalAlignment,verticalAlignment,wrapStrategy)",
    },
  });

  // Set generous uniform column widths across A:J
  COLUMN_WIDTHS_PX.forEach((pixelSize, colIdx) => {
    requests.push({
      updateDimensionProperties: {
        range: {
          sheetId: target.sheetId,
          dimension: "COLUMNS",
          startIndex: colIdx,
          endIndex: colIdx + 1,
        },
        properties: { pixelSize },
        fields: "pixelSize",
      },
    });
  });

  // Expand filter boundary across all 10 columns A:J
  requests.push({
    setBasicFilter: {
      filter: {
        range: {
          sheetId: target.sheetId,
          startRowIndex: 0,
          endRowIndex: rowCount,
          startColumnIndex: 0,
          endColumnIndex: BASE_HEADERS.length,
        },
      },
    },
  });

  // Rebuild Column B status badge conditional formatting across B2:B<rowCount>
  for (let i = existingCondCount - 1; i >= 0; i--) {
    requests.push({
      deleteConditionalFormatRule: {
        sheetId: target.sheetId,
        index: i,
      },
    });
  }

  const badgeSpecs = [
    ["Bug Report", "#FFEBEE", "#C62828"],
    ["Suggestion", "#FFF8E1", "#E65100"],
    ["Feedback", "#E0F2F1", "#00695C"],
    ["Calculation", "#EDE7F6", "#4527A0"],
  ];
  badgeSpecs.forEach(([token, bgHex, fgHex], ruleIndex) => {
    requests.push({
      addConditionalFormatRule: {
        index: ruleIndex,
        rule: {
          ranges: [{
            sheetId: target.sheetId,
            startRowIndex: 1,
            endRowIndex: rowCount,
            startColumnIndex: 1,
            endColumnIndex: 2,
          }],
          booleanRule: {
            condition: {
              type: "TEXT_CONTAINS",
              values: [{ userEnteredValue: token }],
            },
            format: {
              backgroundColor: rgb(bgHex),
              textFormat: {
                foregroundColor: rgb(fgHex),
                bold: true,
              },
            },
          },
        },
      },
    });
  });

  const batchUrl = `${SHEETS_API_BASE}/${encodeURIComponent(cleanId)}:batchUpdate`;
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
    throw new Error(`Google Sheets format batchUpdate failed (${batchResp.status}): ${batchData.error?.message || "unknown error"}`);
  }

  return {
    status: "formatted",
    sheetTitle: target.title,
    rowCount,
    columnCount: BASE_HEADERS.length,
    conditionalRules: badgeSpecs.length,
  };
}

export async function ensureSheetFormattedOnce(spreadsheetId, accessToken, target, kv, fetchFn = fetch) {
  const cleanId = normalizeSpreadsheetId(spreadsheetId);
  const cacheKey = `${cleanId}:${target.sheetId}`;
  if (verifiedFormatSheetKey === cacheKey) {
    return { status: "cached" };
  }

  if (kv) {
    const marker = await kv.get(SHEET_FORMAT_KV_KEY);
    if (marker === "1") {
      verifiedFormatSheetKey = cacheKey;
      return { status: "ready" };
    }
  }

  const result = await formatFeedbackSheet(cleanId, accessToken, target, fetchFn);
  if (kv) {
    await kv.put(SHEET_FORMAT_KV_KEY, "1");
  }
  verifiedFormatSheetKey = cacheKey;
  return result;
}

export async function appendFeedbackRow(spreadsheetId, accessToken, payload, { sheetName, kv = null, fetchFn = fetch, now = new Date() } = {}) {
  const cleanId = normalizeSpreadsheetId(spreadsheetId);
  const target = await resolveTargetSheet(cleanId, accessToken, sheetName, fetchFn);
  const headerResult = await ensureLocaleHeader(cleanId, accessToken, target, fetchFn);
  const formatResult = await ensureSheetFormattedOnce(cleanId, accessToken, target, kv, fetchFn);
  const timestampIso = now.toISOString();
  const row = buildSheetRow(payload, timestampIso);

  const rangeA1 = `${escapeSheetTitleForA1(target.title)}!A:J`;
  const url =
    `${SHEETS_API_BASE}/${encodeURIComponent(cleanId)}/values/${encodeURIComponent(rangeA1)}:append` +
    `?valueInputOption=USER_ENTERED&insertDataOption=OVERWRITE`;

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
    target,
    updatedRange: data.updates?.updatedRange || rangeA1,
    updatedRows: data.updates?.updatedRows ?? 1,
    updatedColumns: data.updates?.updatedColumns ?? row.length,
    localeHeaderStatus: headerResult.status,
    sheetFormatStatus: formatResult.status,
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

export async function purgeExpiredFeedbackRows(spreadsheetId, accessToken, { sheetName, target = null, fetchFn = fetch, nowMs = Date.now() } = {}) {
  const cleanId = normalizeSpreadsheetId(spreadsheetId);
  const resolvedTarget = target || (await resolveTargetSheet(cleanId, accessToken, sheetName, fetchFn));
  const rangeA1 = `${escapeSheetTitleForA1(resolvedTarget.title)}!A2:A`;
  const readUrl = `${SHEETS_API_BASE}/${encodeURIComponent(cleanId)}/values/${encodeURIComponent(rangeA1)}?valueRenderOption=FORMATTED_VALUE`;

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
    return { deletedRows: 0, sheetTitle: resolvedTarget.title };
  }

  const requests = deleteRanges.map(({ startIndex, endIndex }) => ({
    deleteDimension: {
      range: {
        sheetId: resolvedTarget.sheetId,
        dimension: "ROWS",
        startIndex,
        endIndex,
      },
    },
  }));

  const batchUrl = `${SHEETS_API_BASE}/${encodeURIComponent(cleanId)}:batchUpdate`;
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
  return { deletedRows, sheetTitle: resolvedTarget.title };
}
