// ==UserScript==
// @name         Rotiss Kiosk - YouTube Queue Sync
// @namespace    https://github.com/vuongthan/rotiss-kiosk-studio
// @version      1.1.0
// @description  Dong bo danh sach Playlist / Up Next tren YouTube ve Rotiss Kiosk & cho phep chon bai tu man hinh Android trong cung 1 tab Firefox.
// @match        https://www.youtube.com/*
// @match        https://music.youtube.com/*
// @grant        GM_xmlhttpRequest
// @connect      localhost
// @connect      127.0.0.1
// @run-at       document-idle
// ==/UserScript==

(function () {
  "use strict";

  const SERVER = "http://localhost:8765";
  let lastPayloadKey = "";
  let lastCmdSeq = 0;

  function gmFetch(method, url, bodyObj, cb) {
    try {
      GM_xmlhttpRequest({
        method: method,
        url: url,
        headers: bodyObj ? { "Content-Type": "application/json; charset=utf-8" } : {},
        data: bodyObj ? JSON.stringify(bodyObj) : undefined,
        timeout: 2500,
        onload: function (res) {
          if (cb) {
            try { cb(null, JSON.parse(res.responseText || "{}")); }
            catch (e) { cb(e, null); }
          }
        },
        onerror: function (err) { if (cb) cb(err, null); },
        ontimeout: function () { if (cb) cb(new Error("timeout"), null); }
      });
    } catch (e) {
      if (cb) cb(e, null);
    }
  }

  function extractVideoId(href) {
    if (!href) return "";
    try {
      const u = new URL(href, location.origin);
      if (u.pathname.startsWith("/shorts/")) return u.pathname.split("/")[2] || "";
      return u.searchParams.get("v") || "";
    } catch {
      return "";
    }
  }

  function txt(el) {
    return el ? (el.textContent || "").replace(/\s+/g, " ").trim() : "";
  }

  function collectQueue() {
    const curVid = extractVideoId(location.href);
    const titleEl = document.querySelector("h1.ytd-watch-metadata yt-formatted-string, #title h1 yt-formatted-string");
    const curTitle = txt(titleEl) || document.title.replace(/\s*-\s*YouTube$/i, "").trim();

    const listTitleEl = document.querySelector("ytd-playlist-panel-renderer #header-description h3 yt-formatted-string, ytd-playlist-panel-renderer .title");
    const listTitle = txt(listTitleEl);

    const items = [];
    const seen = new Set();

    // 1. Playlist / YouTube Mix panel items
    const plNodes = document.querySelectorAll("ytd-playlist-panel-renderer ytd-playlist-panel-video-renderer");
    plNodes.forEach((node) => {
      if (items.length >= 50) return;
      const a = node.querySelector("a#wc-endpoint");
      const href = a ? a.getAttribute("href") : "";
      const vid = extractVideoId(href);
      if (!vid || seen.has(vid)) return;
      seen.add(vid);
      const t = txt(node.querySelector("#video-title"));
      const ch = txt(node.querySelector("#byline"));
      const dur = txt(node.querySelector("#text.ytd-thumbnail-overlay-time-status-renderer, span.ytd-thumbnail-overlay-time-status-renderer"));
      const active = node.hasAttribute("selected") || vid === curVid;
      if (t) {
        items.push({ videoId: vid, title: t, channel: ch, duration: dur, active: active, kind: "playlist" });
      }
    });

    // 2. Fallback / complement: Up Next & Related sidebar items
    if (items.length < 24) {
      const relNodes = document.querySelectorAll(
        "ytd-watch-next-secondary-results-renderer ytd-compact-video-renderer, ytd-watch-next-secondary-results-renderer yt-lockup-view-model"
      );
      relNodes.forEach((node) => {
        if (items.length >= 36) return;
        const a = node.querySelector("a#thumbnail, a.yt-lockup-metadata-view-model__title, a[href*='/watch?v=']");
        const href = a ? a.getAttribute("href") : "";
        const vid = extractVideoId(href);
        if (!vid || seen.has(vid)) return;
        seen.add(vid);
        const t = txt(node.querySelector("#video-title, h3 a, .yt-lockup-metadata-view-model__title"));
        const ch = txt(node.querySelector("#channel-name #text, ytd-channel-name #text, .yt-content-metadata-view-model__metadata-row"));
        const dur = txt(node.querySelector("ytd-thumbnail-overlay-time-status-renderer #text, badge-shape .badge-shape-wiz__text"));
        if (t) {
          items.push({ videoId: vid, title: t, channel: ch, duration: dur, active: vid === curVid, kind: "upnext" });
        }
      });
    }

    // Ensure current playing video appears first if playlist wasn't found
    if (curVid && !seen.has(curVid) && curTitle) {
      items.unshift({ videoId: curVid, title: curTitle, channel: "", duration: "", active: true, kind: "current" });
    }

    const activeItem = items.find(x => x.active);
    return {
      currentVideoId: curVid,
      currentTitle: (activeItem && activeItem.title) ? activeItem.title : curTitle,
      listTitle: listTitle || (plNodes.length > 0 ? "Danh sách phát YouTube" : "Đề xuất tiếp theo (Up Next)"),
      items: items.slice(0, 50),
    };
  }

  function pushQueue(force) {
    if (!location.pathname.startsWith("/watch")) return;
    const data = collectQueue();
    const key = data.currentVideoId + "|" + data.items.map(x => x.videoId + (x.active ? "*" : "")).join(",");
    if (!force && key === lastPayloadKey) return;
    lastPayloadKey = key;
    gmFetch("POST", SERVER + "/api/yt_queue", data);
  }

  function switchToVideoInSameTab(videoId) {
    if (!videoId) return;
    // Try clicking directly inside active YouTube SPA DOM first (no reload!)
    const endpoints = document.querySelectorAll("ytd-playlist-panel-renderer ytd-playlist-panel-video-renderer a#wc-endpoint, ytd-watch-next-secondary-results-renderer a[href*='/watch']");
    for (const a of endpoints) {
      if (extractVideoId(a.getAttribute("href")) === videoId) {
        a.click();
        setTimeout(() => pushQueue(true), 1200);
        return;
      }
    }
    // Otherwise navigate inside the exact same tab keeping current list param if present
    const curParams = new URLSearchParams(location.search);
    const listId = curParams.get("list");
    const nextUrl = "https://www.youtube.com/watch?v=" + encodeURIComponent(videoId) + (listId ? "&list=" + encodeURIComponent(listId) : "");
    location.assign(nextUrl);
  }

  function pollCommand() {
    if (!location.pathname.startsWith("/watch")) return;
    // Only let the active playing/visible tab execute commands (fallback if video element is playing)
    const videoEl = document.querySelector("video");
    const isPlaying = videoEl && !videoEl.paused && !videoEl.ended;
    if (document.visibilityState !== "visible" && !isPlaying) return;

    gmFetch("GET", SERVER + "/api/yt_cmd?since=" + lastCmdSeq, null, function (err, res) {
      if (err || !res || !res.ok || !res.cmd) return;
      if (res.cmd.seq > lastCmdSeq) {
        lastCmdSeq = res.cmd.seq;
        switchToVideoInSameTab(res.cmd.videoId);
      }
    });
  }

  // Heartbeat sync + instant push on YouTube SPA navigation
  window.addEventListener("yt-navigate-finish", () => setTimeout(() => pushQueue(true), 900));
  setInterval(() => pushQueue(false), 3500);
  setInterval(pollCommand, 850);
  setTimeout(() => pushQueue(true), 1500);
})();
