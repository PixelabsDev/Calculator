export const MIN_DESCRIPTION_LENGTH = 5;
export const MAX_DESCRIPTION_LENGTH = 1000;
const MAX_EMAIL_LENGTH = 254;
const MAX_SHORT_FIELD_LENGTH = 160;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

/**
 * Strips disallowed ASCII control characters while preserving tabs/newlines in descriptions,
 * and prefixes leading formula characters so Sheets USER_ENTERED never evaluates calculator
 * expressions (e.g. "=1/0", "-5^2") or formulas as spreadsheet commands.
 */
export function sanitizeSheetText(value, { allowNewlines = false } = {}) {
  let text = String(value ?? "");
  text = allowNewlines
    ? text.replace(/[\x00-\x08\x0B\x0C\x0E-\x1F\x7F]/g, "").trim()
    : text.replace(/[\x00-\x1F\x7F]/g, " ").replace(/\s+/g, " ").trim();

  if (text && /^[=+\-@\t\r]/.test(text)) {
    text = `'${text}`;
  }
  return text;
}

function readBoundedField(source, keys, fallback, maxLen = MAX_SHORT_FIELD_LENGTH) {
  for (const key of keys) {
    if (source && typeof source[key] === "string" && source[key].trim().length > 0) {
      return sanitizeSheetText(source[key]).slice(0, maxLen);
    }
  }
  return fallback;
}

export function validateFeedbackPayload(rawBody) {
  if (!rawBody || typeof rawBody !== "object" || Array.isArray(rawBody)) {
    return { valid: false, message: "Request body must be a JSON object." };
  }

  if (typeof rawBody.description !== "string") {
    return {
      valid: false,
      message: `Description is required and must be between ${MIN_DESCRIPTION_LENGTH} and ${MAX_DESCRIPTION_LENGTH} characters.`,
    };
  }

  const normalizedDesc = rawBody.description
    .replace(/[\x00-\x08\x0B\x0C\x0E-\x1F\x7F]/g, "")
    .trim();

  if (normalizedDesc.length < MIN_DESCRIPTION_LENGTH || normalizedDesc.length > MAX_DESCRIPTION_LENGTH) {
    return {
      valid: false,
      message: `Description must be between ${MIN_DESCRIPTION_LENGTH} and ${MAX_DESCRIPTION_LENGTH} characters after trimming.`,
    };
  }

  const rawEmail = rawBody.contactEmail ?? rawBody.email ?? "";
  if (rawEmail !== null && rawEmail !== undefined && typeof rawEmail !== "string") {
    return { valid: false, message: "contactEmail must be a string if provided." };
  }
  const cleanEmail = String(rawEmail || "").replace(/[\r\n\x00-\x1F\x7F]/g, "").trim();
  if (cleanEmail.length > 0) {
    if (cleanEmail.length > MAX_EMAIL_LENGTH || !EMAIL_REGEX.test(cleanEmail)) {
      return { valid: false, message: "Please provide a valid contactEmail address." };
    }
  }

  if (
    rawBody.diagnostics !== undefined &&
    rawBody.diagnostics !== null &&
    (typeof rawBody.diagnostics !== "object" || Array.isArray(rawBody.diagnostics))
  ) {
    return { valid: false, message: "diagnostics must be an object if provided." };
  }

  const diagObj = rawBody.diagnostics || {};
  const includeDiagnostics = rawBody.includeDiagnostics === true;

  const category = readBoundedField(rawBody, ["category"], "Feedback", 64);
  const title = readBoundedField(rawBody, ["title"], "User Feedback", 150);

  const appVersion = includeDiagnostics ? readBoundedField(diagObj, ["appVersion"], readBoundedField(rawBody, ["appVersion"], "N/A", 64), 64) : "N/A";
  const os = includeDiagnostics
    ? readBoundedField(diagObj, ["os", "androidVersion"], readBoundedField(rawBody, ["os", "androidVersion"], "N/A"), 100)
    : "N/A (Omitted by user)";
  const deviceModel = includeDiagnostics
    ? readBoundedField(diagObj, ["deviceModel", "device"], readBoundedField(rawBody, ["deviceModel"], "N/A"), 120)
    : "N/A (Omitted by user)";
  const locale = includeDiagnostics
    ? readBoundedField(diagObj, ["locale"], readBoundedField(rawBody, ["locale"], "N/A", 35), 35)
    : "N/A";
  const rawAngle = includeDiagnostics
    ? readBoundedField(diagObj, ["angleMode"], readBoundedField(rawBody, ["angleMode"], "N/A", 16), 16)
    : "N/A";
  const angleMode = rawAngle === "RAD" || rawAngle === "DEG" ? rawAngle : (includeDiagnostics ? rawAngle : "N/A");

  return {
    valid: true,
    data: {
      category,
      title,
      description: sanitizeSheetText(normalizedDesc, { allowNewlines: true }),
      contactEmail: sanitizeSheetText(cleanEmail),
      diagnostics: {
        appVersion,
        os,
        deviceModel,
        locale,
        angleMode,
      },
    },
  };
}
