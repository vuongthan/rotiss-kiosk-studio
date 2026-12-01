// Rotiss Kiosk Design Studio - Frontend Logic (1024x600)
(() => {
  const CW = 1024;
  const CH = 600;

  let layout = null;
  let config = {};
  let mediaState = { title: "", artist: "", app: "", status: "Stopped", volume: 50, muted: false, thumbHash: "" };
  let weatherState = { ok: false, city: "Ho Chi Minh", temp: "--", desc: "Đang tải...", tempMin: "--", tempMax: "--", humidity: "--" };
  let selectedId = null;
  let activeTab = "templates";
  let scale = 1;
  let saveTimer = null;
  let undoStack = [];
  let justSwitchedTheme = false;
  let backupStore = { lastPreTheme: null, backups: [] };

  // --- Vietnamese Lunar Calendar (Ho Ngoc Duc algorithm, TZ=+7) ---
  function jdFromDate(dd, mm, yy) {
    const a = Math.floor((14 - mm) / 12);
    const y = yy + 4800 - a;
    const m = mm + 12 * a - 3;
    let jd = dd + Math.floor((153 * m + 2) / 5) + 365 * y + Math.floor(y / 4) - Math.floor(y / 100) + Math.floor(y / 400) - 32045;
    if (jd < 2299161) {
      jd = dd + Math.floor((153 * m + 2) / 5) + 365 * y + Math.floor(y / 4) - 32083;
    }
    return jd;
  }

  function getNewMoonDay(k, timeZone) {
    const T = k / 1236.85;
    const T2 = T * T;
    const T3 = T2 * T;
    const dr = Math.PI / 180;
    let Jd1 = 2415020.75933 + 29.53058868 * k + 0.0001178 * T2 - 0.000000155 * T3;
    Jd1 += 0.00033 * Math.sin((166.56 + 132.87 * T - 0.009173 * T2) * dr);
    const M = 359.2242 + 29.10535608 * k - 0.0000333 * T2 - 0.00000347 * T3;
    const Mpr = 306.0253 + 385.81691806 * k + 0.0107306 * T2 + 0.00001236 * T3;
    const F = 21.2964 + 390.67050646 * k - 0.0016528 * T2 - 0.00000239 * T3;
    let C1 = (0.1734 - 0.000393 * T) * Math.sin(M * dr) + 0.0021 * Math.sin(2 * dr * M);
    C1 -= 0.4068 * Math.sin(Mpr * dr) + 0.0161 * Math.sin(dr * 2 * Mpr);
    C1 -= 0.0004 * Math.sin(dr * 3 * Mpr);
    C1 += 0.0104 * Math.sin(dr * 2 * F) - 0.0051 * Math.sin(dr * (M + Mpr));
    C1 -= 0.0074 * Math.sin(dr * (M - Mpr)) + 0.0004 * Math.sin(dr * (2 * F + M));
    C1 -= 0.0004 * Math.sin(dr * (2 * F - M)) - 0.0006 * Math.sin(dr * (2 * F + Mpr));
    C1 += 0.0010 * Math.sin(dr * (2 * F - Mpr)) + 0.0005 * Math.sin(dr * (2 * Mpr + M));
    const deltat = T < -11 ? (0.001 + 0.000839 * T + 0.0002261 * T2 - 0.00000845 * T3 - 0.000000081 * T * T3)
      : (-0.000278 + 0.000265 * T + 0.000262 * T2);
    return Math.floor(Jd1 + C1 - deltat + 0.5 + timeZone / 24);
  }

  function getSunLongitude(jdn, timeZone) {
    const T = (jdn - 2451545.5 - timeZone / 24) / 36525;
    const T2 = T * T;
    const dr = Math.PI / 180;
    const M = 357.52910 + 35999.05030 * T - 0.0001559 * T2 - 0.00000048 * T * T2;
    const L0 = 280.46645 + 36000.76983 * T + 0.0003032 * T2;
    let DL = (1.914600 - 0.004817 * T - 0.000014 * T2) * Math.sin(dr * M);
    DL += (0.019993 - 0.000101 * T) * Math.sin(dr * 2 * M) + 0.000290 * Math.sin(dr * 3 * M);
    let L = (L0 + DL) * dr;
    L = L - Math.PI * 2 * Math.floor(L / (Math.PI * 2));
    return Math.floor((L / Math.PI) * 6);
  }

  function getLunarMonth11(yy, timeZone) {
    const off = jdFromDate(31, 12, yy) - 2415021;
    const k = Math.floor(off / 29.530588853);
    let nm = getNewMoonDay(k, timeZone);
    if (getSunLongitude(nm, timeZone) >= 9) nm = getNewMoonDay(k - 1, timeZone);
    return nm;
  }

  function getLeapMonthOffset(a11, timeZone) {
    const k = Math.floor((a11 - 2415021.076998695) / 29.530588853 + 0.5);
    let last = 0, i = 1;
    let arc = getSunLongitude(getNewMoonDay(k + i, timeZone), timeZone);
    do {
      last = arc;
      i++;
      arc = getSunLongitude(getNewMoonDay(k + i, timeZone), timeZone);
    } while (arc !== last && i < 14);
    return i - 1;
  }

  function solarToLunar(dd, mm, yy) {
    const tz = 7;
    const dayNumber = jdFromDate(dd, mm, yy);
    const k = Math.floor((dayNumber - 2415021.076998695) / 29.530588853);
    let monthStart = getNewMoonDay(k + 1, tz);
    if (monthStart > dayNumber) monthStart = getNewMoonDay(k, tz);
    let a11 = getLunarMonth11(yy, tz);
    let b11 = a11;
    let lunarYear;
    if (a11 >= monthStart) {
      lunarYear = yy;
      a11 = getLunarMonth11(yy - 1, tz);
    } else {
      lunarYear = yy + 1;
      b11 = getLunarMonth11(yy + 1, tz);
    }
    const lunarDay = dayNumber - monthStart + 1;
    const diff = Math.floor((monthStart - a11) / 29);
    let lunarLeap = 0;
    let lunarMonth = diff + 11;
    if (b11 - a11 > 365) {
      const leapMonthDiff = getLeapMonthOffset(a11, tz);
      if (diff >= leapMonthDiff) {
        lunarMonth = diff + 10;
        if (diff === leapMonthDiff) lunarLeap = 1;
      }
    }
    if (lunarMonth > 12) lunarMonth -= 12;
    if (lunarMonth >= 11 && diff < 4) lunarYear -= 1;
    return { day: lunarDay, month: lunarMonth, year: lunarYear, leap: lunarLeap };
  }

  // --- Themes & Presets ---
  const THEMES = [
    {
      id: "liquid-glass",
      name: "Liquid Glass Prism",
      desc: "Kính lỏng trong suốt phản xạ ánh sáng lăng trụ (Khóa chuẩn)",
      previewBg: "linear-gradient(135deg, #dbeafe, #67e8f9 45%, #7c3aed)",
      previewText: "#0f172a",
      themeStyle: "liquid",
      lockedByDefault: true,
      background: { mode: "liquid_prism", color: "#dbe6f2", color2: "#5d7690", dim: 0, pixelShift: true },
      cardBg: "#ffffff", cardOpacity: 0.35, text: "#0f172a", accent: "#0284c7",
      clockStyle: "flip", calStyle: "month_lunar", radius: 24,
      fixedWidgets: [
        { id: "w_clock", type: "clock", style: "flip", x: 24, y: 24, w: 432, h: 196, bgColor: "#ffffff", bgOpacity: 0.35, textColor: "#0f172a", accentColor: "#0284c7", borderRadius: 24, fontFamily: "sans", fontScale: 1.0, props: { showSeconds: true, use24h: true, showLunar: true, flipOpacity: 0.45 } },
        { id: "w_weather", type: "weather", style: "card", x: 24, y: 240, w: 432, h: 158, bgColor: "#ffffff", bgOpacity: 0.35, textColor: "#0f172a", accentColor: "#0284c7", borderRadius: 24, fontFamily: "sans", fontScale: 1.0, props: { city: "Ha noi" } },
        { id: "w_media", type: "media", style: "win_smtc", x: 24, y: 418, w: 432, h: 158, bgColor: "#ffffff", bgOpacity: 0.35, textColor: "#0f172a", accentColor: "#0284c7", borderRadius: 24, fontFamily: "sans", fontScale: 1.0, props: { showVolume: true } },
        { id: "w_calendar", type: "calendar", style: "month_lunar", x: 478, y: 24, w: 522, h: 552, bgColor: "#ffffff", bgOpacity: 0.35, textColor: "#0f172a", accentColor: "#2563eb", borderRadius: 26, fontFamily: "sans", fontScale: 1.0, props: { showLunar: true, weekStartMonday: true } },
      ],
    },
    {
      id: "liquid-glass-2",
      name: "Liquid Glass 2 (PNG siêu nhẹ)",
      desc: "Kính mờ render sẵn PNG 9-slice — khung/nút đều là ảnh, máy yếu không phải blur/bóng runtime",
      previewBg: "linear-gradient(135deg, #eef1f6, #cfd6e2)",
      previewText: "#0f172a",
      themeStyle: "liquid2",
      lockedByDefault: true,
      background: { mode: "gradient", color: "#e9edf3", color2: "#d4dbe6", dim: 0, pixelShift: true },
      cardBg: "#ffffff", cardOpacity: 0.34, text: "#0f172a", accent: "#2563eb",
      clockStyle: "flip", calStyle: "month_lunar", radius: 26,
      fixedWidgets: [
        { id: "w_clock", type: "clock", style: "flip", x: 24, y: 24, w: 432, h: 196, bgColor: "#ffffff", bgOpacity: 0.34, textColor: "#0f172a", accentColor: "#2563eb", borderRadius: 26, fontFamily: "sans", fontScale: 1.0, props: { showSeconds: true, use24h: true, showLunar: true, flipOpacity: 0.4 } },
        { id: "w_weather", type: "weather", style: "card", x: 24, y: 240, w: 432, h: 158, bgColor: "#ffffff", bgOpacity: 0.34, textColor: "#0f172a", accentColor: "#2563eb", borderRadius: 26, fontFamily: "sans", fontScale: 1.0, props: { city: "Ha noi" } },
        { id: "w_media", type: "media", style: "win_smtc", x: 24, y: 418, w: 432, h: 158, bgColor: "#ffffff", bgOpacity: 0.34, textColor: "#0f172a", accentColor: "#2563eb", borderRadius: 26, fontFamily: "sans", fontScale: 1.0, props: { showVolume: true } },
        { id: "w_calendar", type: "calendar", style: "month_lunar", x: 478, y: 24, w: 522, h: 552, bgColor: "#ffffff", bgOpacity: 0.34, textColor: "#0f172a", accentColor: "#2563eb", borderRadius: 26, fontFamily: "sans", fontScale: 1.0, props: { showLunar: true, weekStartMonday: true } },
      ],
    },
    {
      id: "soft-neumorph",
      name: "Tactile Neumorph Light",
      desc: "Nổi 3D sáng mịn kiểu mẫu UI (Khóa chuẩn toàn màn)",
      previewBg: "linear-gradient(135deg, #eef0f4, #cfd5df)",
      previewText: "#1f242d",
      themeStyle: "neumorph",
      lockedByDefault: true,
      background: { mode: "gradient", color: "#eaecf0", color2: "#dde1e7", dim: 0, pixelShift: true },
      cardBg: "#e6e8ec", cardOpacity: 1.0, text: "#1f242d", accent: "#2563eb",
      clockStyle: "flip", calStyle: "month_lunar", radius: 22,
      fixedWidgets: [
        { id: "w_clock", type: "clock", style: "flip", x: 24, y: 24, w: 432, h: 196, bgColor: "#e6e8ec", bgOpacity: 1, textColor: "#1f242d", accentColor: "#2563eb", borderRadius: 22, fontFamily: "sans", fontScale: 1.0, props: { showSeconds: true, use24h: true, showLunar: true, flipOpacity: 1 } },
        { id: "w_weather", type: "weather", style: "card", x: 24, y: 242, w: 432, h: 158, bgColor: "#e6e8ec", bgOpacity: 1, textColor: "#1f242d", accentColor: "#2563eb", borderRadius: 22, fontFamily: "sans", fontScale: 1.0, props: { city: "Ha noi" } },
        { id: "w_media", type: "media", style: "win_smtc", x: 24, y: 422, w: 432, h: 154, bgColor: "#e6e8ec", bgOpacity: 1, textColor: "#1f242d", accentColor: "#2563eb", borderRadius: 22, fontFamily: "sans", fontScale: 1.0, props: { showVolume: true } },
        { id: "w_calendar", type: "calendar", style: "month_lunar", x: 478, y: 24, w: 522, h: 552, bgColor: "#e6e8ec", bgOpacity: 1, textColor: "#1f242d", accentColor: "#2563eb", borderRadius: 24, fontFamily: "sans", fontScale: 1.0, props: { showLunar: true, weekStartMonday: true } },
      ],
    },
    {
      id: "retro-paper",
      name: "Retro Grid Paper LCD",
      desc: "Giấy kẻ ô ly cổ điển + Icon pixel & thanh khối LCD (Khóa chuẩn)",
      previewBg: "repeating-linear-gradient(0deg, #cec5b3 0 10px, #bab09c 10px 11px)",
      previewText: "#242019",
      themeStyle: "retro",
      lockedByDefault: true,
      background: { mode: "retro_grid", color: "#cec5b3", color2: "#b8ae9a", dim: 0, pixelShift: true },
      cardBg: "#cec5b3", cardOpacity: 0, text: "#242019", accent: "#242019",
      clockStyle: "flip", calStyle: "month_lunar", radius: 2,
      fixedWidgets: [
        { id: "w_clock", type: "clock", style: "flip", x: 20, y: 20, w: 454, h: 174, bgColor: "#cec5b3", bgOpacity: 0, textColor: "#242019", accentColor: "#242019", borderRadius: 2, fontFamily: "mono", fontScale: 1.0, props: { showSeconds: true, use24h: true, showLunar: true, flipOpacity: 0 } },
        { id: "w_weather", type: "weather", style: "card", x: 20, y: 206, w: 454, h: 212, bgColor: "#cec5b3", bgOpacity: 0, textColor: "#242019", accentColor: "#242019", borderRadius: 2, fontFamily: "mono", fontScale: 1.0, props: { city: "Ha noi" } },
        { id: "w_media", type: "media", style: "win_smtc", x: 20, y: 430, w: 454, h: 150, bgColor: "#cec5b3", bgOpacity: 0, textColor: "#242019", accentColor: "#242019", borderRadius: 2, fontFamily: "mono", fontScale: 1.0, props: { showVolume: true } },
        { id: "w_calendar", type: "calendar", style: "month_lunar", x: 488, y: 20, w: 516, h: 560, bgColor: "#cec5b3", bgOpacity: 0, textColor: "#242019", accentColor: "#242019", borderRadius: 2, fontFamily: "mono", fontScale: 1.0, props: { showLunar: true, weekStartMonday: true } },
      ],
    },
    {
      id: "midnight-ocean",
      name: "Midnight Ocean",
      desc: "Nền sóng biển tối dịu mắt + Flip Clock",
      previewBg: "linear-gradient(135deg, #09111e, #1d4ed8)",
      themeStyle: "default",
      lockedByDefault: false,
      background: { mode: "ocean", color: "#09111e", color2: "#13294b", dim: 0.2, pixelShift: true },
      cardBg: "#0f172a", cardOpacity: 0.78, text: "#f8fafc", accent: "#38bdf8",
      clockStyle: "flip", calStyle: "month_lunar", radius: 18
    },
    {
      id: "starlight-dark",
      name: "Starlight Falling",
      desc: "Sao rơi nhẹ bảo vệ màn hình + Analog",
      previewBg: "linear-gradient(135deg, #090a14, #312e81)",
      themeStyle: "default",
      lockedByDefault: false,
      background: { mode: "starfall", color: "#070913", color2: "#1e1b4b", dim: 0.15, pixelShift: true },
      cardBg: "#131629", cardOpacity: 0.75, text: "#f1f5f9", accent: "#a78bfa",
      clockStyle: "analog", calStyle: "month_lunar", radius: 20
    },
    {
      id: "canva-clean",
      name: "Canva Blue Cream",
      desc: "Sáng sạch giống mẫu Canva lịch tháng",
      previewBg: "linear-gradient(135deg, #0b3964 40%, #f1f5f9 40%)",
      themeStyle: "default",
      lockedByDefault: false,
      background: { mode: "gradient", color: "#0b3964", color2: "#1e40af", dim: 0.05, pixelShift: true },
      cardBg: "#f8fafc", cardOpacity: 0.94, text: "#0f172a", accent: "#2563eb",
      clockStyle: "digital", calStyle: "month_lunar", radius: 16
    },
    {
      id: "warm-espresso",
      name: "Warm Desk Cozy",
      desc: "Tông ấm dịu ban đêm + Đồng hồ lật",
      previewBg: "linear-gradient(135deg, #1c1410, #7c2d12)",
      themeStyle: "default",
      lockedByDefault: false,
      background: { mode: "ocean", color: "#1a120e", color2: "#431407", dim: 0.2, pixelShift: true },
      cardBg: "#261a14", cardOpacity: 0.80, text: "#fef3c7", accent: "#f59e0b",
      clockStyle: "flip", calStyle: "month_lunar", radius: 18
    }
  ];

  // --- Helpers ---
  function friendlyApp(appId) {
    if (!appId) return "Windows Media";
    const lo = appId.toLowerCase();
    if (lo.includes("308046b0af4a39cb") || lo.includes("firefox")) return "Firefox";
    if (lo.includes("chrome")) return "Google Chrome";
    if (lo.includes("msedge") || lo.includes("edge")) return "Microsoft Edge";
    if (lo.includes("spotify")) return "Spotify";
    return appId.split("!").pop().replace(".exe", "");
  }

  function hexToRgba(hex, op) {
    const h = (hex || "#0f172a").replace("#", "");
    const n = parseInt(h.length === 3 ? h.split("").map(c => c + c).join("") : h, 16);
    const r = (n >> 16) & 255, g = (n >> 8) & 255, b = n & 255;
    return `rgba(${r}, ${g}, ${b}, ${op ?? 0.78})`;
  }

  function fontCss(fam) {
    if (fam === "serif") return "Georgia, 'Times New Roman', serif";
    if (fam === "mono") return "Consolas, 'Courier New', monospace";
    if (fam === "condensed") return "'Arial Narrow', 'Segoe UI', sans-serif";
    return "'Segoe UI', system-ui, sans-serif";
  }

  const SNAP_THRESH = 9;

  function collectSnapTargets(excludeId) {
    const vTargets = [
      { pos: 0, spanMin: 0, spanMax: CH, kind: "canvas", weight: 2 },
      { pos: 24, spanMin: 0, spanMax: CH, kind: "margin", weight: 2 },
      { pos: CW / 2, spanMin: 0, spanMax: CH, kind: "canvas-center", weight: 1 },
      { pos: CW - 24, spanMin: 0, spanMax: CH, kind: "margin", weight: 2 },
      { pos: CW, spanMin: 0, spanMax: CH, kind: "canvas", weight: 2 },
    ];
    const hTargets = [
      { pos: 0, spanMin: 0, spanMax: CW, kind: "canvas", weight: 2 },
      { pos: 24, spanMin: 0, spanMax: CW, kind: "margin", weight: 2 },
      { pos: CH / 2, spanMin: 0, spanMax: CW, kind: "canvas-center", weight: 1 },
      { pos: CH - 24, spanMin: 0, spanMax: CW, kind: "margin", weight: 2 },
      { pos: CH, spanMin: 0, spanMax: CW, kind: "canvas", weight: 2 },
    ];
    const sizeTargets = [];
    for (const o of (layout?.widgets || [])) {
      if (!o || o.id === excludeId) continue;
      vTargets.push({ pos: o.x, spanMin: o.y, spanMax: o.y + o.h, kind: "widget-edge", weight: 0 });
      vTargets.push({ pos: o.x + o.w, spanMin: o.y, spanMax: o.y + o.h, kind: "widget-edge", weight: 0 });
      vTargets.push({ pos: Math.round(o.x + o.w / 2), spanMin: o.y, spanMax: o.y + o.h, kind: "widget-center", weight: 1 });
      hTargets.push({ pos: o.y, spanMin: o.x, spanMax: o.x + o.w, kind: "widget-edge", weight: 0 });
      hTargets.push({ pos: o.y + o.h, spanMin: o.x, spanMax: o.x + o.w, kind: "widget-edge", weight: 0 });
      hTargets.push({ pos: Math.round(o.y + o.h / 2), spanMin: o.x, spanMax: o.x + o.w, kind: "widget-center", weight: 1 });
      sizeTargets.push({ id: o.id, x: o.x, y: o.y, w: o.w, h: o.h });
    }
    return { vTargets, hTargets, sizeTargets };
  }

  function findClosestSnap(val, targets, thresh = SNAP_THRESH) {
    let best = null;
    let bestScore = Infinity;
    for (const t of targets) {
      const dist = Math.abs(val - t.pos);
      if (dist <= thresh) {
        const score = dist + (t.weight || 0) * 1.5;
        if (score < bestScore) {
          bestScore = score;
          best = t;
        }
      }
    }
    return best;
  }

  function clearSnapGuides() {
    const svg = document.getElementById("snapGuidesLayer");
    if (svg) svg.innerHTML = "";
  }

  function renderSnapGuides(vGuides, hGuides, sizeMatches) {
    const svg = document.getElementById("snapGuidesLayer");
    if (!svg) return;
    const parts = [];
    for (const g of vGuides) {
      const y1 = Math.max(0, Math.round(g.y1));
      const y2 = Math.min(CH, Math.round(g.y2));
      const col = g.kind.includes("center") ? "#38bdf8" : "#fb7185";
      parts.push(`<line x1="${g.pos}" y1="${y1}" x2="${g.pos}" y2="${y2}" stroke="rgba(15,23,42,0.72)" stroke-width="3" stroke-dasharray="5 4"/>`);
      parts.push(`<line x1="${g.pos}" y1="${y1}" x2="${g.pos}" y2="${y2}" stroke="${col}" stroke-width="1.6" stroke-dasharray="5 4"/>`);
    }
    for (const g of hGuides) {
      const x1 = Math.max(0, Math.round(g.x1));
      const x2 = Math.min(CW, Math.round(g.x2));
      const col = g.kind.includes("center") ? "#38bdf8" : "#fb7185";
      parts.push(`<line x1="${x1}" y1="${g.pos}" x2="${x2}" y2="${g.pos}" stroke="rgba(15,23,42,0.72)" stroke-width="3" stroke-dasharray="5 4"/>`);
      parts.push(`<line x1="${x1}" y1="${g.pos}" x2="${x2}" y2="${g.pos}" stroke="${col}" stroke-width="1.6" stroke-dasharray="5 4"/>`);
    }
    for (const sm of sizeMatches) {
      if (sm.axis === "w") {
        for (const box of [sm.selfBox, sm.refBox]) {
          const y = Math.min(CH - 8, box.y + box.h + 7);
          parts.push(`<line x1="${box.x}" y1="${y}" x2="${box.x + box.w}" y2="${y}" stroke="#22d3ee" stroke-width="1.8"/>`);
          parts.push(`<line x1="${box.x}" y1="${y - 4}" x2="${box.x}" y2="${y + 4}" stroke="#22d3ee" stroke-width="1.8"/>`);
          parts.push(`<line x1="${box.x + box.w}" y1="${y - 4}" x2="${box.x + box.w}" y2="${y + 4}" stroke="#22d3ee" stroke-width="1.8"/>`);
        }
      } else {
        for (const box of [sm.selfBox, sm.refBox]) {
          const x = Math.min(CW - 8, box.x + box.w + 7);
          parts.push(`<line x1="${x}" y1="${box.y}" x2="${x}" y2="${box.y + box.h}" stroke="#22d3ee" stroke-width="1.8"/>`);
          parts.push(`<line x1="${x - 4}" y1="${box.y}" x2="${x + 4}" y2="${box.y}" stroke="#22d3ee" stroke-width="1.8"/>`);
          parts.push(`<line x1="${x - 4}" y1="${box.y + box.h}" x2="${x + 4}" y2="${box.y + box.h}" stroke="#22d3ee" stroke-width="1.8"/>`);
        }
      }
    }
    svg.innerHTML = parts.join("");
  }

  function setStatus(msg) {
    document.getElementById("statusText").textContent = msg;
  }

  function cleanLayoutClone(obj) {
    return JSON.parse(JSON.stringify(obj || {}, (k, v) => (k.startsWith("_") ? undefined : v)));
  }

  function formatBackupTime(tsSec) {
    if (!tsSec) return "";
    const d = new Date(tsSec * 1000);
    return `${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}:${String(d.getSeconds()).padStart(2, "0")} ${String(d.getDate()).padStart(2, "0")}/${String(d.getMonth() + 1).padStart(2, "0")}`;
  }

  function updateBackupActionButtons() {
    const btnUndo = document.getElementById("btnUndoUi");
    const btnRes = document.getElementById("btnRestorePreTheme");
    if (btnUndo) btnUndo.disabled = undoStack.length === 0;
    if (btnRes) {
      const hasPre = !!(backupStore.lastPreTheme && backupStore.lastPreTheme.layout);
      const hasList = Array.isArray(backupStore.backups) && backupStore.backups.length > 0;
      btnRes.disabled = !hasPre && !hasList;
      btnRes.textContent = hasPre ? "↺ Quay về trước Theme" : "↺ Khôi phục Backup";
    }
  }

  function pushUndoSnapshot(isThemeSwitch = false, customSnap = null) {
    if (!layout) return;
    const snap = customSnap || cleanLayoutClone(layout);
    const snapJson = JSON.stringify(snap);
    if (undoStack.length === 0 || JSON.stringify(undoStack[undoStack.length - 1]) !== snapJson) {
      undoStack.push(snap);
      if (undoStack.length > 20) undoStack.shift();
    }
    try { localStorage.setItem("rotiss_last_unsaved_ui", snapJson); } catch {}
    if (!isThemeSwitch) justSwitchedTheme = false;
    updateBackupActionButtons();
  }

  async function loadBackups() {
    try {
      const res = await fetch("/api/backups");
      const j = await res.json();
      if (j && j.ok) {
        backupStore = { lastPreTheme: j.lastPreTheme || null, backups: j.backups || [] };
      }
    } catch {}
    updateBackupActionButtons();
    if (activeTab === "templates") renderDrawer();
  }

  async function createBackup(name, kind = "manual", targetLayout = null) {
    const snap = cleanLayoutClone(targetLayout || layout);
    const ts = Math.floor(Date.now() / 1000);
    try {
      const res = await fetch("/api/backup", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ name, kind, layout: snap }),
      });
      const j = await res.json();
      if (j && j.ok) {
        backupStore = { lastPreTheme: j.lastPreTheme || null, backups: j.backups || [] };
        updateBackupActionButtons();
        if (activeTab === "templates") renderDrawer();
        return j.entry;
      }
    } catch {}
    const localEntry = { id: `local_${ts}`, name, kind, createdAt: ts, widgetCount: (snap.widgets || []).length, layout: snap };
    if (kind === "pre_theme") backupStore.lastPreTheme = localEntry;
    else backupStore.backups.unshift(localEntry);
    updateBackupActionButtons();
    if (activeTab === "templates") renderDrawer();
    return localEntry;
  }

  function applyRestoredLayout(nextLayout, statusMsg) {
    if (!nextLayout || !Array.isArray(nextLayout.widgets)) return;
    pushUndoSnapshot(false);
    layout = cleanLayoutClone(nextLayout);
    selectedId = null;
    justSwitchedTheme = false;
    renderCanvasWidgets();
    renderToolbar();
    renderDrawer();
    scheduleSaveDraft();
    setStatus(statusMsg);
  }

  async function restoreBackupById(id) {
    try {
      const res = await fetch("/api/restore", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ id }),
      });
      const j = await res.json();
      if (j && j.ok && j.layout) {
        applyRestoredLayout(j.layout, `✅ Đã khôi phục "${j.entry?.name || "Backup"}" — Bấm UPDATE UI nếu muốn đẩy xuống màn hình.`);
        return;
      }
    } catch {}
    const entry = id === "pre_theme" ? backupStore.lastPreTheme : (backupStore.backups || []).find(x => x.id === id);
    if (entry?.layout) {
      applyRestoredLayout(entry.layout, `✅ Đã khôi phục "${entry.name}".`);
    } else {
      setStatus("Không tìm thấy bản backup để khôi phục.");
    }
  }

  function undoUiChange() {
    if (undoStack.length === 0) return;
    const prev = undoStack.pop();
    layout = cleanLayoutClone(prev);
    selectedId = null;
    justSwitchedTheme = false;
    renderCanvasWidgets();
    renderToolbar();
    renderDrawer();
    scheduleSaveDraft();
    updateBackupActionButtons();
    setStatus(`↩ Đã hoàn tác (còn ${undoStack.length} bước trong lịch sử).`);
  }

  async function pullDeviceLayoutToStudio(alsoSaveBackup = true) {
    const ip = document.getElementById("deviceIpInput")?.value?.trim() || "";
    setStatus("Đang lấy giao diện đang chạy trên màn hình Android...");
    try {
      const res = await fetch(`/api/device_layout?ip=${encodeURIComponent(ip)}`);
      const j = await res.json();
      if (j && j.ok && j.layout) {
        if (alsoSaveBackup) {
          await createBackup(`Màn hình Android (${formatBackupTime(Math.floor(Date.now() / 1000)).slice(0, 8)})`, "manual", j.layout);
        }
        applyRestoredLayout(j.layout, "✅ Đã lấy & backup giao diện đang hiển thị trên màn hình Android!");
      } else {
        setStatus("⚠️ Không lấy được layout từ thiết bị (hãy UPDATE APK mới hoặc kiểm tra kết nối Connect).");
      }
    } catch {
      setStatus("⚠️ Lỗi kết nối khi lấy layout từ thiết bị.");
    }
  }

  function scheduleSaveDraft() {
    clearTimeout(saveTimer);
    saveTimer = setTimeout(async () => {
      try {
        await fetch("/api/layout", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(layout),
        });
      } catch {}
    }, 400);
  }

  // --- Scale 1024x600 Canvas to Fit Stage ---
  function fitCanvas() {
    const stage = document.getElementById("canvasStage");
    const wrap = document.getElementById("canvasFrameWrap");
    const c1024 = document.getElementById("canvas1024");
    const availW = Math.max(320, stage.clientWidth - 40);
    const availH = Math.max(200, stage.clientHeight - 40);
    scale = Math.min(availW / CW, availH / CH, 1.1);
    wrap.style.width = Math.round(CW * scale) + "px";
    wrap.style.height = Math.round(CH * scale) + "px";
    c1024.style.transform = `scale(${scale})`;
    document.getElementById("zoomLabel").textContent = `Tỉ lệ: ${Math.round(scale * 100)}%`;
  }

  // --- Background Animation Preview (Ocean / Starfall / Gradient / Blur Pan) ---
  let stars = Array.from({ length: 42 }, () => ({
    x: Math.random() * CW,
    y: Math.random() * CH,
    r: 0.8 + Math.random() * 1.8,
    vx: -0.35 - Math.random() * 0.5,
    vy: 0.5 + Math.random() * 0.9,
    a: 0.35 + Math.random() * 0.65,
  }));
  let animStartMs = performance.now();

  function renderBackgroundLoop() {
    const elapsedSec = (performance.now() - animStartMs) / 1000;
    if (layout && layout.background) {
      const bg = layout.background;
      const cvs = document.getElementById("bgCanvas");
      const ctx = cvs.getContext("2d");
      const imgEl = document.getElementById("bgImagePreview");
      const dimEl = document.getElementById("bgDimOverlay");
      dimEl.style.background = `rgba(0,0,0,${bg.dim ?? 0.25})`;

      if ((bg.mode === "image" || bg.mode === "image_blur_pan") && bg.imageName) {
        const targetSrc = bg.mode === "image_blur_pan"
          ? `/assets/${bg.imageName}_blur.jpg`
          : `/assets/${bg.imageName}_sharp.jpg`;
        if (!imgEl.dataset.srcName || imgEl.dataset.srcName !== targetSrc) {
          imgEl.dataset.srcName = targetSrc;
          imgEl.src = targetSrc;
        }
        imgEl.style.display = "block";
        imgEl.classList.toggle("pan", bg.mode === "image_blur_pan");
        ctx.fillStyle = bg.color || "#09111e";
        ctx.fillRect(0, 0, CW, CH);
      } else {
        imgEl.style.display = "none";
        const grad = ctx.createLinearGradient(0, 0, CW, CH);
        grad.addColorStop(0, bg.color || "#09111e");
        grad.addColorStop(1, bg.color2 || bg.color || "#13294b");
        ctx.fillStyle = grad;
        ctx.fillRect(0, 0, CW, CH);

        if (bg.mode === "liquid_prism") {
          const wImg = renderBackgroundLoop._wImg || (renderBackgroundLoop._wImg = (() => {
            const im = new Image();
            im.src = "/liquid_water_bg.jpg";
            return im;
          })());
          const gImg = renderBackgroundLoop._gImg || (renderBackgroundLoop._gImg = (() => {
            const im = new Image();
            im.src = "/liquid_glass_overlay.png";
            return im;
          })());
          if (wImg.complete && wImg.naturalWidth > 0) {
            const sc = 1.12 + 0.03 * Math.sin(elapsedSec * 0.22);
            const px = 32 * Math.sin(elapsedSec * 0.16);
            const py = 18 * Math.cos(elapsedSec * 0.13);
            const base = Math.max(CW / wImg.naturalWidth, CH / wImg.naturalHeight) * sc;
            const dw = wImg.naturalWidth * base;
            const dh = wImg.naturalHeight * base;
            ctx.drawImage(wImg, (CW - dw) / 2 + px, (CH - dh) / 2 + py, dw, dh);
          }
          if (gImg.complete && gImg.naturalWidth > 0) {
            ctx.drawImage(gImg, 0, 0, CW, CH);
          }
        } else if (bg.mode === "retro_grid") {
          ctx.fillStyle = bg.color || "#cec5b3";
          ctx.fillRect(0, 0, CW, CH);
          ctx.strokeStyle = "rgba(115, 106, 90, 0.24)";
          ctx.lineWidth = 1;
          ctx.beginPath();
          for (let gx = 0; gx <= CW; gx += 16) {
            ctx.moveTo(gx + 0.5, 0);
            ctx.lineTo(gx + 0.5, CH);
          }
          for (let gy = 0; gy <= CH; gy += 16) {
            ctx.moveTo(0, gy + 0.5);
            ctx.lineTo(CW, gy + 0.5);
          }
          ctx.stroke();
        } else if (bg.mode === "ocean") {
          // Original 3-wave close-stacked out-of-phase cluster, rising seamlessly at 600px / 60s (10 px/s)
          const phase = (elapsedSec * 10.0) % 1000.0;
          const bandH = 220;
          for (let pass = 0; pass < 2; pass++) {
            const groupY = 660 - ((phase + pass * 500) % 1000);
            if (groupY + 84 + bandH < -20 || groupY - 30 > CH + 20) continue;
            for (let layer = 0; layer < 3; layer++) {
              const baseY = groupY + layer * 42;
              const amp = 18 + layer * 7;
              const freq = 0.0045 - layer * 0.0008;
              const hSpeed = elapsedSec * (0.55 + layer * 0.22) + layer * 1.4;
              const tailY = baseY + bandH;
              ctx.beginPath();
              for (let x = 0; x <= CW; x += 24) {
                const y = baseY + Math.sin(x * freq + hSpeed) * amp + Math.cos(x * freq * 0.5 - hSpeed * 0.6) * (amp * 0.4);
                if (x === 0) ctx.moveTo(x, y);
                else ctx.lineTo(x, y);
              }
              ctx.lineTo(CW, tailY);
              ctx.lineTo(0, tailY);
              ctx.closePath();
              const a = 0.09 + layer * 0.045;
              const wg = ctx.createLinearGradient(0, baseY - amp, 0, tailY);
              wg.addColorStop(0, `rgba(56, 189, 248, ${a})`);
              wg.addColorStop(0.55, `rgba(56, 189, 248, ${(a * 0.55).toFixed(3)})`);
              wg.addColorStop(1, "rgba(56, 189, 248, 0)");
              ctx.fillStyle = wg;
              ctx.fill();
            }
          }
        } else if (bg.mode === "starfall") {
          for (const st of stars) {
            st.x += st.vx;
            st.y += st.vy;
            if (st.y > CH + 10 || st.x < -10) {
              st.x = Math.random() * (CW + 150);
              st.y = -8;
            }
            ctx.beginPath();
            ctx.arc(st.x, st.y, st.r, 0, Math.PI * 2);
            ctx.fillStyle = `rgba(226, 232, 240, ${st.a})`;
            ctx.fill();
          }
        }
      }
    }
    renderWeatherCanvases(elapsedSec);
    requestAnimationFrame(renderBackgroundLoop);
  }

  // --- Weather Card Canvas FX (Real-Time Sun <-> Moon + Temp Tint + Rain + Lightning) ---
  let wxPreviewHour = null;
  let wxDrops = Array.from({ length: 26 }, () => ({
    x: 0.28 + Math.random() * 0.76,
    y: Math.random(),
    len: 10 + Math.random() * 14,
    speed: 0.025 + Math.random() * 0.02,
  }));
  const wxStars = Array.from({ length: 16 }, (_, i) => ({
    x: 0.42 + ((i * 73) % 54) / 100,
    y: 0.10 + ((i * 41) % 58) / 100,
    r: 0.9 + (i % 3) * 0.55,
    spd: 1.3 + (i % 4) * 0.55,
    ph: i * 1.1,
  }));
  let wxNextLightning = 0;
  let wxLightningStart = 0;
  let wxBoltX = 0.75;

  function smoothstep(e0, e1, x) {
    const t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0 || 1)));
    return t * t * (3 - 2 * t);
  }

  function getSkyPhase(wx) {
    let hr;
    if (wxPreviewHour !== null && Number.isFinite(wxPreviewHour)) {
      hr = wxPreviewHour;
    } else {
      const now = new Date();
      hr = now.getHours() + now.getMinutes() / 60 + now.getSeconds() / 3600 + now.getMilliseconds() / 3600000;
    }
    const sr = Number.isFinite(Number(wx?.sunriseHour)) ? Number(wx.sunriseHour) : 6.0;
    const ss = Number.isFinite(Number(wx?.sunsetHour)) ? Number(wx.sunsetHour) : 18.0;
    const dawnProg = smoothstep(sr - 0.65, sr + 0.55, hr); // 0=night, 1=day
    const duskProg = smoothstep(ss - 0.55, ss + 0.65, hr); // 0=day, 1=night
    const nightMix = hr < 12 ? (1 - dawnProg) : duskProg;
    const twilight = hr < 12 ? Math.sin(Math.PI * dawnProg) : Math.sin(Math.PI * duskProg);
    return { nightMix, twilight, hr, sr, ss };
  }

  function lerpRgb(a, b, t) {
    const k = Math.max(0, Math.min(1, t));
    return [
      Math.round(a[0] + (b[0] - a[0]) * k),
      Math.round(a[1] + (b[1] - a[1]) * k),
      Math.round(a[2] + (b[2] - a[2]) * k),
    ];
  }

  function getWeatherThemeRgb(tempVal, icon, nightMix, twilight) {
    let tempTint;
    if (tempVal < 10) tempTint = [56, 189, 248];
    else if (tempVal < 20) tempTint = lerpRgb([56, 189, 248], [250, 224, 107], (tempVal - 10) / 10);
    else if (tempVal < 30) tempTint = lerpRgb([253, 224, 71], [250, 204, 21], (tempVal - 20) / 10);
    else if (tempVal <= 40) tempTint = lerpRgb([250, 204, 21], [249, 115, 22], (tempVal - 30) / 10);
    else tempTint = [239, 68, 34];

    let base;
    if (icon === "rain") base = { card: tempVal < 10 ? [56, 189, 248] : [59, 130, 246], glow: [96, 165, 250] };
    else if (icon === "storm") base = { card: [67, 56, 202], glow: [129, 140, 248] };
    else if (icon === "fog" || icon === "cloudy") base = { card: lerpRgb([148, 163, 184], tempTint, 0.45), glow: tempTint };
    else if (icon === "partly_cloudy") {
      const c = tempVal < 10 ? tempTint : lerpRgb([253, 230, 138], tempTint, 0.65);
      base = { card: c, glow: c };
    } else {
      base = { card: tempTint, glow: tempTint };
    }

    if (icon !== "rain" && icon !== "storm") {
      // Warm coral-orange glow at sunrise/sunset, shifting smoothly into midnight sky tint
      const sunsetRgb = [249, 115, 22];
      const nightCard = tempVal < 10 ? [30, 96, 168] : [30, 58, 138];
      const nightGlow = [186, 230, 253];
      if (twilight > 0.01) {
        base.card = lerpRgb(base.card, sunsetRgb, twilight * 0.48);
        base.glow = lerpRgb(base.glow, sunsetRgb, twilight * 0.65);
      }
      if (nightMix > 0.01) {
        base.card = lerpRgb(base.card, nightCard, nightMix * 0.85);
        base.glow = lerpRgb(base.glow, nightGlow, nightMix * 0.88);
      }
    }
    return base;
  }

  function drawCrescentMoon(ctx, cx, cy, r, alpha) {
    if (alpha <= 0.02 || r <= 1) return;
    const size = Math.ceil(r * 2.6);
    const mCvs = drawCrescentMoon._cvs || (drawCrescentMoon._cvs = document.createElement("canvas"));
    if (mCvs.width !== size || mCvs.height !== size) {
      mCvs.width = size;
      mCvs.height = size;
    }
    const mc = mCvs.getContext("2d");
    const mid = size / 2;
    mc.clearRect(0, 0, size, size);
    mc.save();
    const discG = mc.createLinearGradient(mid - r, mid - r, mid + r, mid + r);
    discG.addColorStop(0, "#fef9c3");
    discG.addColorStop(1, "#cbd5e1");
    mc.fillStyle = discG;
    mc.beginPath();
    mc.arc(mid, mid, r, 0, Math.PI * 2);
    mc.fill();
    // Tiny subtle craters on lit crescent side
    mc.fillStyle = "rgba(148, 163, 184, 0.25)";
    mc.beginPath();
    mc.arc(mid - r * 0.38, mid + r * 0.22, r * 0.14, 0, Math.PI * 2);
    mc.arc(mid - r * 0.18, mid + r * 0.48, r * 0.09, 0, Math.PI * 2);
    mc.fill();
    // Punch crescent cutout cleanly offscreen
    mc.globalCompositeOperation = "destination-out";
    mc.beginPath();
    mc.arc(mid + r * 0.42, mid - r * 0.28, r * 0.86, 0, Math.PI * 2);
    mc.fill();
    mc.restore();

    ctx.save();
    ctx.globalAlpha = alpha;
    ctx.drawImage(mCvs, cx - mid, cy - mid);
    ctx.restore();
  }

  function drawCloudShape(ctx, cx, cy, size, topColor, botColor, alpha) {
    const r = size * 0.36;
    ctx.save();
    ctx.globalAlpha = alpha;
    const g = ctx.createLinearGradient(cx, cy - r * 1.2, cx, cy + r);
    g.addColorStop(0, topColor);
    g.addColorStop(1, botColor);
    ctx.fillStyle = g;
    ctx.beginPath();
    ctx.arc(cx - r * 0.85, cy + r * 0.18, r * 0.82, 0, Math.PI * 2);
    ctx.arc(cx - r * 0.1, cy - r * 0.22, r * 1.05, 0, Math.PI * 2);
    ctx.arc(cx + r * 0.85, cy + r * 0.05, r * 0.88, 0, Math.PI * 2);
    ctx.arc(cx + r * 1.4, cy + r * 0.32, r * 0.65, 0, Math.PI * 2);
    ctx.roundRect(cx - r * 1.65, cy + r * 0.05, r * 3.7, r * 0.93, r * 0.46);
    ctx.fill();
    ctx.restore();
  }

  const RETRO_SPRITES = {
    clear: [
      "......##......",
      "..#...##...#..",
      "...#......#...",
      ".....####.....",
      "...##....##...",
      "..#........#..",
      "##..........##",
      "##..........##",
      "..#........#..",
      "...##....##...",
      ".....####.....",
      "...#......#...",
      "..#...##...#..",
      "......##......",
    ],
    partly_cloudy: [
      "....#..#......",
      "..#.####.#....",
      "...#....#.....",
      "..#..#####....",
      "....#.....##..",
      "...##.......#.",
      "..#.........#.",
      ".#...........#",
      ".#..........#.",
      "..##########..",
    ],
    cloudy: [
      ".....#####....",
      "...##.....##..",
      "..#.........#.",
      ".#......###..#",
      "#......#...#.#",
      "#..........###",
      ".#...........#",
      "..###########.",
    ],
    rain: [
      ".....#####....",
      "...##.....##..",
      "..#.........#.",
      ".#......###..#",
      "#...........##",
      ".############.",
      "..............",
      "...#....#...#.",
      "..#....#...#..",
      "..#........#..",
    ],
    storm: [
      ".....#####....",
      "...##.....##..",
      "..#.........#.",
      ".#...........#",
      ".############.",
      "......##......",
      ".....##.......",
      "....####......",
      "......#.......",
      "....##........",
    ],
    moon: [
      ".....#####....",
      "...###........",
      "..###.........",
      ".####.........",
      ".####.......#.",
      ".#####........",
      "..#####...#...",
      "...#######....",
      ".....#####....",
    ],
  };

  function drawRetroSprite(ctx, rows, x, y, px, ink) {
    for (let r = 0; r < rows.length; r++) {
      const line = rows[r];
      for (let c = 0; c < line.length; c++) {
        if (line[c] === "#") {
          ctx.fillStyle = ink;
          ctx.fillRect(Math.round(x + c * px), Math.round(y + r * px), Math.max(2, px - 1), Math.max(2, px - 1));
        }
      }
    }
  }

  function renderWeatherCanvases(elapsedSec) {
    const canvases = document.querySelectorAll(".wx-fx-canvas");
    if (!canvases.length) return;
    const nowMs = performance.now();
    const icon = weatherState.icon || "partly_cloudy";
    const tempVal = Number.isFinite(Number(weatherState.temp)) ? Number(weatherState.temp) : 25;
    const { nightMix, twilight } = getSkyPhase(weatherState);
    const th = getWeatherThemeRgb(tempVal, icon, nightMix, twilight);
    const tintStr = `${th.card[0]}, ${th.card[1]}, ${th.card[2]}`;
    const glowStr = `${th.glow[0]}, ${th.glow[1]}, ${th.glow[2]}`;

    const isRetroTheme = layout?.themeStyle === "retro" || layout?.themeId === "retro-paper";

    canvases.forEach(cvs => {
      const ctx = cvs.getContext("2d");
      const w = cvs.width, h = cvs.height;
      if (w <= 0 || h <= 0) return;
      ctx.clearRect(0, 0, w, h);

      if (isRetroTheme) {
        const ink = "#242019";
        const spriteKey = (nightMix > 0.55 && (icon === "clear" || icon === "partly_cloudy")) ? "moon" : (RETRO_SPRITES[icon] ? icon : "partly_cloudy");
        const spr = RETRO_SPRITES[spriteKey];
        const px = Math.max(4, Math.round(Math.min(w, h) * 0.036));
        const sw = spr[0].length * px;
        drawRetroSprite(ctx, spr, w - sw - 22, 16, px, ink);
        if (icon === "rain" || icon === "storm") {
          const dropOff = Math.floor(elapsedSec * 4) % 3;
          ctx.fillStyle = ink;
          for (let i = 0; i < 4; i++) {
            const dx = w - sw - 12 + i * Math.round(sw * 0.24);
            const dy = 16 + spr.length * px + 4 + ((dropOff + i) % 3) * px;
            ctx.fillRect(dx, dy, Math.max(2, px - 1), Math.max(2, px - 1));
          }
        }
        return;
      }

      const isNeu = layout?.themeStyle === "neumorph" || layout?.themeId === "soft-neumorph";
      const isLiquid = layout?.themeStyle === "liquid" || layout?.themeId === "liquid-glass";
      // Tint wash over card according to temp, weather & time of day
      let strength = (isNeu || isLiquid) ? 0.18 : (icon === "clear" ? 0.42 : (icon === "partly_cloudy" ? 0.28 : 0.24));
      if (!isNeu && !isLiquid && (tempVal < 10 || tempVal > 35)) strength += 0.10;
      const bgG = ctx.createLinearGradient(0, 0, w, h);
      bgG.addColorStop(0, `rgba(${tintStr}, ${((isNeu || isLiquid) ? 0.02 : 0.08 + nightMix * 0.08).toFixed(2)})`);
      bgG.addColorStop(1, `rgba(${tintStr}, ${strength.toFixed(2)})`);
      ctx.fillStyle = bgG;
      ctx.fillRect(0, 0, w, h);

      // Nighttime twinkling stars behind sky/clouds
      if (nightMix > 0.12 && icon !== "storm") {
        const starBase = smoothstep(0.12, 0.85, nightMix) * (icon === "clear" ? 0.9 : 0.55);
        for (const st of wxStars) {
          const tw = 0.45 + 0.55 * Math.sin(elapsedSec * st.spd + st.ph);
          ctx.fillStyle = `rgba(226, 232, 240, ${(starBase * tw).toFixed(3)})`;
          ctx.beginPath();
          ctx.arc(w * st.x, h * st.y, st.r, 0, Math.PI * 2);
          ctx.fill();
        }
      }

      // Real-time Sun <-> Moon celestial body in right corner
      const baseR = Math.min(w, h) * 0.46;
      const showBody = icon === "clear" || icon === "partly_cloudy" || (nightMix > 0.25 && icon === "cloudy");
      if (showBody) {
        const sunAlpha = Math.max(0, 1 - Math.min(1, nightMix * 1.25)) * (icon === "clear" ? 1 : (icon === "partly_cloudy" ? 0.88 : 0));
        if (sunAlpha > 0.02) {
          const sunCx = w * (0.84 + nightMix * 0.04);
          const sunCy = h * (0.28 + nightMix * 0.58);
          const sunScale = 1 - nightMix * 0.24;
          const sunR = baseR * sunScale;
          const sunRgb = lerpRgb(th.glow, [249, 115, 22], Math.min(1, twilight * 0.8 + nightMix * 0.6));
          const sunStr = `${sunRgb[0]}, ${sunRgb[1]}, ${sunRgb[2]}`;
          const pulse = 1 + 0.05 * Math.sin(elapsedSec * 1.4);
          const haloR = sunR * 2.1 * pulse;
          const rg = ctx.createRadialGradient(sunCx, sunCy, 0, sunCx, sunCy, haloR);
          rg.addColorStop(0, `rgba(${sunStr}, ${(0.82 * sunAlpha).toFixed(2)})`);
          rg.addColorStop(0.45, `rgba(${sunStr}, ${(0.30 * sunAlpha).toFixed(2)})`);
          rg.addColorStop(1, `rgba(${sunStr}, 0)`);
          ctx.fillStyle = rg;
          ctx.beginPath();
          ctx.arc(sunCx, sunCy, haloR, 0, Math.PI * 2);
          ctx.fill();

          ctx.fillStyle = `rgba(${sunStr}, ${(0.92 * sunAlpha).toFixed(2)})`;
          ctx.beginPath();
          ctx.arc(sunCx, sunCy, sunR * 0.62, 0, Math.PI * 2);
          ctx.fill();
        }

        const moonRise = smoothstep(0.18, 0.96, nightMix);
        const moonAlpha = moonRise * (icon === "clear" ? 1 : (icon === "partly_cloudy" ? 0.9 : 0.55));
        if (moonAlpha > 0.02) {
          const moonCx = w * (0.89 - moonRise * 0.05);
          const moonCy = h * (0.82 - moonRise * 0.54);
          const moonR = baseR * (0.48 + 0.12 * moonRise);
          const haloR = moonR * 2.5 * (1 + 0.04 * Math.sin(elapsedSec * 1.1));
          const mrg = ctx.createRadialGradient(moonCx, moonCy, 0, moonCx, moonCy, haloR);
          mrg.addColorStop(0, `rgba(224, 242, 254, ${(0.52 * moonAlpha).toFixed(2)})`);
          mrg.addColorStop(0.45, `rgba(${glowStr}, ${(0.22 * moonAlpha).toFixed(2)})`);
          mrg.addColorStop(1, `rgba(${glowStr}, 0)`);
          ctx.fillStyle = mrg;
          ctx.beginPath();
          ctx.arc(moonCx, moonCy, haloR, 0, Math.PI * 2);
          ctx.fill();

          drawCrescentMoon(ctx, moonCx, moonCy, moonR, moonAlpha);
        }
      }

      // Large seamless drifting clouds (cooler moonlit slate at night)
      if (icon !== "clear") {
        const drift = Math.sin(elapsedSec * 0.55) * (w * 0.025);
        const dark = icon === "rain" || icon === "storm";
        const bTop = dark ? [100, 116, 139] : lerpRgb([241, 245, 249], [148, 163, 184], nightMix * 0.7);
        const bBot = dark ? [71, 85, 105] : lerpRgb([203, 213, 225], [100, 116, 139], nightMix * 0.72);
        const fTop = dark ? [71, 85, 105] : lerpRgb([255, 255, 255], [191, 219, 254], nightMix * 0.65);
        const fBot = dark ? [51, 65, 85] : lerpRgb([219, 234, 254], [125, 146, 178], nightMix * 0.72);
        drawCloudShape(ctx, w * 0.72 + drift * 0.7, h * 0.48, Math.min(w, h) * 0.52,
          `rgb(${bTop.join(",")})`, `rgb(${bBot.join(",")})`, 0.65);
        drawCloudShape(ctx, w * 0.84 - drift, h * 0.66, Math.min(w, h) * 0.58,
          `rgb(${fTop.join(",")})`, `rgb(${fBot.join(",")})`, 0.88);
      }

      // Flying raindrops & lightning for storm
      if (icon === "rain" || icon === "storm") {
        const isStorm = icon === "storm";
        const spd = isStorm ? 1.55 : 1.0;
        ctx.strokeStyle = isStorm ? "rgba(186, 230, 253, 0.76)" : "rgba(186, 230, 253, 0.65)";
        ctx.lineWidth = isStorm ? 2.4 : 1.9;
        ctx.lineCap = "round";
        for (const d of wxDrops) {
          d.x -= d.speed * 0.22 * spd;
          d.y += d.speed * spd;
          if (d.y > 1.1 || d.x < 0.22) {
            d.x = 0.32 + Math.random() * 0.74;
            d.y = -0.1;
          }
          const rx = d.x * w, ry = d.y * h;
          ctx.beginPath();
          ctx.moveTo(rx, ry);
          ctx.lineTo(rx - d.len * 0.32, ry + d.len);
          ctx.stroke();
        }
        if (isStorm) {
          if (wxNextLightning === 0) wxNextLightning = nowMs + 2000;
          if (nowMs >= wxNextLightning) {
            wxLightningStart = nowMs;
            wxNextLightning = nowMs + 2800 + Math.random() * 3000;
            wxBoltX = 0.62 + Math.random() * 0.26;
          }
          const age = nowMs - wxLightningStart;
          if (wxLightningStart > 0 && age >= 0 && age < 260) {
            const fa = age < 90 ? 0.30 : (age < 160 ? 0.08 : 0.22 * (1 - (age - 160) / 100));
            ctx.fillStyle = `rgba(224, 242, 254, ${fa.toFixed(2)})`;
            ctx.fillRect(0, 0, w, h);
            const bx = w * wxBoltX, by = h * 0.22;
            ctx.strokeStyle = "rgba(254, 240, 138, 0.96)";
            ctx.lineWidth = 3.2;
            ctx.beginPath();
            ctx.moveTo(bx, by);
            ctx.lineTo(bx - 16, by + h * 0.24);
            ctx.lineTo(bx + 4, by + h * 0.26);
            ctx.lineTo(bx - 20, by + h * 0.56);
            ctx.stroke();
          }
        }
      }

      // Left-side scrim for dark themes (light Neumorph / Liquid Glass use dark ink directly)
      if (!(layout?.themeStyle === "neumorph" || layout?.themeId === "soft-neumorph" || layout?.themeStyle === "liquid" || layout?.themeId === "liquid-glass")) {
        const scrim = ctx.createLinearGradient(0, 0, w * 0.62, 0);
        scrim.addColorStop(0, "rgba(9, 14, 24, 0.45)");
        scrim.addColorStop(1, "rgba(9, 14, 24, 0)");
        ctx.fillStyle = scrim;
        ctx.fillRect(0, 0, w * 0.62, h);
      }
    });
  }

  // --- Render Widgets on 1024x600 Canvas ---
  function renderWidgetContent(w) {
    const now = new Date();
    const pad = (n) => String(n).padStart(2, "0");
    const dows = ["Chủ Nhật", "Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy"];
    const lunarToday = solarToLunar(now.getDate(), now.getMonth() + 1, now.getFullYear());

    if (w.type === "clock") {
      const hh = w.props?.use24h === false ? pad(now.getHours() % 12 || 12) : pad(now.getHours());
      const mm = pad(now.getMinutes());
      const ss = pad(now.getSeconds());
      const showSec = w.props?.showSeconds !== false;
      const fs = w.fontScale || 1;

      if (w.style === "analog") {
        const sDeg = now.getSeconds() * 6;
        const mDeg = now.getMinutes() * 6 + now.getSeconds() * 0.1;
        const hDeg = (now.getHours() % 12) * 30 + now.getMinutes() * 0.5;
        const svgSz = Math.max(48, Math.round(Math.min(w.w - 24, w.h - 20) * Math.min(1.15, fs)));
        return `
          <div class="w-inner" style="align-items:center;padding:8px 12px;">
            <svg width="${svgSz}" height="${svgSz}" viewBox="0 0 100 100">
              <circle cx="50" cy="50" r="46" fill="none" stroke="${w.accentColor}" stroke-width="3" opacity="0.85"/>
              <circle cx="50" cy="50" r="3" fill="${w.accentColor}"/>
              <line x1="50" y1="50" x2="50" y2="24" stroke="${w.textColor}" stroke-width="4" stroke-linecap="round" transform="rotate(${hDeg} 50 50)"/>
              <line x1="50" y1="50" x2="50" y2="14" stroke="${w.textColor}" stroke-width="2.6" stroke-linecap="round" transform="rotate(${mDeg} 50 50)"/>
              ${showSec ? `<line x1="50" y1="54" x2="50" y2="12" stroke="${w.accentColor}" stroke-width="1.5" stroke-linecap="round" transform="rotate(${sDeg} 50 50)"/>` : ""}
            </svg>
          </div>`;
      }

      if (w.style === "digital") {
        const digFs = Math.max(24, Math.round(Math.min(w.w * 0.21, w.h * 0.54) * fs));
        return `
          <div class="w-inner" style="align-items:center;padding:8px 12px;">
            <div style="font-size:${digFs}px;font-weight:800;letter-spacing:2px;line-height:1;">
              ${hh}:${mm}${showSec ? `<span style="font-size:0.62em;color:${w.accentColor};margin-left:4px;">:${ss}</span>` : ""}
            </div>
          </div>`;
      }

      // Default: Equal-size 3-card 3D Flip Clock scaled to (w.w, w.h)
      const numCards = showSec ? 3 : 2;
      const gap = Math.max(4, Math.round(w.w * 0.018));
      const colonW = Math.max(8, Math.round(w.w * 0.032));
      const maxCardW = (w.w - 32 - (numCards - 1) * (gap * 2 + colonW)) / numCards;
      const maxCardH = w.h - 22;
      let fh = Math.max(36, Math.min(maxCardH, maxCardW * 0.92) * fs);
      let fw = Math.round(fh * 1.08);
      if (fw * numCards + (numCards - 1) * (gap * 2 + colonW) > w.w - 24) {
        const shrink = (w.w - 24) / (fw * numCards + (numCards - 1) * (gap * 2 + colonW));
        fw = Math.max(32, Math.round(fw * shrink));
        fh = Math.max(30, Math.round(fh * shrink));
      }
      const ffs = Math.max(18, Math.round(fh * 0.58));
      const colonFs = Math.max(14, Math.round(fh * 0.46));

      // Compute exact vertical ink-center shift for "00" so the split line cuts 0 & 8 dead center
      let fyShift = 0;
      try {
        const mCvs = renderWidgetContent._mCvs || (renderWidgetContent._mCvs = document.createElement("canvas"));
        const mCtx = mCvs.getContext("2d");
        mCtx.font = `800 ${ffs}px ${fontCss(w.fontFamily)}`;
        mCtx.textBaseline = "alphabetic";
        const m0 = mCtx.measureText("00");
        if (m0.actualBoundingBoxAscent !== undefined && m0.fontBoundingBoxAscent !== undefined) {
          const inkCenter = (m0.actualBoundingBoxAscent - (m0.actualBoundingBoxDescent || 0)) / 2;
          const emCenter = (m0.fontBoundingBoxAscent - (m0.fontBoundingBoxDescent || 0)) / 2;
          fyShift = inkCenter - emCenter;
        } else {
          fyShift = ffs * 0.08;
        }
      } catch {
        fyShift = ffs * 0.08;
      }

      const flipOp = Math.max(0, Math.min(1, w.props?.flipOpacity !== undefined ? Number(w.props.flipOpacity) : (w.bgOpacity ?? 0.78)));
      const cardBase = w.bgColor || "#0f172a";
      const fUnitBg = flipOp <= 0.02 ? "transparent" : hexToRgba(cardBase, Math.min(0.32, flipOp * 0.42));
      const fTopBg = flipOp <= 0.01 ? "transparent" : hexToRgba(cardBase, flipOp);
      const fBotBg = flipOp <= 0.01 ? "transparent" : hexToRgba(cardBase, Math.min(1, flipOp * 1.12));
      const fBorder = `rgba(255,255,255,${(0.08 + flipOp * 0.08).toFixed(2)})`;
      const fHinge = `rgba(0,0,0,${(0.22 + flipOp * 0.45).toFixed(2)})`;
      const fShadow = flipOp <= 0.04 ? "none" : `0 8px 18px rgba(0,0,0,${(flipOp * 0.44).toFixed(2)})`;
      const glassCls = flipOp < 0.75 ? " flip-glass" : "";

      const unitHtml = (slot, val, color) => `
        <div class="flip-unit${glassCls}" data-slot="${slot}" data-val="${val}" style="--fw:${fw}px;--fh:${fh}px;--ffs:${ffs}px;--fy:${fyShift.toFixed(1)}px;--fcard-unit:${fUnitBg};--fcard-top:${fTopBg};--fcard-bot:${fBotBg};--fcard-border:${fBorder};--fcard-hinge:${fHinge};--fcard-shadow:${fShadow};${color ? `color:${color}` : ""}">
          <div class="flip-half top"><span class="u-new">${val}</span></div>
          <div class="flip-half bottom"><span class="u-old">${val}</span></div>
          <div class="flip-half top flip-flap-top"><span class="u-old">${val}</span></div>
          <div class="flip-half bottom flip-flap-bottom"><span class="u-new">${val}</span></div>
        </div>`;

      return `
        <div class="w-inner" style="padding:8px 12px;">
          <div class="flip-row" style="--fgap:${gap}px;">
            ${unitHtml("hh", hh, "")}
            <div class="flip-colon" style="font-size:${colonFs}px;">:</div>
            ${unitHtml("mm", mm, "")}
            ${showSec ? `<div class="flip-colon" style="font-size:${colonFs}px;">:</div>${unitHtml("ss", ss, w.accentColor)}` : ""}
          </div>
        </div>`;
    }

    if (w.type === "calendar") {
      const y = now.getFullYear();
      const m = now.getMonth() + 1;
      const firstDay = new Date(y, m - 1, 1);
      const startDow = (firstDay.getDay() + 6) % 7; // Mon=0..Sun=6
      const daysInMonth = new Date(y, m, 0).getDate();
      const prevDays = new Date(y, m - 1, 0).getDate();
      const fs = w.fontScale || 1;
      const isRetro = layout?.themeStyle === "retro" || layout?.themeId === "retro-paper";
      const isLightGlass = layout?.themeStyle === "liquid" || layout?.themeId === "liquid-glass" || layout?.themeStyle === "neumorph" || layout?.themeId === "soft-neumorph";
      const weekendRed = (isRetro || isLightGlass) ? "#dc2626" : "#f87171";

      const buildMonthGridHtml = (dowFs, solFs, lunFs, gridStyleAttr = "") => {
        const dHeaders = ["T2", "T3", "T4", "T5", "T6", "T7", "CN"]
          .map((lbl, idx) => `<div class="cal-dow" style="font-size:${dowFs}px;${idx >= 5 ? `color:${weekendRed};opacity:1;` : ""}">${lbl}</div>`)
          .join("");
        const cells = [];
        for (let i = 0; i < 42; i++) {
          let dayNum, curM = m, curY = y, isOther = false;
          if (i < startDow) {
            dayNum = prevDays - startDow + 1 + i;
            curM = m === 1 ? 12 : m - 1;
            curY = m === 1 ? y - 1 : y;
            isOther = true;
          } else if (i >= startDow + daysInMonth) {
            dayNum = i - (startDow + daysInMonth) + 1;
            curM = m === 12 ? 1 : m + 1;
            curY = m === 12 ? y + 1 : y;
            isOther = true;
          } else {
            dayNum = i - startDow + 1;
          }
          const isToday = !isOther && dayNum === now.getDate();
          const isWeekend = (i % 7) >= 5;
          const lun = solarToLunar(dayNum, curM, curY);
          const lunText = lun.day === 1 ? `${lun.day}/${lun.month}` : `${lun.day}`;
          const solColor = isWeekend ? weekendRed : w.textColor;
          cells.push(`
            <div class="cal-cell ${isOther ? "other" : ""} ${isToday ? "today" : ""}" style="${isToday ? `color:${w.accentColor}` : ""}">
              <div class="cal-sol" style="color:${solColor};font-size:${solFs}px;">${dayNum}</div>
              ${w.props?.showLunar !== false ? `<div class="cal-lun" style="color:${lun.day === 1 || lun.day === 15 ? w.accentColor : (isWeekend ? weekendRed : w.textColor)};font-size:${lunFs}px;">${lunText}</div>` : ""}
            </div>`);
        }
        return `<div class="cal-grid" ${gridStyleAttr}>${dHeaders}${cells.join("")}</div>`;
      };

      if (w.style === "today_card") {
        const k = Math.min(w.w / 240, w.h / 220) * fs;
        const todayWknd = now.getDay() === 0 || now.getDay() === 6;
        return `
          <div class="w-inner" style="align-items:center;text-align:center;padding:10px;">
            <div style="font-size:${Math.round(14 * k)}px;font-weight:700;color:${w.accentColor};">THÁNG ${m} / ${y}</div>
            <div style="font-size:${Math.round(76 * k)}px;font-weight:900;line-height:1.05;${todayWknd ? `color:${weekendRed};` : ""}">${now.getDate()}</div>
            <div style="font-size:${Math.round(16 * k)}px;font-weight:600;${todayWknd ? `color:${weekendRed};` : ""}">${dows[now.getDay()]}</div>
            <div style="margin-top:8px;padding:4px 12px;border-radius:99px;background:rgba(255,255,255,0.1);font-size:${Math.round(13 * k)}px;">
              Âm lịch: ${lunarToday.day} tháng ${lunarToday.month} (${lunarToday.year})
            </div>
          </div>`;
      }

      if (w.style === "weekly_arc") {
        const k = Math.max(0.58, Math.min(w.w / 460, w.h / 420)) * fs;
        const viewMode = w._weeklyView === "monthly" ? "monthly" : "weekly";
        const padPx = Math.max(12, Math.round(18 * k));
        const segFs = Math.max(11, Math.round(14 * k));
        const gearSz = Math.max(30, Math.round(40 * k));
        const monthFs = Math.max(22, Math.round(42 * k));
        const dayFs = Math.max(24, Math.round(44 * k));
        const subFs = Math.max(10, Math.round(12.5 * k));
        const dowArcFs = Math.max(10, Math.round(13 * k));
        const numArcFs = Math.max(12, Math.round(16 * k));
        const todaySz = Math.max(28, Math.round(38 * k));
        const lunArcFs = Math.max(8, Math.round(10 * k));
        const footFs = Math.max(11, Math.round(13 * k));
        const firstTodo = (layout?.todos || []).find(t => !t.done) || (layout?.todos || [])[0];
        const safeNote = String(firstTodo ? `${firstTodo.time ? firstTodo.time + " " : ""}${firstTodo.text || ""}` : "Thêm ghi chú...")
          .replace(/[&<>"]/g, ch => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[ch]));

        const bandTopFill = isRetro ? "rgba(36,32,25,0.08)" : (isLightGlass ? "rgba(255,255,255,0.44)" : "rgba(255,255,255,0.16)");
        const bandRimStroke = isRetro ? "rgba(36,32,25,0.35)" : (isLightGlass ? "rgba(255,255,255,0.88)" : "rgba(255,255,255,0.34)");
        const dowShort = ["CN", "T2", "T3", "T4", "T5", "T6", "T7"];
        const gradId = `arcGrad_${String(w.id || "cal").replace(/[^a-zA-Z0-9_]/g, "")}`;
        const rimGradId = `arcRim_${String(w.id || "cal").replace(/[^a-zA-Z0-9_]/g, "")}`;

        let bodyHtml = "";
        if (viewMode === "weekly") {
          const arcCols = [];
          const opacities = [0.42, 0.80, 0.96, 1.0, 0.96, 0.80, 0.42];
          for (let i = 0; i < 7; i++) {
            const offset = i - 3;
            const dt = new Date(now.getFullYear(), now.getMonth(), now.getDate() + offset);
            const leftPct = ((i + 0.5) / 7) * 100;
            const u = (leftPct - 50) / 50;
            const archDrop = 25 * u * u;
            const colTopPct = ((31 + archDrop) / 150) * 100;
            const lun = solarToLunar(dt.getDate(), dt.getMonth() + 1, dt.getFullYear());
            const isToday = offset === 0;
            const isWeekend = dt.getDay() === 0 || dt.getDay() === 6;
            const dowStyle = isWeekend ? `color:${weekendRed};font-weight:700;` : "";
            const numStyle = isWeekend && !isToday ? `color:${weekendRed};` : "";
            const lunStyle = isWeekend && !isToday ? `color:${weekendRed};opacity:0.86;` : "";
            arcCols.push(`
              <div class="cal-arc-col" style="left:${leftPct.toFixed(2)}%;top:${colTopPct.toFixed(2)}%;opacity:${opacities[i]};">
                <div class="cal-arc-dow" style="font-size:${dowArcFs}px;margin-bottom:${Math.max(10, Math.round(15 * k))}px;${dowStyle}">${dowShort[dt.getDay()]}</div>
                <div class="cal-arc-num ${isToday ? "is-today" : ""}" style="width:${todaySz}px;height:${todaySz}px;font-size:${numArcFs}px;${numStyle}">${dt.getDate()}</div>
                ${w.props?.showLunar !== false ? `<div class="cal-arc-lun" style="font-size:${lunArcFs}px;margin-top:${Math.max(6, Math.round(8 * k))}px;${lunStyle}">${lun.day === 1 ? `${lun.day}/${lun.month}` : lun.day}</div>` : ""}
              </div>`);
          }
          bodyHtml = `
            <div class="cal-arc-hero">
              <div>
                <div class="cal-arc-month" style="font-size:${monthFs}px;">Tháng ${m}</div>
                ${w.props?.showLunar !== false ? `<div class="cal-arc-lunar-sub" style="font-size:${subFs}px;">Âm lịch: ${lunarToday.day}/${lunarToday.month} (${lunarToday.year})</div>` : ""}
              </div>
              <div class="cal-arc-day" style="font-size:${dayFs}px;${(now.getDay() === 0 || now.getDay() === 6) ? `color:${weekendRed};` : ""}">${now.getDate()}</div>
            </div>
            <div class="cal-arc-stage">
              <svg class="cal-arc-svg" viewBox="0 0 480 150" preserveAspectRatio="none" aria-hidden="true">
                <defs>
                  <linearGradient id="${gradId}" x1="0%" y1="0%" x2="100%" y2="0%">
                    <stop offset="0%" stop-color="#ffffff" stop-opacity="0" />
                    <stop offset="16%" stop-color="#ffffff" stop-opacity="0.78" />
                    <stop offset="50%" stop-color="#ffffff" stop-opacity="1" />
                    <stop offset="84%" stop-color="#ffffff" stop-opacity="0.78" />
                    <stop offset="100%" stop-color="#ffffff" stop-opacity="0" />
                  </linearGradient>
                  <linearGradient id="${rimGradId}" x1="0%" y1="0%" x2="100%" y2="0%">
                    <stop offset="0%" stop-color="#ffffff" stop-opacity="0" />
                    <stop offset="20%" stop-color="#ffffff" stop-opacity="0.85" />
                    <stop offset="50%" stop-color="#ffffff" stop-opacity="1" />
                    <stop offset="80%" stop-color="#ffffff" stop-opacity="0.85" />
                    <stop offset="100%" stop-color="#ffffff" stop-opacity="0" />
                  </linearGradient>
                  <mask id="${gradId}_m">
                    <rect x="0" y="0" width="480" height="150" fill="url(#${gradId})" />
                  </mask>
                </defs>
                <g mask="url(#${gradId}_m)">
                  <path d="M 0,72 Q 240,22 480,72 L 480,144 Q 240,94 0,144 Z" fill="${bandTopFill}" />
                  <path d="M 0,72 Q 240,22 480,72" fill="none" stroke="${bandRimStroke}" stroke-width="1.6" />
                  <path d="M 0,144 Q 240,94 480,144" fill="none" stroke="${bandRimStroke}" stroke-width="1.1" opacity="0.65" />
                </g>
              </svg>
              <div class="cal-arc-days">${arcCols.join("")}</div>
            </div>`;
        } else {
          const dowFs = Math.max(9, Math.min(14, Math.round(Math.min(w.w / 48, w.h / 36) * fs)));
          const solFs = Math.max(9, Math.min(20, Math.round(Math.min(w.w / 34, w.h / 28) * fs)));
          const lunFs = Math.max(7, Math.min(13, Math.round(solFs * 0.68)));
          bodyHtml = `
            <div class="cal-header" style="margin-bottom:4px;">
              <div class="cal-title" style="font-size:${Math.max(13, Math.round(18 * k))}px;">THÁNG ${m} / ${y}</div>
              <div class="cal-lunar-badge" style="font-size:${Math.max(10, Math.round(12 * k))}px;">Âm lịch: ${lunarToday.day}/${lunarToday.month}</div>
            </div>
            ${buildMonthGridHtml(dowFs, solFs, lunFs, 'style="flex:1;"')}`;
        }

        return `
          <div class="w-inner" style="padding:${padPx}px;">
            <div class="cal-arc-wrap">
              <div class="cal-arc-top">
                <div class="cal-seg-pill">
                  <button class="cal-seg-btn ${viewMode === "weekly" ? "active" : ""}" data-cal-view="weekly" style="font-size:${segFs}px;">Weekly</button>
                  <button class="cal-seg-btn ${viewMode === "monthly" ? "active" : ""}" data-cal-view="monthly" style="font-size:${segFs}px;">Monthly</button>
                </div>
                <button class="cal-arc-gear" data-cal-lunar-toggle="1" title="Bật/tắt Âm lịch" style="width:${gearSz}px;height:${gearSz}px;">
                  ${w.props?.showLunar !== false
                    ? `<svg width="${Math.round(gearSz * 0.46)}" height="${Math.round(gearSz * 0.46)}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/></svg>`
                    : `<svg width="${Math.round(gearSz * 0.46)}" height="${Math.round(gearSz * 0.46)}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="3"/><path d="M12 2v3M12 19v3M4.93 4.93l2.12 2.12M16.95 16.95l2.12 2.12M2 12h3M19 12h3M4.93 19.07l2.12-2.12M16.95 7.05l2.12-2.12"/></svg>`}
                </button>
              </div>
              ${bodyHtml}
              <div class="cal-arc-footer">
                <div class="cal-arc-note" data-cal-open-todo="1" style="font-size:${footFs}px;${firstTodo ? "opacity:0.9;" : ""}">
                  <span>✎</span>
                  <span class="cal-arc-note-text">${safeNote}</span>
                </div>
                <button class="cal-arc-new-btn" data-cal-open-todo="1" style="font-size:${footFs}px;">+ Việc mới</button>
              </div>
            </div>
          </div>`;
      }

      const calTitleFs = Math.max(12, Math.min(28, Math.round(Math.min(w.w * 0.042, w.h * 0.056) * fs)));
      const calBadgeFs = Math.max(10, Math.min(18, Math.round(calTitleFs * 0.68)));
      const dowFs = Math.max(9, Math.min(15, Math.round(Math.min(w.w / 46, w.h / 34) * fs)));
      const solFs = Math.max(9, Math.min(24, Math.round(Math.min(w.w / 32, w.h / 24) * fs)));
      const lunFs = Math.max(7, Math.min(15, Math.round(solFs * 0.7)));

      return `
        <div class="w-inner" style="justify-content:flex-start;padding:12px 14px;">
          <div class="cal-header">
            <div class="cal-title" style="color:${w.accentColor};font-size:${calTitleFs}px;">THÁNG ${m} / ${y}</div>
            <div class="cal-lunar-badge" style="font-size:${calBadgeFs}px;">Âm lịch: ${lunarToday.day}/${lunarToday.month}</div>
          </div>
          ${buildMonthGridHtml(dowFs, solFs, lunFs)}
        </div>`;
    }

    if (w.type === "weather") {
      const k = Math.max(0.55, Math.min(w.w / 410, w.h / 130)) * (w.fontScale || 1);
      const isRetro = layout?.themeStyle === "retro" || layout?.themeId === "retro-paper";
      if (isRetro) {
        const tVal = Number(weatherState.temp);
        const tDisp = Number.isFinite(tVal) ? `${tVal >= 0 ? "+" : ""}${tVal}°C` : `${weatherState.temp}°C`;
        const hum = Number.isFinite(Number(weatherState.humidity)) ? Number(weatherState.humidity) : 78;
        const wind = Number.isFinite(Number(weatherState.wind)) ? Number(weatherState.wind) : 3.0;
        const segs = (pct, total = 8) => Array.from({ length: total }, (_, i) =>
          `<span class="retro-seg-blk ${i < Math.round((pct / 100) * total) ? "on" : ""}"></span>`
        ).join("");
        const sr = (weatherState.sunrise || "").split("T")[1]?.slice(0, 5) || "06:15";
        const ss = (weatherState.sunset || "").split("T")[1]?.slice(0, 5) || "17:15";
        return `
          <canvas class="wx-fx-canvas" width="${w.w}" height="${w.h}" style="position:absolute;inset:0;width:100%;height:100%;pointer-events:none;"></canvas>
          <div class="w-inner" style="position:relative;z-index:2;padding:12px 16px;justify-content:space-between;font-family:Consolas,'Courier New',monospace;color:#242019;">
            <div>
              <div style="font-size:12px;font-weight:700;letter-spacing:1px;text-transform:uppercase;">${(weatherState.city || w.props?.city || "HA NOI").toUpperCase()} • ${(weatherState.desc || "").toUpperCase()}</div>
              <div style="font-size:40px;font-weight:900;line-height:1.05;margin-top:2px;">${tDisp}</div>
              <div style="font-size:12px;font-weight:700;opacity:0.82;">MIN/MAX : ${weatherState.tempMin}° / ${weatherState.tempMax}°</div>
            </div>
            <div style="border-top:2px dotted rgba(36,32,25,0.5);padding-top:8px;display:flex;flex-direction:column;gap:4px;">
              <div class="retro-seg-row"><span style="min-width:56px;">HUMID</span><span class="retro-seg-bracket">${segs(hum)}</span><span style="min-width:44px;text-align:right;">${hum}%</span></div>
              <div class="retro-seg-row"><span style="min-width:56px;">WIND</span><span class="retro-seg-bracket">${segs(Math.min(100, wind * 4))}</span><span style="min-width:44px;text-align:right;">${wind}M/S</span></div>
              <div class="retro-seg-row" style="justify-content:space-between;opacity:0.86;"><span>SUNRISE : ${sr}</span><span>SUNSET : ${ss}</span></div>
            </div>
          </div>`;
      }
      return `
        <canvas class="wx-fx-canvas" width="${w.w}" height="${w.h}" style="position:absolute;inset:0;width:100%;height:100%;pointer-events:none;"></canvas>
        <div class="w-inner" style="position:relative;z-index:2;padding:${Math.round(12 * k)}px ${Math.round(18 * k)}px;">
          <div>
            <div style="font-size:${Math.round(13 * k)}px;font-weight:700;color:${w.accentColor};text-transform:uppercase;">${weatherState.city || w.props?.city || "TP.HCM"}</div>
            <div class="wx-temp" style="font-size:${Math.round(38 * k)}px;">${weatherState.temp}°C</div>
            <div class="wx-meta" style="font-size:${Math.round(12.5 * k)}px;">${weatherState.desc} • ${weatherState.tempMin}° / ${weatherState.tempMax}°</div>
          </div>
        </div>`;
    }

    if (w.type === "media") {
      const hasTitle = !!(mediaState.title && mediaState.title.trim());
      const thumbSrc = mediaState.thumbHash ? `/api/media/thumb?h=${encodeURIComponent(mediaState.thumbHash)}` : "";
      const isRetro = layout?.themeStyle === "retro" || layout?.themeId === "retro-paper";
      const playGlyph = isRetro ? (mediaState.status === "Playing" ? "||" : ">") : (mediaState.status === "Playing" ? "⏸" : "▶");
      const k = Math.max(0.6, Math.min(w.w / 410, w.h / 195)) * (w.fontScale || 1);
      const thW = Math.round(72 * k);
      const thH = Math.round(50 * k);
      const btnH = Math.max(28, Math.round((isRetro ? 36 : 46) * k));
      const btnW = Math.max(32, Math.round(48 * k));
      const btnFs = Math.max(12, Math.round((isRetro ? 15 : 18) * k));
      const volPct = Math.max(0, Math.min(100, Number(mediaState.volume) || 0));
      const retroSegs = isRetro ? Array.from({ length: 10 }, (_, i) =>
        `<span class="retro-seg-blk ${i < Math.round((volPct / 100) * 10) ? "on" : ""}"></span>`
      ).join("") : "";
      return `
        <div class="w-inner" style="padding:${Math.round(10 * k)}px ${Math.round(14 * k)}px;">
          <div class="media-wrap">
            <div class="media-top" style="gap:${Math.round(10 * k)}px;">
              ${thumbSrc ? `<img class="media-thumb" style="width:${thW}px;height:${thH}px;" src="${thumbSrc}" alt="" />` : `<div class="media-thumb" style="width:${thW}px;height:${thH}px;display:flex;align-items:center;justify-content:center;font-size:${Math.round(18 * k)}px;font-weight:800;">${isRetro ? "[♪]" : "🎵"}</div>`}
              <div class="media-info">
                <div class="media-app" style="color:${w.accentColor};font-size:${Math.round(10.5 * k)}px;">${friendlyApp(mediaState.app)} • ${mediaState.status || "Idle"}</div>
                <div class="media-title" style="font-size:${Math.round(14 * k)}px;">${hasTitle ? mediaState.title : "Chưa có nhạc/YouTube đang phát"}</div>
                <div class="media-artist" style="font-size:${Math.round(12 * k)}px;">${mediaState.artist || "Mở YouTube/Spotify trên PC để đồng bộ"}</div>
              </div>
            </div>
            <div class="media-controls">
              <div class="media-btns" style="gap:${Math.round(6 * k)}px;">
                <button class="m-btn" style="min-width:${btnW}px;min-height:${btnH}px;padding:4px 8px;font-size:${btnFs}px;" data-media-cmd="prev">${isRetro ? "|<" : "⏮"}</button>
                <button class="m-btn ${mediaState.status === "Playing" ? "m-play-active" : ""}" style="min-width:${Math.round(btnW * 1.2)}px;min-height:${btnH}px;padding:4px 8px;font-size:${btnFs}px;" data-media-cmd="play_pause">${playGlyph}</button>
                <button class="m-btn" style="min-width:${btnW}px;min-height:${btnH}px;padding:4px 8px;font-size:${btnFs}px;" data-media-cmd="next">${isRetro ? ">|" : "⏭"}</button>
              </div>
              <div class="media-btns" style="gap:${Math.round(6 * k)}px;">
                <button class="m-btn" style="min-width:${btnW}px;min-height:${btnH}px;padding:4px 8px;font-size:${btnFs}px;" data-media-cmd="vol_down">${isRetro ? "V-" : "🔉"}</button>
                <span class="vol-pill" style="font-size:${Math.round(14 * k)}px;">${mediaState.muted ? "MUTE" : `${mediaState.volume}%`}</span>
                <button class="m-btn" style="min-width:${btnW}px;min-height:${btnH}px;padding:4px 8px;font-size:${btnFs}px;" data-media-cmd="vol_up">${isRetro ? "V+" : "🔊"}</button>
              </div>
            </div>
            ${layout?.themeStyle === "neumorph" || layout?.themeId === "soft-neumorph" ? `
            <div class="neu-vol-row">
              <div class="neu-vol-track">
                <div class="neu-vol-fill" style="width:${volPct}%"></div>
                <div class="neu-vol-knob" style="left:${volPct}%"></div>
              </div>
            </div>` : ""}
            ${layout?.themeStyle === "liquid" || layout?.themeId === "liquid-glass" ? `
            <div class="liquid-vol-track">
              <div class="liquid-vol-fill" style="width:${volPct}%"></div>
            </div>` : ""}
            ${isRetro ? `
            <div class="retro-seg-row">
              <span style="min-width:34px;">VOL</span>
              <span class="retro-seg-bracket">${retroSegs}</span>
              <span style="min-width:34px;text-align:right;">${mediaState.muted ? "MUTE" : `${volPct}%`}</span>
            </div>` : ""}
          </div>
        </div>`;
    }

    if (w.type === "todo") {
      const items = (layout.todos || []).slice(0, 6);
      const k = Math.max(0.7, Math.min(1.6, w.h / 145)) * (w.fontScale || 1);
      return `
        <div class="w-inner" style="justify-content:flex-start;padding:${Math.round(10 * k)}px ${Math.round(14 * k)}px;">
          <div style="font-size:${Math.round(12 * k)}px;font-weight:800;color:${w.accentColor};margin-bottom:6px;letter-spacing:0.5px;">
            ${w.props?.title || "NHẮC VIỆC HÔM NAY"}
          </div>
          ${items.length === 0 ? `<div style="opacity:0.6;font-size:${Math.round(12 * k)}px;">Chưa có nhắc việc — thêm ở mục Nhắc việc bên trái</div>` : items.map(t => `
            <div class="todo-item" style="font-size:${Math.round(12.5 * k)}px;${t.done ? "opacity:0.45;text-decoration:line-through;" : ""}">
              <span class="todo-time" style="color:${w.accentColor};font-size:${Math.round(11.5 * k)}px;">${t.time || "--:--"}</span>
              <span>${t.text}</span>
            </div>`).join("")}
        </div>`;
    }

    return `<div class="w-inner"><div>${w.type}</div></div>`;
  }

  let isDragging = false;
  let lastMediaKey = "";

  function renderCanvasWidgets() {
    if (!layout) return;
    const c1024 = document.getElementById("canvas1024");
    const isNeu = layout.themeStyle === "neumorph" || layout.themeId === "soft-neumorph";
    const isRetro = layout.themeStyle === "retro" || layout.themeId === "retro-paper";
    const isLiquid = layout.themeStyle === "liquid" || layout.themeId === "liquid-glass";
    if (c1024) {
      c1024.classList.toggle("theme-neumorph", isNeu);
      c1024.classList.toggle("theme-retro", isRetro);
      c1024.classList.toggle("theme-liquid", isLiquid);
      c1024.classList.toggle("theme-locked", !!layout.themeLocked);
    }
    const layer = document.getElementById("widgetsLayer");
    layer.innerHTML = "";
    for (const w of layout.widgets) {
      const el = document.createElement("div");
      el.className = "widget-box" + (!layout.themeLocked && w.id === selectedId ? " selected" : "");
      el.dataset.id = w.id;
      el.dataset.type = w.type;
      el.style.left = w.x + "px";
      el.style.top = w.y + "px";
      el.style.width = w.w + "px";
      el.style.height = w.h + "px";
      el.style.background = hexToRgba(w.bgColor, w.bgOpacity);
      el.style.color = w.textColor || "#f8fafc";
      el.style.borderRadius = (w.borderRadius ?? 16) + "px";
      el.style.fontFamily = fontCss(w.fontFamily);
      el.innerHTML = `<div class="widget-content" style="width:100%;height:100%;">${renderWidgetContent(w)}</div>` + `
        <div class="resize-handle rh-nw" data-dir="nw"></div>
        <div class="resize-handle rh-ne" data-dir="ne"></div>
        <div class="resize-handle rh-sw" data-dir="sw"></div>
        <div class="resize-handle rh-se" data-dir="se"></div>
        <div class="resize-handle rh-n" data-dir="n"></div>
        <div class="resize-handle rh-s" data-dir="s"></div>
        <div class="resize-handle rh-w" data-dir="w"></div>
        <div class="resize-handle rh-e" data-dir="e"></div>`;

      bindMediaButtons(el);
      bindCalendarControls(el, w);
      el.addEventListener("mousedown", (e) => onWidgetMouseDown(e, w, el));
      layer.appendChild(el);
    }
  }

  function bindCalendarControls(container, w) {
    if (w.type !== "calendar") return;
    container.querySelectorAll(".cal-seg-pill, .cal-arc-footer").forEach(box => {
      box.addEventListener("mousedown", (e) => e.stopPropagation());
    });
    container.querySelectorAll("[data-cal-view]").forEach(btn => {
      btn.addEventListener("mousedown", (e) => e.stopPropagation());
      btn.addEventListener("click", (e) => {
        e.stopPropagation();
        w._weeklyView = btn.dataset.calView;
        renderCanvasWidgets();
      });
    });
    container.querySelectorAll("[data-cal-lunar-toggle]").forEach(btn => {
      btn.addEventListener("mousedown", (e) => e.stopPropagation());
      btn.addEventListener("click", (e) => {
        e.stopPropagation();
        w.props = w.props || {};
        w.props.showLunar = w.props.showLunar === false;
        renderCanvasWidgets();
        scheduleSaveDraft();
      });
    });
    container.querySelectorAll("[data-cal-open-todo]").forEach(btn => {
      btn.addEventListener("mousedown", (e) => e.stopPropagation());
      btn.addEventListener("click", (e) => {
        e.stopPropagation();
        document.querySelectorAll(".rail-btn").forEach(rb => {
          rb.classList.toggle("active", rb.dataset.tab === "todo");
        });
        activeTab = "todo";
        renderDrawer();
      });
    });
  }

  function bindMediaButtons(container) {
    container.querySelectorAll("[data-media-cmd]").forEach(btn => {
      btn.addEventListener("mousedown", (e) => e.stopPropagation());
      btn.addEventListener("click", async (e) => {
        e.stopPropagation();
        const action = btn.dataset.mediaCmd;
        try {
          const res = await fetch("/api/media/control", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ action }),
          });
          const j = await res.json();
          if (j.media) {
            mediaState = j.media;
            refreshWidgetsByType("media");
          }
        } catch {}
      });
    });
  }

  function refreshWidgetsByType(type) {
    if (!layout || isDragging) return;
    for (const w of layout.widgets) {
      if (w.type !== type) continue;
      const box = document.querySelector(`.widget-box[data-id="${w.id}"] .widget-content`);
      if (!box) continue;
      if (type === "clock" && (w.style === "flip" || !w.style) && box.querySelector(".flip-unit")) {
        const now = new Date();
        const pad = (n) => String(n).padStart(2, "0");
        const hh = w.props?.use24h === false ? pad(now.getHours() % 12 || 12) : pad(now.getHours());
        const mm = pad(now.getMinutes());
        const ss = pad(now.getSeconds());
        const vals = { hh, mm, ss };
        box.querySelectorAll(".flip-unit").forEach(unit => {
          const slot = unit.dataset.slot;
          const nextV = vals[slot];
          const prevV = unit.dataset.val;
          if (nextV && prevV && nextV !== prevV) {
            unit.dataset.val = nextV;
            unit.querySelectorAll(".u-old").forEach(s => { s.textContent = prevV; });
            unit.querySelectorAll(".u-new").forEach(s => { s.textContent = nextV; });
            unit.classList.remove("flipping");
            void unit.offsetWidth;
            unit.classList.add("flipping");
            setTimeout(() => {
              unit.classList.remove("flipping");
              unit.querySelectorAll(".u-old").forEach(s => { s.textContent = nextV; });
            }, 490);
          }
        });
        continue;
      }
      box.innerHTML = renderWidgetContent(w);
      if (type === "media") bindMediaButtons(box);
    }
  }

  // --- Drag & Resize ---
  function onWidgetMouseDown(e, w, el) {
    e.stopPropagation();
    if (layout?.themeLocked) {
      selectedId = null;
      renderToolbar();
      setStatus("🔒 Đang khóa bố cục theo Theme — bấm 'Mở khóa' trên thanh công cụ nếu muốn sửa.");
      return;
    }
    selectedId = w.id;
    isDragging = true;
    renderCanvasWidgets();
    renderToolbar();

    const handle = e.target.closest(".resize-handle");
    const mode = handle ? "resize" : "drag";
    const dir = handle ? handle.dataset.dir : "";
    const startX = e.clientX;
    const startY = e.clientY;
    const orig = { x: w.x, y: w.y, w: w.w, h: w.h };
    const beforeDrag = cleanLayoutClone(layout);
    const snapPool = collectSnapTargets(w.id);

    function onMove(ev) {
      const dx = (ev.clientX - startX) / scale;
      const dy = (ev.clientY - startY) / scale;
      const snapOn = document.getElementById("chkSnap").checked && !ev.altKey;
      const vGuides = [];
      const hGuides = [];
      const sizeMatches = [];

      if (mode === "drag") {
        let nx = Math.max(0, Math.min(CW - w.w, Math.round(orig.x + dx)));
        let ny = Math.max(0, Math.min(CH - w.h, Math.round(orig.y + dy)));
        if (snapOn) {
          const xAnchors = [
            { off: 0, val: nx },
            { off: Math.round(w.w / 2), val: Math.round(nx + w.w / 2) },
            { off: w.w, val: nx + w.w },
          ];
          let bestX = null;
          for (const a of xAnchors) {
            const hit = findClosestSnap(a.val, snapPool.vTargets);
            if (hit && (!bestX || Math.abs(a.val - hit.pos) < bestX.dist)) {
              bestX = { dist: Math.abs(a.val - hit.pos), off: a.off, hit };
            }
          }
          if (bestX) {
            nx = Math.max(0, Math.min(CW - w.w, bestX.hit.pos - bestX.off));
            vGuides.push({
              pos: bestX.hit.pos,
              y1: Math.min(ny, bestX.hit.spanMin) - 8,
              y2: Math.max(ny + w.h, bestX.hit.spanMax) + 8,
              kind: bestX.hit.kind,
            });
          }

          const yAnchors = [
            { off: 0, val: ny },
            { off: Math.round(w.h / 2), val: Math.round(ny + w.h / 2) },
            { off: w.h, val: ny + w.h },
          ];
          let bestY = null;
          for (const a of yAnchors) {
            const hit = findClosestSnap(a.val, snapPool.hTargets);
            if (hit && (!bestY || Math.abs(a.val - hit.pos) < bestY.dist)) {
              bestY = { dist: Math.abs(a.val - hit.pos), off: a.off, hit };
            }
          }
          if (bestY) {
            ny = Math.max(0, Math.min(CH - w.h, bestY.hit.pos - bestY.off));
            hGuides.push({
              pos: bestY.hit.pos,
              x1: Math.min(nx, bestY.hit.spanMin) - 8,
              x2: Math.max(nx + w.w, bestY.hit.spanMax) + 8,
              kind: bestY.hit.kind,
            });
          }
        }
        w.x = nx;
        w.y = ny;
      } else {
        let nx = orig.x, ny = orig.y, nw = orig.w, nh = orig.h;
        const origR = orig.x + orig.w;
        const origB = orig.y + orig.h;

        if (dir.includes("e")) {
          let rawR = Math.min(CW, Math.max(orig.x + 120, Math.round(origR + dx)));
          if (snapOn) {
            const hitR = findClosestSnap(rawR, snapPool.vTargets);
            if (hitR && hitR.pos >= orig.x + 120 && hitR.pos <= CW) {
              rawR = hitR.pos;
              vGuides.push({ pos: hitR.pos, y1: Math.min(ny, hitR.spanMin) - 10, y2: Math.max(ny + nh, hitR.spanMax) + 10, kind: hitR.kind });
            } else {
              const candW = rawR - orig.x;
              const matchW = snapPool.sizeTargets.find(st => Math.abs(candW - st.w) <= 7 && orig.x + st.w <= CW);
              if (matchW) {
                rawR = orig.x + matchW.w;
                sizeMatches.push({ axis: "w", refBox: matchW, selfBox: { x: orig.x, y: ny, w: matchW.w, h: nh } });
              }
            }
          }
          nw = rawR - orig.x;
        }
        if (dir.includes("w")) {
          let rawL = Math.max(0, Math.min(origR - 120, Math.round(orig.x + dx)));
          if (snapOn) {
            const hitL = findClosestSnap(rawL, snapPool.vTargets);
            if (hitL && hitL.pos >= 0 && hitL.pos <= origR - 120) {
              rawL = hitL.pos;
              vGuides.push({ pos: hitL.pos, y1: Math.min(ny, hitL.spanMin) - 10, y2: Math.max(ny + nh, hitL.spanMax) + 10, kind: hitL.kind });
            } else {
              const candW = origR - rawL;
              const matchW = snapPool.sizeTargets.find(st => Math.abs(candW - st.w) <= 7 && origR - st.w >= 0);
              if (matchW) {
                rawL = origR - matchW.w;
                sizeMatches.push({ axis: "w", refBox: matchW, selfBox: { x: rawL, y: ny, w: matchW.w, h: nh } });
              }
            }
          }
          nx = rawL;
          nw = origR - rawL;
        }
        if (dir.includes("s")) {
          let rawB = Math.min(CH, Math.max(orig.y + 70, Math.round(origB + dy)));
          if (snapOn) {
            const hitB = findClosestSnap(rawB, snapPool.hTargets);
            if (hitB && hitB.pos >= orig.y + 70 && hitB.pos <= CH) {
              rawB = hitB.pos;
              hGuides.push({ pos: hitB.pos, x1: Math.min(nx, hitB.spanMin) - 10, x2: Math.max(nx + nw, hitB.spanMax) + 10, kind: hitB.kind });
            } else {
              const candH = rawB - orig.y;
              const matchH = snapPool.sizeTargets.find(st => Math.abs(candH - st.h) <= 7 && orig.y + st.h <= CH);
              if (matchH) {
                rawB = orig.y + matchH.h;
                sizeMatches.push({ axis: "h", refBox: matchH, selfBox: { x: nx, y: orig.y, w: nw, h: matchH.h } });
              }
            }
          }
          nh = rawB - orig.y;
        }
        if (dir.includes("n")) {
          let rawT = Math.max(0, Math.min(origB - 70, Math.round(orig.y + dy)));
          if (snapOn) {
            const hitT = findClosestSnap(rawT, snapPool.hTargets);
            if (hitT && hitT.pos >= 0 && hitT.pos <= origB - 70) {
              rawT = hitT.pos;
              hGuides.push({ pos: hitT.pos, x1: Math.min(nx, hitT.spanMin) - 10, x2: Math.max(nx + nw, hitT.spanMax) + 10, kind: hitT.kind });
            } else {
              const candH = origB - rawT;
              const matchH = snapPool.sizeTargets.find(st => Math.abs(candH - st.h) <= 7 && origB - st.h >= 0);
              if (matchH) {
                rawT = origB - matchH.h;
                sizeMatches.push({ axis: "h", refBox: matchH, selfBox: { x: nx, y: rawT, w: nw, h: matchH.h } });
              }
            }
          }
          ny = rawT;
          nh = origB - rawT;
        }
        w.x = nx; w.y = ny; w.w = nw; w.h = nh;
      }

      for (const vg of vGuides) {
        vg.y1 = Math.min(vg.y1, w.y - 10);
        vg.y2 = Math.max(vg.y2, w.y + w.h + 10);
      }
      for (const hg of hGuides) {
        hg.x1 = Math.min(hg.x1, w.x - 10);
        hg.x2 = Math.max(hg.x2, w.x + w.w + 10);
      }
      for (const sm of sizeMatches) {
        sm.selfBox = { x: w.x, y: w.y, w: w.w, h: w.h };
      }
      renderSnapGuides(vGuides, hGuides, sizeMatches);

      const box = document.querySelector(`.widget-box[data-id="${w.id}"]`);
      if (box) {
        box.style.left = w.x + "px";
        box.style.top = w.y + "px";
        box.style.width = w.w + "px";
        box.style.height = w.h + "px";
        if (mode === "resize") {
          const content = box.querySelector(".widget-content");
          if (content) content.innerHTML = renderWidgetContent(w);
        }
      }
      const snapHint = (vGuides.length || hGuides.length || sizeMatches.length) ? " • [Đã bắt gióng]" : "";
      setStatus(`${w.type.toUpperCase()} — X:${w.x} Y:${w.y} (${w.w}×${w.h})${snapHint}`);
    }

    function onUp() {
      isDragging = false;
      clearSnapGuides();
      window.removeEventListener("mousemove", onMove);
      window.removeEventListener("mouseup", onUp);
      if (w.x !== orig.x || w.y !== orig.y || w.w !== orig.w || w.h !== orig.h) {
        pushUndoSnapshot(false, beforeDrag);
      }
      renderCanvasWidgets();
      renderToolbar();
      scheduleSaveDraft();
    }

    window.addEventListener("mousemove", onMove);
    window.addEventListener("mouseup", onUp);
  }

  // --- Context Property Toolbar ---
  function renderToolbar() {
    const bar = document.getElementById("toolbarControls");
    if (layout?.themeLocked) {
      const t = THEMES.find(x => x.id === layout.themeId);
      const tName = t ? t.name : (layout.themeId || "Theme");
      bar.innerHTML = `
        <div class="theme-lock-pill">
          <span>🔒 Đang khóa theo Theme: <strong>${tName}</strong></span>
          <button class="tb-btn" id="tbUnlockTheme">🔓 Mở khóa để tự chỉnh</button>
        </div>`;
      const btnU = document.getElementById("tbUnlockTheme");
      if (btnU) {
        btnU.addEventListener("click", () => {
          layout.themeLocked = false;
          renderCanvasWidgets();
          renderToolbar();
          if (activeTab === "templates") renderDrawer();
          scheduleSaveDraft();
          setStatus("Đã mở khóa tùy chỉnh — giờ bạn có thể kéo thả và chỉnh từng widget.");
        });
      }
      return;
    }
    const w = layout?.widgets?.find(x => x.id === selectedId);
    if (!w) {
      bar.innerHTML = `<span style="color:#94a3b8;">Nhấp vào một widget trên khung 1024×600 để kéo thả, co giãn hoặc chỉnh màu / font / bo góc / độ mờ.</span>`;
      return;
    }

    let styleOpts = "";
    if (w.type === "clock") {
      styleOpts = `
        <div class="tb-item"><label>Kiểu</label>
          <select id="tbStyle">
            <option value="flip" ${w.style === "flip" ? "selected" : ""}>Đồng hồ lật (Flip)</option>
            <option value="digital" ${w.style === "digital" ? "selected" : ""}>Số lớn (Digital)</option>
            <option value="analog" ${w.style === "analog" ? "selected" : ""}>Đồng hồ kim (Analog)</option>
          </select>
        </div>`;
    } else if (w.type === "calendar") {
      styleOpts = `
        <div class="tb-item"><label>Kiểu</label>
          <select id="tbStyle">
            <option value="month_lunar" ${w.style === "month_lunar" ? "selected" : ""}>Lịch tháng + Âm lịch</option>
            <option value="weekly_arc" ${w.style === "weekly_arc" ? "selected" : ""}>Lịch vòm tuần (Weekly Arc)</option>
            <option value="today_card" ${w.style === "today_card" ? "selected" : ""}>Thẻ Hôm nay</option>
          </select>
        </div>`;
    }

    bar.innerHTML = `
      ${styleOpts}
      <div class="tb-item"><label>Nền</label><input type="color" id="tbBgColor" value="${w.bgColor || "#0f172a"}" /></div>
      <div class="tb-item"><label>Mờ</label><input type="range" id="tbOpacity" min="0" max="100" value="${Math.round((w.bgOpacity ?? 0.78) * 100)}" /></div>
      ${w.type === "clock" && (w.style === "flip" || !w.style) ? `<div class="tb-item"><label>Thẻ lật</label><input type="range" id="tbFlipOpacity" min="0" max="100" value="${Math.round((w.props?.flipOpacity ?? w.bgOpacity ?? 0.78) * 100)}" /></div>` : ""}
      <div class="tb-item"><label>Chữ</label><input type="color" id="tbTextColor" value="${w.textColor || "#f8fafc"}" /></div>
      <div class="tb-item"><label>Nhấn</label><input type="color" id="tbAccentColor" value="${w.accentColor || "#38bdf8"}" /></div>
      <div class="tb-item"><label>Bo góc</label><input type="number" id="tbRadius" min="0" max="48" value="${w.borderRadius ?? 16}" /></div>
      <div class="tb-item"><label>Font</label>
        <select id="tbFont">
          <option value="sans" ${w.fontFamily === "sans" ? "selected" : ""}>Sans</option>
          <option value="serif" ${w.fontFamily === "serif" ? "selected" : ""}>Serif</option>
          <option value="mono" ${w.fontFamily === "mono" ? "selected" : ""}>Mono</option>
          <option value="condensed" ${w.fontFamily === "condensed" ? "selected" : ""}>Condensed</option>
        </select>
      </div>
      <div class="tb-item"><label>Cỡ</label><input type="range" id="tbScale" min="65" max="150" value="${Math.round((w.fontScale || 1) * 100)}" /></div>
      <button class="tb-btn danger" id="tbDelete">Xóa</button>
    `;

    const bind = (id, ev, fn) => {
      const node = document.getElementById(id);
      if (!node) return;
      if (ev === "input") {
        node.addEventListener("pointerdown", () => { delete node.dataset.snapTaken; });
        node.addEventListener("change", () => { delete node.dataset.snapTaken; });
      }
      node.addEventListener(ev, (e) => {
        if (ev === "input") {
          if (!node.dataset.snapTaken) {
            pushUndoSnapshot(false);
            node.dataset.snapTaken = "1";
          }
        } else {
          pushUndoSnapshot(false);
        }
        fn(e);
      });
    };
    bind("tbStyle", "change", (e) => { w.style = e.target.value; renderCanvasWidgets(); renderToolbar(); scheduleSaveDraft(); });
    bind("tbBgColor", "input", (e) => { w.bgColor = e.target.value; renderCanvasWidgets(); scheduleSaveDraft(); });
    bind("tbOpacity", "input", (e) => {
      w.bgOpacity = Number(e.target.value) / 100;
      const fInp = document.getElementById("tbFlipOpacity");
      if (fInp && w.props?.flipOpacity === undefined) fInp.value = e.target.value;
      renderCanvasWidgets();
      scheduleSaveDraft();
    });
    bind("tbFlipOpacity", "input", (e) => { w.props = w.props || {}; w.props.flipOpacity = Number(e.target.value) / 100; renderCanvasWidgets(); scheduleSaveDraft(); });
    bind("tbTextColor", "input", (e) => { w.textColor = e.target.value; renderCanvasWidgets(); scheduleSaveDraft(); });
    bind("tbAccentColor", "input", (e) => { w.accentColor = e.target.value; renderCanvasWidgets(); scheduleSaveDraft(); });
    bind("tbRadius", "input", (e) => { w.borderRadius = Number(e.target.value) || 0; renderCanvasWidgets(); scheduleSaveDraft(); });
    bind("tbFont", "change", (e) => { w.fontFamily = e.target.value; renderCanvasWidgets(); scheduleSaveDraft(); });
    bind("tbScale", "input", (e) => { w.fontScale = Number(e.target.value) / 100; renderCanvasWidgets(); scheduleSaveDraft(); });
    bind("tbDelete", "click", () => {
      layout.widgets = layout.widgets.filter(x => x.id !== w.id);
      selectedId = null;
      renderCanvasWidgets();
      renderToolbar();
      scheduleSaveDraft();
    });
  }

  // --- Add or Apply Preset Widget ---
  function upsertWidget(type, style, defaults) {
    pushUndoSnapshot(false);
    const existing = layout.widgets.find(x => x.type === type);
    if (existing) {
      existing.style = style;
      selectedId = existing.id;
    } else {
      const id = `w_${type}_${Date.now().toString(36)}`;
      layout.widgets.push({
        id,
        type,
        style,
        x: defaults.x ?? 40,
        y: defaults.y ?? 40,
        w: defaults.w ?? 360,
        h: defaults.h ?? 180,
        bgColor: "#0f172a",
        bgOpacity: 0.78,
        textColor: "#f8fafc",
        accentColor: "#38bdf8",
        borderRadius: 18,
        fontFamily: "sans",
        fontScale: 1.0,
        props: defaults.props || {},
      });
      selectedId = id;
    }
    renderCanvasWidgets();
    renderToolbar();
    scheduleSaveDraft();
  }

  function applyTheme(t) {
    const prevSnap = cleanLayoutClone(layout);
    pushUndoSnapshot(true, prevSnap);
    if (!justSwitchedTheme) {
      justSwitchedTheme = true;
      createBackup(`Trước Theme: ${t.name}`, "pre_theme", prevSnap);
    }
    layout.themeId = t.id;
    layout.themeStyle = t.themeStyle || "default";
    layout.themeLocked = !!t.lockedByDefault;
    layout.background = Object.assign({}, layout.background, t.background);
    if (Array.isArray(t.fixedWidgets)) {
      const city = config.weatherCity || layout.widgets?.find(x => x.type === "weather")?.props?.city || "Ha noi";
      layout.widgets = t.fixedWidgets.map(fw => {
        const copy = JSON.parse(JSON.stringify(fw));
        if (copy.type === "weather") {
          copy.props = copy.props || {};
          copy.props.city = city;
        }
        return copy;
      });
      selectedId = null;
    } else {
      for (const w of layout.widgets) {
        w.bgColor = t.cardBg;
        w.bgOpacity = t.cardOpacity;
        w.textColor = t.text;
        w.accentColor = t.accent;
        w.borderRadius = t.radius;
        if (w.type === "clock") {
          w.style = t.clockStyle;
          w.props = w.props || {};
          delete w.props.flipOpacity;
        }
        if (w.type === "calendar") w.style = t.calStyle;
      }
    }
    renderCanvasWidgets();
    renderToolbar();
    renderDrawer();
    scheduleSaveDraft();
    setStatus(`Đã chuyển toàn màn hình sang chủ đề "${t.name}"${layout.themeLocked ? " (đã khóa chỉnh sửa)" : ""} — Bấm UPDATE UI để đẩy xuống màn hình.`);
  }

  // --- Left Drawer Content ---
  function renderDrawer() {
    const d = document.getElementById("toolDrawer");
    if (activeTab === "templates") {
      const pre = backupStore.lastPreTheme;
      const bks = backupStore.backups || [];
      const esc = (s) => String(s || "").replace(/[&<>"]/g, ch => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[ch]));
      d.innerHTML = `
        <h3 class="drawer-title">Chủ đề màn hình (Themes)</h3>
        <div class="backup-box">
          <div class="backup-box-head">
            <span>🛡 Sao lưu & Quay lại UI cũ</span>
            <span style="font-size:10px;color:#94a3b8;">${bks.length} bản lưu</span>
          </div>
          <div class="backup-btn-row">
            <button id="drBtnBackupNow" class="btn-primary-sm">💾 Lưu UI hiện tại</button>
            <button id="drBtnPullScreen" class="btn-connect" title="Lấy & lưu giao diện đang chạy trên Android">📱 Màn hình xe</button>
          </div>
          ${pre ? `<button id="drBtnRestorePre" class="backup-pretheme-btn">↩ Quay về bản trước Theme (${esc(pre.themeId || "Tùy chỉnh")} • ${formatBackupTime(pre.createdAt).slice(0, 8)})</button>` : ""}
          ${bks.length > 0 ? `
            <div class="backup-list">
              ${bks.map(b => `
                <div class="backup-row">
                  <div class="backup-row-info">
                    <span class="backup-row-name">${esc(b.name)}</span>
                    <span class="backup-row-meta">${formatBackupTime(b.createdAt)} • ${b.widgetCount ?? (b.layout?.widgets?.length || 0)} widget</span>
                  </div>
                  <button class="tb-btn" data-restore-bk="${esc(b.id)}">Phục hồi</button>
                  <button class="tb-btn danger" data-del-bk="${esc(b.id)}">✕</button>
                </div>`).join("")}
            </div>` : `<div style="font-size:10.5px;color:#94a3b8;">Tự động lưu bản trước khi thử Theme. Bấm "Lưu UI hiện tại" để tạo checkpoint.</div>`}
        </div>
        <p class="drawer-sub">Chọn một chủ đề để chuyển toàn bộ giao diện, màu sắc và bố cục màn hình.</p>
        <label class="snap-toggle" style="margin:2px 0 10px;display:flex;gap:8px;align-items:center;cursor:pointer;">
          <input type="checkbox" id="chkThemeLock" ${layout?.themeLocked ? "checked" : ""} />
          <span>🔒 Khóa tùy chỉnh (chỉ hiển thị đúng chuẩn Theme)</span>
        </label>
        <div class="preset-grid">
          ${THEMES.map(t => `
            <button class="preset-card wide ${layout?.themeId === t.id ? "active-theme" : ""}" data-theme="${t.id}">
              <div class="preset-thumb" style="background:${t.previewBg};color:${t.previewText || "#fff"};${t.previewText ? "" : "text-shadow:0 1px 4px rgba(0,0,0,0.6);"}">12:30 • LỊCH</div>
              <div class="preset-name">${t.name}${t.lockedByDefault ? " 🔒" : ""}</div>
              <div class="preset-desc">${t.desc}</div>
            </button>`).join("")}
        </div>`;
      document.getElementById("drBtnBackupNow")?.addEventListener("click", async () => {
        const entry = await createBackup(`Backup ${formatBackupTime(Math.floor(Date.now() / 1000))}`, "manual");
        if (entry) setStatus(`💾 Đã lưu Backup "${entry.name}".`);
      });
      document.getElementById("drBtnPullScreen")?.addEventListener("click", () => pullDeviceLayoutToStudio(true));
      document.getElementById("drBtnRestorePre")?.addEventListener("click", () => restoreBackupById("pre_theme"));
      d.querySelectorAll("[data-restore-bk]").forEach(btn => {
        btn.addEventListener("click", () => restoreBackupById(btn.dataset.restoreBk));
      });
      d.querySelectorAll("[data-del-bk]").forEach(btn => {
        btn.addEventListener("click", async () => {
          try {
            const res = await fetch("/api/backup/delete", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({ id: btn.dataset.delBk }),
            });
            const j = await res.json();
            if (j && j.ok) {
              backupStore = { lastPreTheme: j.lastPreTheme || null, backups: j.backups || [] };
              updateBackupActionButtons();
              renderDrawer();
            }
          } catch {}
        });
      });
      const chkLock = document.getElementById("chkThemeLock");
      if (chkLock) {
        chkLock.addEventListener("change", () => {
          layout.themeLocked = chkLock.checked;
          if (layout.themeLocked) selectedId = null;
          renderCanvasWidgets();
          renderToolbar();
          scheduleSaveDraft();
        });
      }
      d.querySelectorAll("[data-theme]").forEach(btn => {
        btn.addEventListener("click", () => {
          const t = THEMES.find(x => x.id === btn.dataset.theme);
          if (t) applyTheme(t);
        });
      });
    } else if (activeTab === "clock") {
      d.innerHTML = `
        <h3 class="drawer-title">Mẫu Đồng Hồ</h3>
        <p class="drawer-sub">Bấm để đổi kiểu đồng hồ trên Canvas hoặc thêm mới nếu chưa có.</p>
        <div class="preset-grid">
          <button class="preset-card wide" data-clock="flip">
            <div class="preset-thumb" style="background:#0f172a;gap:6px;">
              <span style="background:#1e293b;padding:4px 8px;border-radius:6px;">12</span>:
              <span style="background:#1e293b;padding:4px 8px;border-radius:6px;">45</span>
            </div>
            <div class="preset-name">Đồng hồ lật (Flip Clock)</div>
            <div class="preset-desc">Thẻ số chia đôi cổ điển kèm ngày Âm/Dương</div>
          </button>
          <button class="preset-card wide" data-clock="digital">
            <div class="preset-thumb" style="background:#111827;font-size:22px;color:#38bdf8;">12:45:09</div>
            <div class="preset-name">Đồng hồ số lớn (Modern Digital)</div>
            <div class="preset-desc">Số lớn sắc nét, dễ đọc từ xa</div>
          </button>
          <button class="preset-card wide" data-clock="analog">
            <div class="preset-thumb" style="background:#111827;">🕒 Mặt kim tối giản</div>
            <div class="preset-name">Đồng hồ kim (Analog)</div>
            <div class="preset-desc">Kim giờ/phút/giây trôi nhẹ nhàng</div>
          </button>
        </div>
        <div class="field-group" style="margin-top:12px;">
          <label>Độ trong suốt thẻ số Flip (Bảo vệ màn hình)</label>
          <div class="preset-grid">
            <button class="tb-btn" data-flip-op="0">✨ Trong suốt (0%)</button>
            <button class="tb-btn" data-flip-op="0.15">🫧 Kính mờ (15%)</button>
            <button class="tb-btn" data-flip-op="0.90">🎴 Cổ điển (90%)</button>
          </div>
        </div>`;
      d.querySelectorAll("[data-clock]").forEach(btn => {
        btn.addEventListener("click", () => upsertWidget("clock", btn.dataset.clock, { x: 24, y: 24, w: 410, h: 195, props: { showSeconds: true, use24h: true, showLunar: true } }));
      });
      d.querySelectorAll("[data-flip-op]").forEach(btn => {
        btn.addEventListener("click", () => {
          const val = parseFloat(btn.dataset.flipOp);
          const cw = layout.widgets.find(x => x.type === "clock");
          if (cw) {
            cw.props = cw.props || {};
            cw.props.flipOpacity = val;
            if (val === 0) cw.bgOpacity = 0;
            selectedId = cw.id;
            renderCanvasWidgets();
            renderToolbar();
            scheduleSaveDraft();
          }
        });
      });
    } else if (activeTab === "calendar") {
      d.innerHTML = `
        <h3 class="drawer-title">Mẫu Lịch & Âm Lịch VN</h3>
        <p class="drawer-sub">Tính tự động Âm lịch Việt Nam (múi giờ +7) ngay trên máy Android.</p>
        <div class="preset-grid">
          <button class="preset-card wide" data-cal="month_lunar">
            <div class="preset-thumb" style="background:#0f172a;color:#38bdf8;">T2 T3 T4 T5 T6 T7 CN</div>
            <div class="preset-name">Lịch tháng + Âm lịch VN</div>
            <div class="preset-desc">Đủ lưới 7 cột + ngày Âm ở góc mỗi ô</div>
          </button>
          <button class="preset-card wide" data-cal="weekly_arc">
            <div class="preset-thumb" style="background:linear-gradient(155deg,#8fa5bc,#6c829b);color:#fff;flex-direction:column;gap:2px;font-size:12px;">
              <span style="background:rgba(255,255,255,0.88);color:#0f172a;padding:1px 10px;border-radius:99px;font-size:9px;">Weekly | Monthly</span>
              <span>⌒ 29 • (30) • 1 ⌒</span>
            </div>
            <div class="preset-name">Lịch vòm tuần (Weekly Arc Glass)</div>
            <div class="preset-desc">Dải kính cong 7 ngày nổi bật Hôm nay + chuyển Weekly/Monthly</div>
          </button>
          <button class="preset-card wide" data-cal="today_card">
            <div class="preset-thumb" style="background:#1e293b;font-size:24px;">26</div>
            <div class="preset-name">Thẻ Hôm nay cỡ lớn</div>
            <div class="preset-desc">Phóng to ngày hiện tại + Âm lịch</div>
          </button>
        </div>`;
      d.querySelectorAll("[data-cal]").forEach(btn => {
        btn.addEventListener("click", () => upsertWidget("calendar", btn.dataset.cal, { x: 452, y: 24, w: 548, h: 395, props: { showLunar: true } }));
      });
    } else if (activeTab === "weather") {
      d.innerHTML = `
        <h3 class="drawer-title">Thời tiết</h3>
        <div class="field-group">
          <label>Thành phố hiển thị</label>
          <input id="inpCity" class="field-input" value="${config.weatherCity || "Ho Chi Minh"}" />
          <button id="btnSaveCity" class="btn-primary-sm">Cập nhật thời tiết</button>
        </div>
        <div class="field-group">
          <label>Xem thử hiệu ứng trên Studio</label>
          <div class="preset-grid">
            <button class="tb-btn" data-wx-test="live">Live thật</button>
            <button class="tb-btn" data-wx-test="cold">❄️ 6°C Băng</button>
            <button class="tb-btn" data-wx-test="partly">⛅ 25°C Mây nắng</button>
            <button class="tb-btn" data-wx-test="hot37">☀️ 37°C Nắng to</button>
            <button class="tb-btn" data-wx-test="hot42">🔥 42°C Đỏ cam</button>
            <button class="tb-btn" data-wx-test="rain">🌧️ Mưa bay</button>
            <button class="tb-btn" data-wx-test="storm">⛈️ Giông sét</button>
          </div>
        </div>
        <div class="field-group">
          <label>Chuyển tiếp Mặt Trời ↔ Mặt Trăng (mặc định theo giờ thực)</label>
          <div class="preset-grid">
            <button class="tb-btn" data-wx-hour="real">🕒 Giờ thực</button>
            <button class="tb-btn" data-wx-hour="6.15">🌅 Bình minh</button>
            <button class="tb-btn" data-wx-hour="12">☀️ Trưa nắng</button>
            <button class="tb-btn" data-wx-hour="17.35">🌇 Hoàng hôn</button>
            <button class="tb-btn" data-wx-hour="22">🌙 Đêm trăng</button>
          </div>
        </div>
        <button id="btnAddWeather" class="btn-primary-sm">+ Thêm / Chọn widget Thời tiết</button>`;
      document.getElementById("btnSaveCity").addEventListener("click", async () => {
        const city = document.getElementById("inpCity").value.trim() || "Ho Chi Minh";
        config.weatherCity = city;
        await fetch("/api/config", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ weatherCity: city }) });
        const wWidget = layout.widgets.find(x => x.type === "weather");
        if (wWidget) { wWidget.props = wWidget.props || {}; wWidget.props.city = city; }
        await loadWeather(city);
        renderCanvasWidgets();
        scheduleSaveDraft();
      });
      d.querySelectorAll("[data-wx-test]").forEach(btn => {
        btn.addEventListener("click", async () => {
          const mode = btn.dataset.wxTest;
          const samples = {
            cold: { city: config.weatherCity || "Hà Nội", temp: 6.5, tempMin: 4, tempMax: 9, desc: "Rét đậm", icon: "cloudy" },
            partly: { city: config.weatherCity || "Hà Nội", temp: 25.0, tempMin: 21, tempMax: 27, desc: "Mây nắng nhẹ", icon: "partly_cloudy" },
            hot37: { city: config.weatherCity || "Hà Nội", temp: 37.5, tempMin: 29, tempMax: 38, desc: "Nắng gắt", icon: "clear" },
            hot42: { city: config.weatherCity || "Hà Nội", temp: 42.2, tempMin: 31, tempMax: 43, desc: "Nắng nóng cực độ", icon: "clear" },
            rain: { city: config.weatherCity || "Hà Nội", temp: 22.0, tempMin: 19, tempMax: 24, desc: "Mưa rào", icon: "rain" },
            storm: { city: config.weatherCity || "Hà Nội", temp: 24.5, tempMin: 21, tempMax: 26, desc: "Mưa dông có sấm sét", icon: "storm" },
          };
          if (mode === "live") {
            await loadWeather(config.weatherCity || "Ho Chi Minh");
          } else {
            weatherState = Object.assign({ ok: true, sunriseHour: weatherState.sunriseHour ?? 6.0, sunsetHour: weatherState.sunsetHour ?? 18.0 }, samples[mode]);
          }
          renderCanvasWidgets();
        });
      });
      d.querySelectorAll("[data-wx-hour]").forEach(btn => {
        btn.addEventListener("click", () => {
          const val = btn.dataset.wxHour;
          wxPreviewHour = val === "real" ? null : parseFloat(val);
        });
      });
      document.getElementById("btnAddWeather").addEventListener("click", () => {
        upsertWidget("weather", "card", { x: 24, y: 235, w: 410, h: 130, props: { city: config.weatherCity || "Ho Chi Minh" } });
      });
    } else if (activeTab === "todo") {
      const todos = layout.todos || [];
      d.innerHTML = `
        <h3 class="drawer-title">Bảng Nhắc Việc</h3>
        <div class="field-group">
          <label>Thêm nhắc việc mới</label>
          <input id="inpTodoTime" class="field-input" placeholder="Giờ (vd: 09:30)" value="09:00" />
          <input id="inpTodoText" class="field-input" placeholder="Nội dung nhắc việc..." />
          <button id="btnAddTodoItem" class="btn-primary-sm">+ Thêm vào danh sách</button>
        </div>
        <div class="todo-editor-list">
          ${todos.map(t => `
            <div class="todo-editor-row">
              <input type="checkbox" data-toggle-todo="${t.id}" ${t.done ? "checked" : ""} />
              <span><b>${t.time || ""}</b> ${t.text}</span>
              <button class="tb-btn danger" data-del-todo="${t.id}">✕</button>
            </div>`).join("")}
        </div>
        <button id="btnAddTodoWidget" class="btn-primary-sm">+ Thêm / Chọn widget Nhắc việc</button>`;
      document.getElementById("btnAddTodoItem").addEventListener("click", () => {
        const text = document.getElementById("inpTodoText").value.trim();
        const time = document.getElementById("inpTodoTime").value.trim();
        if (!text) return;
        layout.todos = layout.todos || [];
        layout.todos.push({ id: "t_" + Date.now(), time, text, done: false });
        renderDrawer();
        renderCanvasWidgets();
        scheduleSaveDraft();
      });
      d.querySelectorAll("[data-toggle-todo]").forEach(chk => {
        chk.addEventListener("change", () => {
          const item = layout.todos.find(x => x.id === chk.dataset.toggleTodo);
          if (item) item.done = chk.checked;
          renderCanvasWidgets();
          scheduleSaveDraft();
        });
      });
      d.querySelectorAll("[data-del-todo]").forEach(btn => {
        btn.addEventListener("click", () => {
          layout.todos = layout.todos.filter(x => x.id !== btn.dataset.delTodo);
          renderDrawer();
          renderCanvasWidgets();
          scheduleSaveDraft();
        });
      });
      document.getElementById("btnAddTodoWidget").addEventListener("click", () => {
        upsertWidget("todo", "list", { x: 452, y: 435, w: 548, h: 141, props: { title: "NHẮC VIỆC HÔM NAY" } });
      });
    } else if (activeTab === "media") {
      d.innerHTML = `
        <h3 class="drawer-title">Windows Now Playing & Điều khiển PC</h3>
        <p class="drawer-sub">Tự động đọc tiêu đề YouTube/nhạc từ Windows (Firefox, Chrome, Spotify...) và hỗ trợ nút Vol+/Vol- bên trái để chỉnh âm lượng PC.</p>
        <div class="field-group">
          <label>Trạng thái hiện tại từ PC</label>
          <div style="font-size:12px;">App: <b>${friendlyApp(mediaState.app)}</b></div>
          <div style="font-size:12px;">Tiêu đề: <b>${mediaState.title || "(trống)"}</b></div>
          <div style="font-size:12px;">Âm lượng PC: <b>${mediaState.volume}%</b></div>
        </div>
        <div class="field-group">
          <label>Đồng bộ Playlist YouTube (Firefox)</label>
          <div id="ytQueueStatusBox" style="font-size:12px;color:#94a3b8;">Đang kiểm tra trạng thái Userscript...</div>
          <div style="display:flex;gap:8px;margin-top:6px;flex-wrap:wrap;">
            <a href="/rotiss_youtube_sync.user.js" target="_blank" class="btn-primary-sm" style="text-decoration:none;display:inline-flex;align-items:center;">⬇ Cài YouTube Userscript</a>
            <button id="btnCopyYtScriptUrl" class="btn-secondary-sm" type="button">Copy URL Script</button>
          </div>
          <div style="font-size:11px;color:#94a3b8;margin-top:4px;">Cài extension <b>Violentmonkey</b> hoặc <b>Tampermonkey</b> trên Firefox rồi bấm <b>Cài YouTube Userscript</b> để chạm phần tiêu đề Media trên Android là xem & chọn bài ngay trong tab đang mở.</div>
        </div>
        <button id="btnAddMediaWidget" class="btn-primary-sm">+ Thêm / Chọn widget PC Media</button>`;
      document.getElementById("btnAddMediaWidget").addEventListener("click", () => {
        upsertWidget("media", "win_smtc", { x: 24, y: 381, w: 410, h: 195, props: { showVolume: true } });
      });
      document.getElementById("btnCopyYtScriptUrl").addEventListener("click", async () => {
        const url = `${location.origin}/rotiss_youtube_sync.user.js`;
        try { await navigator.clipboard.writeText(url); setStatus("Đã copy link Userscript: " + url); }
        catch { setStatus("Link Userscript: " + url); }
      });
      fetch("/api/yt_queue").then(r => r.json()).then(q => {
        const box = document.getElementById("ytQueueStatusBox");
        if (!box) return;
        const cnt = Array.isArray(q.items) ? q.items.length : 0;
        if (q.connected) {
          box.innerHTML = `<span style="color:#4ade80;font-weight:600;">● Đang kết nối Firefox YouTube</span> • <b>${cnt}</b> bài (${q.listTitle || "Queue"})`;
        } else if (cnt > 0) {
          box.innerHTML = `<span style="color:#fbbf24;font-weight:600;">○ Chưa bật Userscript</span> • Dự phòng lịch sử PC (${cnt} bài)`;
        } else {
          box.innerHTML = `<span style="color:#f87171;">○ Chưa nhận queue từ Firefox</span>`;
        }
      }).catch(() => {});
    } else if (activeTab === "background") {
      const bg = layout.background || {};
      d.innerHTML = `
        <h3 class="drawer-title">Nền & Bảo vệ màn hình</h3>
        <p class="drawer-sub">Chống lưu ảnh / chết điểm ảnh với nền chuyển động nhẹ & Pixel Shift.</p>
        <div class="field-group">
          <label>Chế độ nền</label>
          <select id="bgModeSel" class="field-select">
            <option value="ocean" ${bg.mode === "ocean" ? "selected" : ""}>🌊 Ocean Waves (Nhẹ - chuyển động liên tục)</option>
            <option value="starfall" ${bg.mode === "starfall" ? "selected" : ""}>🌠 Star Falling (Sao rơi nhẹ chống burn-in)</option>
            <option value="image_blur_pan" ${bg.mode === "image_blur_pan" ? "selected" : ""}>🌫️ Ảnh Blur + Di chuyển chậm (Ken Burns)</option>
            <option value="image" ${bg.mode === "image" ? "selected" : ""}>🖼️ Ảnh tĩnh</option>
            <option value="gradient" ${bg.mode === "gradient" ? "selected" : ""}>🎨 Màu Gradient</option>
            <option value="color" ${bg.mode === "color" ? "selected" : ""}>⬛ Màu đơn</option>
          </select>
          <label>Màu chính <input type="color" id="bgColor1" value="${bg.color || "#09111e"}" /></label>
          <label>Màu phụ <input type="color" id="bgColor2" value="${bg.color2 || "#13294b"}" /></label>
          <label>Độ tối phủ nền (${Math.round((bg.dim ?? 0.25) * 100)}%) <input type="range" id="bgDim" min="0" max="80" value="${Math.round((bg.dim ?? 0.25) * 100)}" /></label>
          <label style="justify-content:flex-start;gap:8px;">
            <input type="checkbox" id="bgPixelShift" ${bg.pixelShift !== false ? "checked" : ""} />
            <span>Bật Pixel Shift (dịch widget ±6px mỗi 2 phút)</span>
          </label>
        </div>
        <div class="field-group">
          <label>Tải ảnh nền từ máy tính (tự Blur sẵn cho Android)</label>
          <input type="file" id="bgFileInput" accept="image/*" style="font-size:11px;color:#cbd5e1;" />
          <label>Độ mờ Blur (${bg.blurRadius ?? 16}px) <input type="range" id="bgBlurRange" min="0" max="24" value="${bg.blurRadius ?? 16}" /></label>
          <button id="btnReblur" class="btn-primary-sm">Áp lại độ Blur</button>
        </div>`;

      document.getElementById("bgModeSel").addEventListener("change", (e) => {
        layout.background.mode = e.target.value;
        scheduleSaveDraft();
      });
      document.getElementById("bgColor1").addEventListener("input", (e) => {
        layout.background.color = e.target.value;
        scheduleSaveDraft();
      });
      document.getElementById("bgColor2").addEventListener("input", (e) => {
        layout.background.color2 = e.target.value;
        scheduleSaveDraft();
      });
      document.getElementById("bgDim").addEventListener("input", (e) => {
        layout.background.dim = Number(e.target.value) / 100;
        scheduleSaveDraft();
      });
      document.getElementById("bgPixelShift").addEventListener("change", (e) => {
        layout.background.pixelShift = e.target.checked;
        scheduleSaveDraft();
      });
      document.getElementById("bgBlurRange").addEventListener("input", (e) => {
        layout.background.blurRadius = Number(e.target.value);
      });
      document.getElementById("btnReblur").addEventListener("click", async () => {
        if (!layout.background.imageName) return;
        setStatus("Đang tạo ảnh blur tối ưu cho Android...");
        const res = await fetch("/api/reblur", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ imageName: layout.background.imageName, blurRadius: layout.background.blurRadius || 16 }),
        });
        const j = await res.json();
        if (j.ok) {
          document.getElementById("bgImagePreview").dataset.srcName = "";
          scheduleSaveDraft();
          setStatus("Đã cập nhật độ Blur ảnh nền.");
        }
      });
      document.getElementById("bgFileInput").addEventListener("change", (e) => {
        const file = e.target.files[0];
        if (!file) return;
        const reader = new FileReader();
        reader.onload = async () => {
          setStatus("Đang xử lý & làm mờ ảnh nền...");
          const res = await fetch("/api/upload_bg", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ dataUrl: reader.result, blurRadius: layout.background.blurRadius ?? 16 }),
          });
          const j = await res.json();
          if (j.ok) {
            layout.background.imageName = j.imageName;
            layout.background.mode = "image_blur_pan";
            document.getElementById("bgModeSel").value = "image_blur_pan";
            document.getElementById("bgImagePreview").dataset.srcName = "";
            scheduleSaveDraft();
            setStatus("Đã tải ảnh nền & tạo bản Blur chuyển động mượt.");
          } else {
            setStatus("Lỗi xử lý ảnh: " + (j.error || ""));
          }
        };
        reader.readAsDataURL(file);
      });
    }
  }

  // --- Connect & Update UI ---
  function setConnectBadge(state, text) {
    const badge = document.getElementById("connectBadge");
    const msg = document.getElementById("connectMsg");
    badge.className = "connect-badge " + state;
    badge.textContent = state === "ok" ? "✓" : state === "fail" ? "✕" : "●";
    msg.textContent = text;
    msg.style.color = state === "ok" ? "#4ade80" : state === "fail" ? "#f87171" : "#94a3b8";
  }

  async function doConnect() {
    const ip = document.getElementById("deviceIpInput").value.trim();
    if (!ip) {
      setConnectBadge("fail", "Vui lòng nhập IP màn hình");
      return;
    }
    setConnectBadge("idle", `Đang kết nối ${ip}...`);
    try {
      const res = await fetch("/api/connect", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ip }),
      });
      const j = await res.json();
      if (j.ok) {
        const model = j.device?.model || "ROTISS";
        setConnectBadge("ok", `Đã kết nối: ${model} (${ip})`);
      } else {
        setConnectBadge("fail", `Không kết nối được (${ip})`);
      }
    } catch {
      setConnectBadge("fail", "Lỗi kết nối server PC");
    }
  }

  async function doUpdateUi() {
    const ip = document.getElementById("deviceIpInput").value.trim();
    setStatus("Đang lưu layout & đẩy xuống màn hình Android...");
    try {
      const res = await fetch("/api/update_ui", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ip, layout }),
      });
      const j = await res.json();
      if (j.ok) {
        setConnectBadge("ok", `Đã đồng bộ giao diện tới ${ip}`);
        setStatus("✅ Đã UPDATE UI thành công xuống màn hình Android!");
      } else {
        setConnectBadge("fail", `Chưa đẩy được tới ${ip} (đã lưu nháp PC)`);
        setStatus("⚠️ Đã lưu layout.json trên PC, nhưng chưa kết nối được app trên màn hình.");
      }
    } catch (e) {
      setStatus("Lỗi UPDATE UI: " + e.message);
    }
  }

  async function loadWeather(city) {
    try {
      const res = await fetch(`/api/weather?city=${encodeURIComponent(city || "Ho Chi Minh")}`);
      weatherState = await res.json();
    } catch {}
  }

  async function pollMedia() {
    try {
      const res = await fetch("/api/media");
      const next = await res.json();
      const k = `${next.app}|${next.title}|${next.artist}|${next.status}|${next.volume}|${next.muted}|${next.thumbHash}`;
      if (k !== lastMediaKey) {
        lastMediaKey = k;
        mediaState = next;
        if (activeTab === "media") renderDrawer();
        refreshWidgetsByType("media");
      }
    } catch {}
  }

  // --- Init ---
  async function init() {
    const [cfgRes, layRes] = await Promise.all([fetch("/api/config"), fetch("/api/layout")]);
    config = await cfgRes.json();
    layout = await layRes.json();
    document.getElementById("deviceIpInput").value = config.deviceIp || "172.31.98.70";

    document.querySelectorAll(".rail-btn").forEach(btn => {
      btn.addEventListener("click", () => {
        document.querySelectorAll(".rail-btn").forEach(b => b.classList.remove("active"));
        btn.classList.add("active");
        activeTab = btn.dataset.tab;
        renderDrawer();
      });
    });

    document.getElementById("canvasStage").addEventListener("mousedown", () => {
      selectedId = null;
      renderCanvasWidgets();
      renderToolbar();
    });
    document.getElementById("btnConnect").addEventListener("click", doConnect);
    document.getElementById("btnUpdateUi").addEventListener("click", doUpdateUi);
    document.getElementById("btnUndoUi")?.addEventListener("click", undoUiChange);
    document.getElementById("btnBackupUi")?.addEventListener("click", async () => {
      const entry = await createBackup(`Backup ${formatBackupTime(Math.floor(Date.now() / 1000))}`, "manual");
      if (entry) setStatus(`💾 Đã sao lưu giao diện hiện tại: "${entry.name}".`);
    });
    document.getElementById("btnRestorePreTheme")?.addEventListener("click", () => {
      if (backupStore.lastPreTheme?.layout) restoreBackupById("pre_theme");
      else if (backupStore.backups?.length) restoreBackupById(backupStore.backups[0].id);
    });
    document.getElementById("btnSaveDraft").addEventListener("click", async () => {
      await fetch("/api/layout", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(layout) });
      setStatus("Đã lưu bản nháp layout.json trên PC.");
    });
    window.addEventListener("keydown", (e) => {
      if ((e.ctrlKey || e.metaKey) && !e.shiftKey && e.key.toLowerCase() === "z") {
        const tag = (e.target && e.target.tagName || "").toUpperCase();
        if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") return;
        if (undoStack.length > 0) {
          e.preventDefault();
          undoUiChange();
        }
      }
    });

    fitCanvas();
    window.addEventListener("resize", fitCanvas);

    renderDrawer();
    renderToolbar();
    renderCanvasWidgets();
    requestAnimationFrame(renderBackgroundLoop);

    await loadBackups();
    await loadWeather(config.weatherCity || "Ho Chi Minh");
    await pollMedia();
    setInterval(pollMedia, 1500);
    setInterval(() => refreshWidgetsByType("clock"), 1000);
  }

  init();
})();
