/**
 * VEYRA Browser — Zero-Dependency Pure-JS PDF 1.4 Invoice / Receipt Generator
 * Publisher: AURA COMMUNITY ACT
 *
 * Design:
 *   Traditional compact Namecheap-style A4 portrait receipt layout:
 *   - Clean white background, compact black typography (Helvetica / Helvetica-Bold)
 *   - Top-left vector VEYRA logo + AURA COMMUNITY ACT info
 *   - Top-right INVOICE / RECEIPT (or REFUND RECEIPT) heading + Order Number
 *   - Two-column compact Order Information section
 *   - Thin-bordered Purchase Details table (TYPE | NAME | QTY | DURATION | PRICE | SUB TOTAL)
 *   - Dynamic summary rows (Setup Fee, Discount, configured Tax/GST only, TOTAL)
 *   - Bottom Additional Transaction Details (only backend-available fields)
 *   - Razor-sharp vector Indian Rupee (₹) glyph drawn inline (zero external font bloat)
 *
 * Runs natively in Cloudflare Workers (zero Node.js fs/native/pdfkit dependencies).
 */

const PAGE_WIDTH = 595.28; // A4 width in pt
const PAGE_HEIGHT = 841.89; // A4 height in pt
const MARGIN_X = 36;
const CONTENT_WIDTH = PAGE_WIDTH - MARGIN_X * 2; // 523.28 pt
const TOP_Y = PAGE_HEIGHT - 36;
const BOTTOM_MARGIN = 44;

const textEncoder = new TextEncoder();

/**
 * Sanitize arbitrary Unicode text to printable WinAnsi (PDF Type1 Helvetica safe).
 */
function sanitizeWinAnsi(raw) {
  if (raw === null || raw === undefined) return "";
  return String(raw)
    .replace(/\r?\n/g, " ")
    .replace(/\t/g, " ")
    .replace(/[\u2013\u2014]/g, "-")
    .replace(/[\u2018\u2019]/g, "'")
    .replace(/[\u201C\u201D]/g, '"')
    .replace(/\u2026/g, "...")
    .replace(/\u00A0/g, " ")
    .replace(/\u20B9/g, "INR ")
    .replace(/[^\x20-\x7E\xA1-\xFF]/g, "?");
}

function escapePdfString(raw) {
  return sanitizeWinAnsi(raw)
    .replace(/\\/g, "\\\\")
    .replace(/\(/g, "\\(")
    .replace(/\)/g, "\\)");
}

function fmtNum(n) {
  if (!Number.isFinite(n)) return "0";
  return Number(n.toFixed(2)).toString();
}

/**
 * Format subunits (e.g., paise 49900 -> "499.00") with Indian grouping for INR
 * or standard grouping for other currencies.
 */
export function formatAmountDigits(subunits, currency = "INR") {
  const num = Number(subunits);
  const safeSubunits = Number.isFinite(num) ? num : 0;
  const negative = safeSubunits < 0;
  const absVal = Math.abs(safeSubunits) / 100;
  const [intPart, decPart] = absVal.toFixed(2).split(".");
  let grouped = intPart;
  if (String(currency || "INR").toUpperCase() === "INR") {
    if (intPart.length > 3) {
      const last3 = intPart.slice(-3);
      const rest = intPart.slice(0, -3).replace(/\B(?=(\d{2})+(?!\d))/g, ",");
      grouped = `${rest},${last3}`;
    }
  } else {
    grouped = intPart.replace(/\B(?=(\d{3})+(?!\d))/g, ",");
  }
  return `${negative ? "-" : ""}${grouped}.${decPart}`;
}

/**
 * Approximate Helvetica character width (in em units) for tight right alignment & wrapping.
 */
function charWidthEm(ch, bold = false) {
  const code = ch.charCodeAt(0);
  if (ch === " ") return bold ? 0.28 : 0.278;
  if ("ilIj!|.,:;'".includes(ch)) return bold ? 0.28 : 0.222;
  if ("ft()[]{}".includes(ch)) return 0.31;
  if ("r-".includes(ch)) return 0.34;
  if ("wmWM%".includes(ch)) return bold ? 0.85 : 0.82;
  if ("@".includes(ch)) return 0.96;
  if (code >= 48 && code <= 57) return 0.556; // digits tabular
  if (code >= 65 && code <= 90) return bold ? 0.72 : 0.67; // A-Z
  if (code >= 97 && code <= 122) return bold ? 0.57 : 0.52; // a-z
  return 0.54;
}

function measureTextWidth(text, fontSize, bold = false) {
  const s = sanitizeWinAnsi(text);
  let widthEm = 0;
  for (let i = 0; i < s.length; i++) {
    widthEm += charWidthEm(s[i], bold);
  }
  return widthEm * fontSize;
}

function wrapText(text, maxWidth, fontSize, bold = false) {
  const cleaned = sanitizeWinAnsi(text).trim();
  if (!cleaned) return [""];
  const words = cleaned.split(/\s+/);
  const lines = [];
  let current = "";

  for (const word of words) {
    const candidate = current ? `${current} ${word}` : word;
    if (measureTextWidth(candidate, fontSize, bold) <= maxWidth) {
      current = candidate;
      continue;
    }
    if (current) {
      lines.push(current);
      current = "";
    }
    // Break overly long single token (e.g., email/reference/address)
    if (measureTextWidth(word, fontSize, bold) > maxWidth) {
      let chunk = "";
      for (let i = 0; i < word.length; i++) {
        const nextChunk = chunk + word[i];
        if (chunk && measureTextWidth(nextChunk, fontSize, bold) > maxWidth) {
          lines.push(chunk);
          chunk = word[i];
        } else {
          chunk = nextChunk;
        }
      }
      current = chunk;
    } else {
      current = word;
    }
  }
  if (current) lines.push(current);
  return lines.length > 0 ? lines : [""];
}

function formatDateUtcReadable(isoOrMs) {
  if (!isoOrMs) return "N/A";
  const d = typeof isoOrMs === "number" ? new Date(isoOrMs) : new Date(String(isoOrMs));
  if (Number.isNaN(d.getTime())) return String(isoOrMs);
  const months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
  const day = String(d.getUTCDate()).padStart(2, "0");
  const mon = months[d.getUTCMonth()];
  const year = d.getUTCFullYear();
  const hh = String(d.getUTCHours()).padStart(2, "0");
  const mm = String(d.getUTCMinutes()).padStart(2, "0");
  return `${mon} ${day}, ${year} ${hh}:${mm} UTC`;
}

function formatPdfDate(isoOrMs) {
  const d = isoOrMs ? new Date(isoOrMs) : new Date();
  const valid = Number.isNaN(d.getTime()) ? new Date() : d;
  const p = (n) => String(n).padStart(2, "0");
  return `D:${valid.getUTCFullYear()}${p(valid.getUTCMonth() + 1)}${p(valid.getUTCDate())}${p(
    valid.getUTCHours()
  )}${p(valid.getUTCMinutes())}${p(valid.getUTCSeconds())}Z`;
}

function createContentBuilder() {
  const ops = [];

  const setFillGray = (g) => ops.push(`${fmtNum(g)} g`);
  const setStrokeGray = (g) => ops.push(`${fmtNum(g)} G`);
  const setFillRgb = (r, g, b) => ops.push(`${fmtNum(r)} ${fmtNum(g)} ${fmtNum(b)} rg`);
  const setStrokeRgb = (r, g, b) => ops.push(`${fmtNum(r)} ${fmtNum(g)} ${fmtNum(b)} RG`);
  const setLineWidth = (w) => ops.push(`${fmtNum(w)} w`);

  const drawLine = (x1, y1, x2, y2, width = 0.5, gray = 0.72) => {
    setStrokeGray(gray);
    setLineWidth(width);
    ops.push(`${fmtNum(x1)} ${fmtNum(y1)} m ${fmtNum(x2)} ${fmtNum(y2)} l S`);
  };

  const drawRect = (x, y, w, h, { fillGray = null, strokeGray = null, lineWidth = 0.5 } = {}) => {
    if (fillGray !== null && strokeGray !== null) {
      setFillGray(fillGray);
      setStrokeGray(strokeGray);
      setLineWidth(lineWidth);
      ops.push(`${fmtNum(x)} ${fmtNum(y)} ${fmtNum(w)} ${fmtNum(h)} re B`);
    } else if (fillGray !== null) {
      setFillGray(fillGray);
      ops.push(`${fmtNum(x)} ${fmtNum(y)} ${fmtNum(w)} ${fmtNum(h)} re f`);
    } else if (strokeGray !== null) {
      setStrokeGray(strokeGray);
      setLineWidth(lineWidth);
      ops.push(`${fmtNum(x)} ${fmtNum(y)} ${fmtNum(w)} ${fmtNum(h)} re S`);
    }
  };

  const drawText = (text, x, y, { fontSize = 8.5, bold = false, gray = 0.1 } = {}) => {
    const fontKey = bold ? "/F2" : "/F1";
    setFillGray(gray);
    ops.push(
      `BT ${fontKey} ${fmtNum(fontSize)} Tf ${fmtNum(x)} ${fmtNum(y)} Td (${escapePdfString(
        text
      )}) Tj ET`
    );
  };

  const drawTextRight = (text, rightX, y, opts = {}) => {
    const fontSize = opts.fontSize ?? 8.5;
    const bold = Boolean(opts.bold);
    const w = measureTextWidth(text, fontSize, bold);
    drawText(text, rightX - w, y, opts);
  };

  const drawTextCenter = (text, centerX, y, opts = {}) => {
    const fontSize = opts.fontSize ?? 8.5;
    const bold = Boolean(opts.bold);
    const w = measureTextWidth(text, fontSize, bold);
    drawText(text, centerX - w / 2, y, opts);
  };

  /**
   * Draw a crisp vector Indian Rupee (₹) glyph matching Helvetica cap height and stroke weight.
   * Returns total advance width (glyph + small gap).
   */
  const drawRupeeGlyph = (x, baselineY, fontSize = 8.5, { bold = false, gray = 0.1 } = {}) => {
    const h = fontSize * 0.72;
    const w = h * 0.72;
    const sw = fontSize * (bold ? 0.095 : 0.072);
    const top = baselineY + h;
    const bar2 = baselineY + h * 0.66;
    const bowlMid = baselineY + h * 0.62;
    const bowlBottom = baselineY + h * 0.34;
    const neckX = x + w * 0.44;
    const curveOutX = x + w * 0.88;

    setStrokeGray(gray);
    setLineWidth(sw);
    ops.push("1 J 1 j"); // round cap & join
    // Top horizontal bar
    ops.push(`${fmtNum(x)} ${fmtNum(top)} m ${fmtNum(x + w)} ${fmtNum(top)} l S`);
    // Second horizontal bar
    ops.push(`${fmtNum(x)} ${fmtNum(bar2)} m ${fmtNum(x + w)} ${fmtNum(bar2)} l S`);
    // Curved shoulder + diagonal leg
    ops.push(
      `${fmtNum(x + w * 0.08)} ${fmtNum(top)} m ` +
        `${fmtNum(neckX)} ${fmtNum(top)} l ` +
        `${fmtNum(curveOutX)} ${fmtNum(top)} ${fmtNum(curveOutX)} ${fmtNum(bowlBottom)} ${fmtNum(
          neckX
        )} ${fmtNum(bowlBottom)} c ` +
        `${fmtNum(x + w * 0.12)} ${fmtNum(bowlBottom)} l ` +
        `${fmtNum(x + w * 0.76)} ${fmtNum(baselineY)} l S`
    );
    void bowlMid;
    return w + fontSize * 0.16;
  };

  /**
   * Draw formatted currency amount right-aligned to `rightX`.
   * Uses vector ₹ for INR so every PDF viewer renders crisp ₹ without embedding fonts.
   */
  const drawCurrencyRight = (
    subunits,
    currency,
    rightX,
    y,
    { fontSize = 8, bold = false, gray = 0.1, negativePrefix = false } = {}
  ) => {
    const curr = String(currency || "INR").toUpperCase();
    const numericVal = Number(subunits) || 0;
    const isNeg = negativePrefix || numericVal < 0;
    const digits = formatAmountDigits(Math.abs(numericVal), curr);

    if (curr === "INR") {
      const numWidth = measureTextWidth(digits, fontSize, bold);
      const rupeeW = fontSize * 0.72 * 0.72 + fontSize * 0.16;
      const minusText = isNeg ? "-" : "";
      const minusW = minusText ? measureTextWidth(minusText, fontSize, bold) : 0;
      let cursorX = rightX - (minusW + rupeeW + numWidth);
      if (minusText) {
        drawText(minusText, cursorX, y, { fontSize, bold, gray });
        cursorX += minusW;
      }
      const adv = drawRupeeGlyph(cursorX, y, fontSize, { bold, gray });
      drawText(digits, cursorX + adv, y, { fontSize, bold, gray });
      return;
    }

    const prefix = curr === "USD" ? "$" : `${curr} `;
    const text = `${isNeg ? "-" : ""}${prefix}${digits}`;
    drawTextRight(text, rightX, y, { fontSize, bold, gray });
  };

  const drawCurrencyLeft = (
    subunits,
    currency,
    x,
    y,
    { fontSize = 8, bold = false, gray = 0.1, negativePrefix = false } = {}
  ) => {
    const curr = String(currency || "INR").toUpperCase();
    const numericVal = Number(subunits) || 0;
    const isNeg = negativePrefix || numericVal < 0;
    const digits = formatAmountDigits(Math.abs(numericVal), curr);

    if (curr === "INR") {
      let cursorX = x;
      if (isNeg) {
        drawText("-", cursorX, y, { fontSize, bold, gray });
        cursorX += measureTextWidth("-", fontSize, bold);
      }
      const adv = drawRupeeGlyph(cursorX, y, fontSize, { bold, gray });
      drawText(digits, cursorX + adv, y, { fontSize, bold, gray });
      return;
    }

    const prefix = curr === "USD" ? "$" : `${curr} `;
    drawText(`${isNeg ? "-" : ""}${prefix}${digits}`, x, y, { fontSize, bold, gray });
  };

  /**
   * Draw clean vector VEYRA emblem (geometric V prism mark) + bold VEYRA wordmark.
   */
  const drawVeyraLogo = (x, topY) => {
    const size = 24;
    const bottomY = topY - size;
    // Crisp dark square badge with subtle rounded-like inner geometric V mark (monochrome-friendly print style)
    setFillRgb(0.08, 0.11, 0.18);
    ops.push(`${fmtNum(x)} ${fmtNum(bottomY)} ${fmtNum(size)} ${fmtNum(size)} re f`);
    // Subtle top accent stripe inside mark
    setFillRgb(0.18, 0.42, 0.85);
    ops.push(`${fmtNum(x)} ${fmtNum(topY - 3)} ${fmtNum(size)} ${fmtNum(3)} re f`);
    // Stylized white V stroke inside badge
    setStrokeRgb(1, 1, 1);
    setLineWidth(2.6);
    ops.push("1 J 1 j");
    ops.push(
      `${fmtNum(x + 5.5)} ${fmtNum(topY - 7)} m ${fmtNum(x + size / 2)} ${fmtNum(
        bottomY + 5.5
      )} l ${fmtNum(x + size - 5.5)} ${fmtNum(topY - 7)} l S`
    );
    // Bold VEYRA wordmark beside emblem
    setFillGray(0.05);
    ops.push(
      `BT /F2 17 Tf ${fmtNum(x + size + 8)} ${fmtNum(bottomY + 6)} Td (VEYRA) Tj ET`
    );
    return bottomY;
  };

  return {
    ops,
    drawLine,
    drawRect,
    drawText,
    drawTextRight,
    drawTextCenter,
    drawCurrencyRight,
    drawCurrencyLeft,
    drawVeyraLogo,
    toString: () => ops.join("\n"),
  };
}

/**
 * Compile a single-page PDF 1.4 binary Uint8Array with exact byte-offset xref table.
 */
function buildPdfDocument(contentStreamStr, info = {}) {
  const streamBytes = textEncoder.encode(contentStreamStr);
  const infoTitle = escapePdfString(info.title || "VEYRA Invoice / Receipt");
  const infoAuthor = escapePdfString(info.author || "AURA COMMUNITY ACT");
  const infoSubject = escapePdfString(info.subject || "VEYRA Browser Billing Receipt");
  const infoCreator = escapePdfString(info.creator || "VEYRA Billing System");
  const infoDate = escapePdfString(formatPdfDate(info.createdAt));

  const objects = [
    // 1: Catalog
    "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
    // 2: Pages
    "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
    // 3: Page
    `3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${fmtNum(PAGE_WIDTH)} ${fmtNum(
      PAGE_HEIGHT
    )}] /Resources << /Font << /F1 4 0 R /F2 5 0 R >> >> /Contents 6 0 R >>\nendobj\n`,
    // 4: Helvetica
    "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\nendobj\n",
    // 5: Helvetica-Bold
    "5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>\nendobj\n",
    // 6: Content Stream
    `6 0 obj\n<< /Length ${streamBytes.length} >>\nstream\n${contentStreamStr}\nendstream\nendobj\n`,
    // 7: Info dictionary
    `7 0 obj\n<< /Title (${infoTitle}) /Author (${infoAuthor}) /Subject (${infoSubject}) /Creator (${infoCreator}) /Producer (VEYRA Pure-JS PDF 1.4 Engine) /CreationDate (${infoDate}) >>\nendobj\n`,
  ];

  const header = "%PDF-1.4\n%\xE2\xE3\xCF\xD3\n";
  // Use raw byte chunks so offsets are 100% accurate even with high bytes in comment.
  const chunks = [];
  const headerBytes = new Uint8Array([
    0x25, 0x50, 0x44, 0x46, 0x2d, 0x31, 0x2e, 0x34, 0x0a, 0x25, 0xe2, 0xe3, 0xcf, 0xd3, 0x0a,
  ]);
  void header;
  chunks.push(headerBytes);

  const offsets = [0]; // object 0 unused
  let byteOffset = headerBytes.length;

  for (const objStr of objects) {
    offsets.push(byteOffset);
    const bytes = textEncoder.encode(objStr);
    chunks.push(bytes);
    byteOffset += bytes.length;
  }

  const xrefOffset = byteOffset;
  let xref = `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`;
  for (let i = 1; i <= objects.length; i++) {
    xref += `${String(offsets[i]).padStart(10, "0")} 00000 n \n`;
  }
  const trailer =
    `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R /Info 7 0 R >>\n` +
    `startxref\n${xrefOffset}\n%%EOF\n`;

  chunks.push(textEncoder.encode(xref + trailer));

  const totalLength = chunks.reduce((sum, c) => sum + c.length, 0);
  const out = new Uint8Array(totalLength);
  let pos = 0;
  for (const c of chunks) {
    out.set(c, pos);
    pos += c.length;
  }
  return out;
}

/**
 * Normalize status string for clean display.
 */
function normalizeDisplayStatus(status) {
  const s = String(status || "PENDING").trim().toUpperCase().replace(/_/g, " ");
  if (["PAID", "PENDING", "FAILED", "REFUNDED", "PARTIALLY REFUNDED"].includes(s)) {
    return s;
  }
  return s || "PENDING";
}

/**
 * Generate a traditional Namecheap-style A4 PDF 1.4 invoice/receipt or refund receipt.
 *
 * @param {object} invoice - Normalized invoice record from `veyra-invoice-service.js`.
 * @param {object} [options]
 * @param {boolean} [options.isRefundDocument=false] - True when rendering a dedicated Refund Receipt PDF.
 * @param {object|null} [options.refundEntry=null] - Specific refund entry for refund document.
 * @returns {Uint8Array} Valid PDF 1.4 binary bytes.
 */
export function generateInvoicePdfBytes(invoice, options = {}) {
  const isRefundDoc = Boolean(options.isRefundDocument || invoice?.document_type === "REFUND_RECEIPT");
  const refundEntry = options.refundEntry || null;
  const pdf = createContentBuilder();

  const companyLegal = invoice?.company?.legal_name || "AURA COMMUNITY ACT";
  const companyBrand = invoice?.company?.brand_name || "VEYRA";
  const companyWebsite = invoice?.company?.website || "https://veyra.auracommunityact.me";
  const companySupport = invoice?.company?.support_email || "support@auracommunityact.me";
  const companyAddress = invoice?.company?.address || "";
  const companyGstin = invoice?.company?.gstin || "";
  const currency = String(invoice?.currency || "INR").toUpperCase();
  const statusDisplay = normalizeDisplayStatus(
    isRefundDoc
      ? refundEntry?.status_display || invoice?.status || "REFUNDED"
      : invoice?.status || "PENDING"
  );

  // =========================================================================
  // 1. HEADER — VEYRA Logo (top-left) & INVOICE / RECEIPT Heading (top-right)
  // =========================================================================
  let leftY = pdf.drawVeyraLogo(MARGIN_X, TOP_Y);
  leftY -= 12;
  pdf.drawText(companyLegal, MARGIN_X, leftY, { fontSize: 8.5, bold: true, gray: 0.12 });
  leftY -= 10.5;
  if (companyAddress) {
    const addrLines = wrapText(companyAddress, 250, 7.6, false);
    for (const line of addrLines.slice(0, 3)) {
      pdf.drawText(line, MARGIN_X, leftY, { fontSize: 7.6, gray: 0.25 });
      leftY -= 9.5;
    }
  }
  pdf.drawText(`Website: ${companyWebsite}`, MARGIN_X, leftY, { fontSize: 7.6, gray: 0.25 });
  leftY -= 9.5;
  pdf.drawText(`Support: ${companySupport}`, MARGIN_X, leftY, { fontSize: 7.6, gray: 0.25 });
  if (companyGstin) {
    leftY -= 9.5;
    pdf.drawText(`GSTIN / Tax ID: ${companyGstin}`, MARGIN_X, leftY, {
      fontSize: 7.6,
      bold: true,
      gray: 0.2,
    });
  }

  // Right side header
  const rightX = PAGE_WIDTH - MARGIN_X;
  let rightY = TOP_Y - 12;
  const heading = isRefundDoc
    ? "REFUND RECEIPT"
    : companyGstin
      ? "TAX INVOICE / RECEIPT"
      : "INVOICE / RECEIPT";
  pdf.drawTextRight(heading, rightX, rightY, { fontSize: 15, bold: true, gray: 0.08 });
  rightY -= 14;
  pdf.drawTextRight(
    `Invoice #: ${invoice?.invoice_number || "PENDING"}`,
    rightX,
    rightY,
    { fontSize: 8.6, bold: true, gray: 0.15 }
  );
  rightY -= 11;
  pdf.drawTextRight(
    `Order #: ${invoice?.order_number || invoice?.invoice_number || "N/A"}`,
    rightX,
    rightY,
    { fontSize: 8.2, gray: 0.2 }
  );
  if (isRefundDoc && refundEntry?.refund_number) {
    rightY -= 11;
    pdf.drawTextRight(`Refund #: ${refundEntry.refund_number}`, rightX, rightY, {
      fontSize: 8.2,
      bold: true,
      gray: 0.2,
    });
  }
  rightY -= 11;
  pdf.drawTextRight(
    `Date: ${formatDateUtcReadable(
      isRefundDoc && refundEntry?.created_at ? refundEntry.created_at : invoice?.order_date || invoice?.created_at
    )}`,
    rightX,
    rightY,
    { fontSize: 8, gray: 0.25 }
  );
  rightY -= 13;

  // Compact bordered status stamp (traditional print style, zero flashy pill/gradient)
  const stampText = `STATUS: ${statusDisplay}`;
  const stampW = measureTextWidth(stampText, 7.6, true) + 12;
  const stampH = 14;
  pdf.drawRect(rightX - stampW, rightY - 3, stampW, stampH, {
    fillGray: 0.95,
    strokeGray: 0.25,
    lineWidth: 0.6,
  });
  pdf.drawTextCenter(stampText, rightX - stampW / 2, rightY + 1.5, {
    fontSize: 7.6,
    bold: true,
    gray: 0.1,
  });

  // Top divider rule
  let cursorY = Math.min(leftY, rightY) - 14;
  pdf.drawLine(MARGIN_X, cursorY, rightX, cursorY, 0.9, 0.18);
  cursorY -= 16;

  // =========================================================================
  // 2. ORDER INFORMATION — Traditional 2-Column Compact Block
  // =========================================================================
  pdf.drawText(
    isRefundDoc ? "Order & Refund Information" : "Order Information",
    MARGIN_X,
    cursorY,
    { fontSize: 10.2, bold: true, gray: 0.08 }
  );
  cursorY -= 6;
  pdf.drawLine(MARGIN_X, cursorY, rightX, cursorY, 0.5, 0.72);
  cursorY -= 12;

  const colGap = 18;
  const colW = (CONTENT_WIDTH - colGap) / 2;
  const leftColX = MARGIN_X;
  const rightColX = MARGIN_X + colW + colGap;
  const labelW = 94;
  const valueW = colW - labelW;

  const leftRows = [
    ["Order Date", formatDateUtcReadable(invoice?.order_date || invoice?.created_at)],
    ["Order Number", invoice?.order_number || invoice?.invoice_number || "N/A"],
    ["Transaction ID", invoice?.transaction_id || invoice?.razorpay_payment_id || "N/A"],
    ["Customer Name", invoice?.customer?.name || "N/A"],
    ["Customer Email", invoice?.customer?.email || "N/A"],
  ];
  if (invoice?.customer?.billing_address) {
    leftRows.push(["Billing Address", invoice.customer.billing_address]);
  }
  if (invoice?.customer?.tax_id || companyGstin) {
    leftRows.push(["Tax ID / GSTIN", invoice?.customer?.tax_id || companyGstin]);
  }

  const totalRefundSubunits = Number(
    isRefundDoc && refundEntry ? refundEntry.amount_subunits : invoice?.total_refund_subunits || 0
  );
  const refundTxnId = isRefundDoc
    ? refundEntry?.refund_id || invoice?.refund_transaction_id || "N/A"
    : invoice?.refund_transaction_id || "N/A";
  const refundedTo = isRefundDoc
    ? refundEntry?.refunded_to || invoice?.refunded_to || invoice?.payment_source || "Original Payment Method"
    : invoice?.refunded_to || (totalRefundSubunits > 0 ? invoice?.payment_source || "Original Payment Method" : "N/A");

  const rightRows = [
    ["Payment Source", invoice?.payment_source || "Razorpay"],
    ["Initial Charge", { currency: invoice?.initial_charge_subunits ?? invoice?.total_subunits ?? 0 }],
    ["Final Cost", { currency: invoice?.final_cost_subunits ?? invoice?.total_subunits ?? 0 }],
    ["Total Refund", { currency: totalRefundSubunits }],
    ["Refund Trans. ID", refundTxnId],
    ["Refunded To", refundedTo],
    ["Payment Status", statusDisplay, true],
  ];

  const drawKeyValueColumn = (rows, startX, startY) => {
    let y = startY;
    for (const row of rows) {
      const [label, value, boldValue = false] = row;
      pdf.drawText(`${label}:`, startX, y, { fontSize: 7.9, bold: true, gray: 0.2 });
      if (value && typeof value === "object" && "currency" in value) {
        pdf.drawCurrencyLeft(value.currency, currency, startX + labelW, y, {
          fontSize: 7.9,
          bold: Boolean(boldValue),
          gray: 0.1,
        });
        y -= 12.2;
      } else {
        const wrapped = wrapText(String(value ?? "N/A"), valueW, 7.9, Boolean(boldValue));
        for (const line of wrapped) {
          pdf.drawText(line, startX + labelW, y, {
            fontSize: 7.9,
            bold: Boolean(boldValue),
            gray: 0.1,
          });
          y -= 10.2;
        }
        y -= 2;
      }
    }
    return y;
  };

  const leftEndY = drawKeyValueColumn(leftRows, leftColX, cursorY);
  const rightEndY = drawKeyValueColumn(rightRows, rightColX, cursorY);
  // Subtle vertical separator between the two info columns
  const infoBottomY = Math.min(leftEndY, rightEndY) - 4;
  pdf.drawLine(
    MARGIN_X + colW + colGap / 2,
    cursorY + 6,
    MARGIN_X + colW + colGap / 2,
    infoBottomY + 8,
    0.4,
    0.84
  );

  cursorY = infoBottomY - 12;

  // =========================================================================
  // 3. PURCHASE DETAILS — Compact Thin-Bordered Namecheap-Style Table
  // =========================================================================
  pdf.drawText(
    isRefundDoc ? "Refund & Original Purchase Details" : "Purchase Details",
    MARGIN_X,
    cursorY,
    { fontSize: 10.2, bold: true, gray: 0.08 }
  );
  cursorY -= 10;

  // Column widths summing strictly to CONTENT_WIDTH (523.28 pt)
  const cols = [
    { key: "type", label: "TYPE", width: 70, align: "left" },
    { key: "name", label: "NAME", width: 179.28, align: "left" },
    { key: "qty", label: "QTY", width: 38, align: "center" },
    { key: "duration", label: "DURATION", width: 74, align: "center" },
    { key: "price", label: "PRICE", width: 81, align: "right" },
    { key: "subtotal", label: "SUB TOTAL", width: 81, align: "right" },
  ];

  const colStarts = [];
  let accX = MARGIN_X;
  for (const c of cols) {
    colStarts.push(accX);
    accX += c.width;
  }

  const headerH = 19;
  const headerBottomY = cursorY - headerH;
  pdf.drawRect(MARGIN_X, headerBottomY, CONTENT_WIDTH, headerH, {
    fillGray: 0.93,
    strokeGray: 0.35,
    lineWidth: 0.6,
  });

  cols.forEach((c, idx) => {
    const startX = colStarts[idx];
    if (idx > 0) {
      pdf.drawLine(startX, cursorY, startX, headerBottomY, 0.4, 0.62);
    }
    const textY = headerBottomY + 6.5;
    if (c.align === "right") {
      pdf.drawTextRight(c.label, startX + c.width - 6, textY, {
        fontSize: 7.5,
        bold: true,
        gray: 0.12,
      });
    } else if (c.align === "center") {
      pdf.drawTextCenter(c.label, startX + c.width / 2, textY, {
        fontSize: 7.5,
        bold: true,
        gray: 0.12,
      });
    } else {
      pdf.drawText(c.label, startX + 6, textY, { fontSize: 7.5, bold: true, gray: 0.12 });
    }
  });

  cursorY = headerBottomY;

  const lineItems =
    Array.isArray(invoice?.line_items) && invoice.line_items.length > 0
      ? invoice.line_items
      : [
          {
            type: "PURCHASE",
            name: invoice?.product_name || "VEYRA Premium",
            qty: 1,
            duration: invoice?.duration_label || "1 Month",
            unit_price_subunits: Number(invoice?.subtotal_subunits ?? invoice?.total_subunits ?? 0),
            subtotal_subunits: Number(invoice?.subtotal_subunits ?? invoice?.total_subunits ?? 0),
          },
        ];

  const drawTableRow = (item, isNegative = false) => {
    const nameLines = wrapText(item.name || "VEYRA Premium", cols[1].width - 12, 8, false);
    const rowH = Math.max(19, nameLines.length * 10.5 + 8);
    const rowBottomY = cursorY - rowH;

    pdf.drawRect(MARGIN_X, rowBottomY, CONTENT_WIDTH, rowH, {
      strokeGray: 0.55,
      lineWidth: 0.45,
    });
    cols.forEach((c, idx) => {
      if (idx > 0) {
        pdf.drawLine(colStarts[idx], cursorY, colStarts[idx], rowBottomY, 0.4, 0.72);
      }
    });

    const midY = rowBottomY + rowH - 12.2;
    pdf.drawText(String(item.type || "PURCHASE").toUpperCase(), colStarts[0] + 6, midY, {
      fontSize: 7.6,
      bold: true,
      gray: 0.15,
    });

    let lineY = midY;
    for (const ln of nameLines) {
      pdf.drawText(ln, colStarts[1] + 6, lineY, { fontSize: 8, gray: 0.1 });
      lineY -= 10.2;
    }

    pdf.drawTextCenter(String(item.qty ?? 1), colStarts[2] + cols[2].width / 2, midY, {
      fontSize: 8,
      gray: 0.1,
    });
    pdf.drawTextCenter(
      String(item.duration || "-"),
      colStarts[3] + cols[3].width / 2,
      midY,
      { fontSize: 7.8, gray: 0.15 }
    );
    pdf.drawCurrencyRight(
      item.unit_price_subunits ?? 0,
      currency,
      colStarts[4] + cols[4].width - 6,
      midY,
      { fontSize: 8, gray: 0.1, negativePrefix: isNegative }
    );
    pdf.drawCurrencyRight(
      item.subtotal_subunits ?? 0,
      currency,
      colStarts[5] + cols[5].width - 6,
      midY,
      { fontSize: 8, gray: 0.1, negativePrefix: isNegative }
    );

    cursorY = rowBottomY;
  };

  for (const item of lineItems) {
    drawTableRow(item, false);
  }

  // Show refund line inside table on Refund Receipt documents
  if (isRefundDoc && refundEntry) {
    drawTableRow(
      {
        type: "REFUND",
        name: `Refund (${refundEntry.refund_id || "processed"}) - ${refundEntry.reason || "Customer refund"}`,
        qty: 1,
        duration: refundEntry.refund_mode || "Full/Partial",
        unit_price_subunits: refundEntry.amount_subunits || 0,
        subtotal_subunits: refundEntry.amount_subunits || 0,
      },
      true
    );
  }

  // Summary rows attached seamlessly below the bordered table (Namecheap receipt style)
  const summaryLabelX = colStarts[4];
  const summaryValueX = colStarts[5] + cols[5].width;
  const summaryWidth = cols[4].width + cols[5].width;
  const drawSummaryRow = (label, subunits, { bold = false, fillGray = null, negative = false } = {}) => {
    const rowH = bold ? 20 : 16.5;
    const bottomY = cursorY - rowH;
    pdf.drawRect(summaryLabelX, bottomY, summaryWidth, rowH, {
      fillGray,
      strokeGray: bold ? 0.3 : 0.55,
      lineWidth: bold ? 0.65 : 0.45,
    });
    pdf.drawLine(colStarts[5], cursorY, colStarts[5], bottomY, 0.4, bold ? 0.45 : 0.72);
    const textY = bottomY + (bold ? 6.8 : 5.2);
    pdf.drawTextRight(label, colStarts[5] - 6, textY, {
      fontSize: bold ? 8.3 : 7.8,
      bold,
      gray: 0.1,
    });
    pdf.drawCurrencyRight(subunits, currency, summaryValueX - 6, textY, {
      fontSize: bold ? 8.4 : 7.8,
      bold,
      gray: 0.08,
      negativePrefix: negative,
    });
    cursorY = bottomY;
  };

  const setupFee = Number(invoice?.setup_fee_subunits || 0);
  const discount = Number(invoice?.discount_subunits || 0);
  const taxAmount = Number(invoice?.tax_amount_subunits || 0);
  const totalAmount = Number(invoice?.total_subunits ?? invoice?.final_cost_subunits ?? 0);

  if (setupFee > 0) {
    drawSummaryRow("Setup Fee", setupFee);
  }
  if (discount > 0) {
    drawSummaryRow("Discount", discount, { negative: true });
  }
  if (taxAmount > 0 && invoice?.tax_label) {
    drawSummaryRow(invoice.tax_label, taxAmount);
  }
  drawSummaryRow("TOTAL", totalAmount, { bold: true, fillGray: 0.94 });

  if (Number(invoice?.total_refund_subunits || 0) > 0 || (isRefundDoc && refundEntry)) {
    const refundedNow = isRefundDoc && refundEntry
      ? Number(refundEntry.amount_subunits || 0)
      : Number(invoice?.total_refund_subunits || 0);
    drawSummaryRow("TOTAL REFUND", refundedNow, { negative: true });
    const netBalance = Math.max(0, totalAmount - Number(invoice?.total_refund_subunits || refundedNow));
    drawSummaryRow("NET PAID", netBalance, { bold: true });
  }

  // Note explaining missing tax invoice wording when GSTIN is not configured (transparency & compliance)
  if (!companyGstin) {
    cursorY -= 12;
    pdf.drawText(
      "Note: Issued as an official payment receipt. No GST/VAT has been charged.",
      MARGIN_X,
      cursorY,
      { fontSize: 7.2, gray: 0.38 }
    );
  }

  if (statusDisplay === "PENDING" || statusDisplay === "FAILED") {
    cursorY -= 12;
    const statusNote =
      statusDisplay === "FAILED"
        ? "Payment Failed: This transaction was not captured. No funds are confirmed paid for this order."
        : "Payment Pending: Awaiting final capture/confirmation from Razorpay. This is not a PAID receipt.";
    pdf.drawText(statusNote, MARGIN_X, cursorY, { fontSize: 7.4, bold: true, gray: 0.2 });
  }

  cursorY -= 22;

  // =========================================================================
  // 4. ADDITIONAL TRANSACTION DETAILS (only backend-available fields)
  // =========================================================================
  const detailsRows = [];
  if (invoice?.order_reference) detailsRows.push(["Order Reference", invoice.order_reference]);
  if (invoice?.razorpay_payment_id) detailsRows.push(["Razorpay Payment ID", invoice.razorpay_payment_id]);
  if (invoice?.razorpay_order_id) detailsRows.push(["Razorpay Order ID", invoice.razorpay_order_id]);
  if (invoice?.razorpay_subscription_id) {
    detailsRows.push(["Razorpay Subscription ID", invoice.razorpay_subscription_id]);
  }
  if (invoice?.payment_link_id) detailsRows.push(["Razorpay Payment Link ID", invoice.payment_link_id]);
  if (invoice?.transaction_reference) {
    detailsRows.push(["Transaction Reference", invoice.transaction_reference]);
  }
  if (invoice?.approval_status) {
    detailsRows.push(["Payment Confirmation Status", invoice.approval_status]);
  }
  if (isRefundDoc && refundEntry) {
    if (refundEntry.refund_id) detailsRows.push(["Razorpay Refund ID", refundEntry.refund_id]);
    if (refundEntry.status) detailsRows.push(["Refund Status", String(refundEntry.status).toUpperCase()]);
    if (refundEntry.created_at) {
      detailsRows.push(["Refund Processed At", formatDateUtcReadable(refundEntry.created_at)]);
    }
    if (invoice?.original_invoice_number || invoice?.invoice_number) {
      detailsRows.push([
        "Original Invoice Number",
        invoice.original_invoice_number || invoice.invoice_number,
      ]);
    }
  } else if (Array.isArray(invoice?.refunds) && invoice.refunds.length > 0) {
    const latest = invoice.refunds[invoice.refunds.length - 1];
    detailsRows.push([
      "Refund Summary",
      `${invoice.refunds.length} refund(s) recorded | Latest: ${latest.refund_id || "N/A"} (${String(
        latest.status || "processed"
      ).toUpperCase()})`,
    ]);
  }

  if (detailsRows.length > 0 && cursorY > BOTTOM_MARGIN + 40) {
    pdf.drawText("Additional Transaction Details", MARGIN_X, cursorY, {
      fontSize: 9.6,
      bold: true,
      gray: 0.08,
    });
    cursorY -= 5;
    pdf.drawLine(MARGIN_X, cursorY, rightX, cursorY, 0.5, 0.72);
    cursorY -= 12;

    const dtLabelW = 148;
    const dtValW = CONTENT_WIDTH - dtLabelW;
    for (const [label, value] of detailsRows) {
      if (cursorY < BOTTOM_MARGIN + 18) break;
      pdf.drawText(`${label}:`, MARGIN_X, cursorY, { fontSize: 7.8, bold: true, gray: 0.22 });
      const valLines = wrapText(String(value), dtValW, 7.8, false);
      for (const ln of valLines) {
        pdf.drawText(ln, MARGIN_X + dtLabelW, cursorY, { fontSize: 7.8, gray: 0.1 });
        cursorY -= 10.2;
      }
      cursorY -= 1.5;
    }
  }

  // =========================================================================
  // 5. FOOTER — Clean Minimal Traditional Print Footer
  // =========================================================================
  const footerLineY = 38;
  pdf.drawLine(MARGIN_X, footerLineY, rightX, footerLineY, 0.45, 0.76);
  pdf.drawText(
    `Thank you for your business. For billing support contact ${companySupport}.`,
    MARGIN_X,
    footerLineY - 11,
    { fontSize: 7.2, gray: 0.35 }
  );
  pdf.drawTextRight(
    `${companyBrand} - ${companyLegal}  |  Page 1 of 1`,
    rightX,
    footerLineY - 11,
    { fontSize: 7.2, gray: 0.35 }
  );
  pdf.drawText(
    `This is a computer-generated ${isRefundDoc ? "refund receipt" : "invoice / receipt"} and does not require a physical signature.`,
    MARGIN_X,
    footerLineY - 21,
    { fontSize: 6.7, gray: 0.48 }
  );

  return buildPdfDocument(pdf.toString(), {
    title: `${companyBrand} ${isRefundDoc ? "Refund Receipt" : "Invoice"} ${
      isRefundDoc && refundEntry?.refund_number
        ? refundEntry.refund_number
        : invoice?.invoice_number || ""
    }`.trim(),
    author: companyLegal,
    subject: `${companyBrand} Billing Document (${statusDisplay})`,
    createdAt: invoice?.created_at || Date.now(),
  });
}
