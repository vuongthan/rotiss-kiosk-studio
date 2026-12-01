import base64
import email.utils
import hashlib
import html as html_lib
import json
import os
import re
import socket
import subprocess
import sys
import threading
import time
import urllib.parse
import urllib.request
import webbrowser
import xml.etree.ElementTree as ET
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
STUDIO_DIR = os.path.join(BASE_DIR, "studio")
USERSCRIPTS_DIR = os.path.join(BASE_DIR, "userscripts")
DATA_DIR = os.path.join(BASE_DIR, "data")
ASSETS_DIR = os.path.join(DATA_DIR, "assets")
CONFIG_PATH = os.path.join(DATA_DIR, "config.json")
LAYOUT_PATH = os.path.join(DATA_DIR, "layout.json")
BACKUPS_PATH = os.path.join(DATA_DIR, "layout_backups.json")
WIN_MEDIA_PS1 = os.path.join(BASE_DIR, "server", "win_media.ps1")
WIN_IMAGE_PS1 = os.path.join(BASE_DIR, "server", "win_image.ps1")

os.makedirs(ASSETS_DIR, exist_ok=True)
os.makedirs(STUDIO_DIR, exist_ok=True)

file_lock = threading.Lock()
media_lock = threading.Lock()
weather_lock = threading.Lock()
news_lock = threading.Lock()
yt_lock = threading.Lock()

media_cache = {
    "title": "",
    "artist": "",
    "album": "",
    "app": "",
    "status": "Stopped",
    "volume": 50,
    "muted": False,
    "thumbHash": "",
    "thumbBytes": b"",
}
weather_cache = {"ts": 0, "key": "", "data": None}
news_cache = {"ts": 0, "data": None}
yt_queue_cache = {
    "currentVideoId": "",
    "currentTitle": "",
    "listTitle": "",
    "items": [],
    "updatedAt": 0.0,
}
yt_history = []
yt_cmd_state = {"seq": 0, "videoId": "", "index": -1, "title": "", "ts": 0.0}
yt_cmd_poll_ts = 0.0


def record_yt_history(title, channel=""):
    t = (title or "").strip()
    if not t:
        return
    ch = (channel or "").strip()
    with yt_lock:
        if yt_history and yt_history[0].get("title") == t:
            return
        yt_history[:] = [x for x in yt_history if x.get("title") != t]
        yt_history.insert(0, {
            "videoId": "",
            "title": t,
            "channel": ch,
            "duration": "",
            "active": True,
            "kind": "history",
        })
        if len(yt_history) > 8:
            del yt_history[8:]
        for idx, item in enumerate(yt_history):
            item["active"] = (idx == 0)


def clean_rss_text(raw):
    if not raw:
        return ""
    txt = re.sub(r"<[^>]+>", " ", str(raw))
    txt = html_lib.unescape(txt)
    txt = re.sub(r"\s+", " ", txt).strip()
    return txt


def parse_rss_time(pub_str):
    try:
        dt = email.utils.parsedate_to_datetime(pub_str)
        return dt.strftime("%H:%M")
    except Exception:
        return ""


def fetch_rss_items(url, limit=6):
    req = urllib.request.Request(url, headers={"User-Agent": "RotissKiosk/1.0"})
    with urllib.request.urlopen(req, timeout=5) as resp:
        data = resp.read()
    root = ET.fromstring(data)
    out = []
    for it in root.findall(".//item"):
        title = clean_rss_text(it.findtext("title", ""))
        link = (it.findtext("link", "") or "").strip()
        summary = clean_rss_text(it.findtext("description", ""))
        pub_t = parse_rss_time(it.findtext("pubDate", ""))
        if not title or not link:
            continue
        out.append({
            "title": title,
            "summary": summary[:160],
            "link": link,
            "time": pub_t,
        })
        if len(out) >= limit:
            break
    return out


TOPIC_RSS_MAP = {
    "Thời sự": "https://vnexpress.net/rss/thoi-su.rss",
    "Kinh doanh": "https://vnexpress.net/rss/kinh-doanh.rss",
    "Thế giới": "https://vnexpress.net/rss/the-gioi.rss",
    "Công nghệ": "https://vnexpress.net/rss/so-hoa.rss",
    "Thể thao": "https://vnexpress.net/rss/the-thao.rss",
}
DEFAULT_TOPICS = ["Thời sự", "Kinh doanh", "Thế giới", "Công nghệ", "Thể thao"]


def fetch_news_vn(topic="", force=False):
    topic_key = (topic or "").strip()
    now = time.time()
    with news_lock:
        cached = news_cache.get(topic_key)
        if not force and cached and now - cached["ts"] < 300:
            return cached["data"]

    try:
        topic_url = TOPIC_RSS_MAP.get(topic_key)
        if topic_url:
            items = fetch_rss_items(topic_url, limit=10)
            latest = items[:5]
            hot = items[5:10] if len(items) > 5 else items[:5]
        else:
            latest = fetch_rss_items("https://vnexpress.net/rss/tin-moi-nhat.rss", limit=6)
            hot = fetch_rss_items("https://vnexpress.net/rss/tin-noi-bat.rss", limit=6)

        result = {
            "ok": True,
            "source": "pc",
            "provider": "VnExpress",
            "topic": topic_key,
            "latest": latest,
            "hot": hot,
            "topics": DEFAULT_TOPICS,
            "updatedAt": int(now),
        }
        with news_lock:
            news_cache[topic_key] = {"ts": now, "data": result}
        return result
    except Exception as e:
        return {"ok": False, "error": str(e)}


def open_url_in_default_browser(url):
    if os.name == "nt":
        import ctypes
        import shlex
        try:
            import winreg
            with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Software\Microsoft\Windows\Shell\Associations\UrlAssociations\https\UserChoice") as k:
                progid, _ = winreg.QueryValueEx(k, "ProgId")
            with winreg.OpenKey(winreg.HKEY_CLASSES_ROOT, progid + r"\shell\open\command") as k:
                cmd_tpl, _ = winreg.QueryValueEx(k, None)
            parts = shlex.split(cmd_tpl, posix=False)
            args = []
            replaced = False
            for p in parts:
                clean_p = p.strip('"')
                if "%1" in clean_p:
                    args.append(clean_p.replace("%1", url))
                    replaced = True
                else:
                    args.append(clean_p)
            if not replaced:
                args.append(url)
            si = subprocess.STARTUPINFO()
            si.dwFlags |= subprocess.STARTF_USESHOWWINDOW
            si.wShowWindow = 1  # SW_SHOWNORMAL
            subprocess.Popen(args, startupinfo=si, close_fds=True)
            print(f"[OPEN_URL] Launched via UserChoice ({progid}): {url}")
            sys.stdout.flush()
            return True
        except Exception as ex:
            print(f"[OPEN_URL] UserChoice fallback ({ex}): {url}")
            sys.stdout.flush()
        rc = ctypes.windll.shell32.ShellExecuteW(None, "open", url, None, None, 1)
        if rc > 32:
            return True
    return webbrowser.open(url, new=2)


def read_json(path, default):
    with file_lock:
        try:
            with open(path, "r", encoding="utf-8") as f:
                return json.load(f)
        except Exception:
            return default


def write_json(path, data):
    with file_lock:
        tmp = path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(data, f, ensure_ascii=False, indent=2)
        os.replace(tmp, path)


def get_lan_ip(target_ip="8.8.8.8"):
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect((target_ip, 80))
        return s.getsockname()[0]
    except Exception:
        return "127.0.0.1"
    finally:
        s.close()


class MediaWorker:
    def __init__(self):
        self.proc = None
        self.ready = False

    def start(self):
        if self.proc and self.proc.poll() is None:
            return True
        try:
            creation_flags = 0x08000000 if os.name == "nt" else 0
            self.proc = subprocess.Popen(
                [
                    "powershell.exe",
                    "-NoProfile",
                    "-ExecutionPolicy",
                    "Bypass",
                    "-File",
                    WIN_MEDIA_PS1,
                ],
                stdin=subprocess.PIPE,
                stdout=subprocess.PIPE,
                stderr=subprocess.DEVNULL,
                text=True,
                encoding="utf-8",
                bufsize=1,
                creationflags=creation_flags,
            )
            line = self.proc.stdout.readline().strip()
            self.ready = line == "READY"
            return self.ready
        except Exception:
            self.ready = False
            return False

    def command(self, cmd="poll"):
        with media_lock:
            if not self.proc or self.proc.poll() is not None:
                if not self.start():
                    return dict(media_cache)
            try:
                self.proc.stdin.write(cmd + "\n")
                self.proc.stdin.flush()
                raw = self.proc.stdout.readline().strip()
                if not raw:
                    return dict(media_cache)
                data = json.loads(raw)
                thumb_b64 = data.pop("thumbB64", "") or ""
                if thumb_b64:
                    try:
                        media_cache["thumbBytes"] = base64.b64decode(thumb_b64)
                    except Exception:
                        media_cache["thumbBytes"] = b""
                else:
                    media_cache["thumbBytes"] = b""
                for k in ("title", "artist", "album", "app", "status", "volume", "muted", "thumbHash"):
                    if k in data:
                        media_cache[k] = data[k]
            except Exception:
                try:
                    if self.proc:
                        self.proc.kill()
                except Exception:
                    pass
                self.proc = None
                self.ready = False
            return {k: v for k, v in media_cache.items() if k != "thumbBytes"}


media_worker = MediaWorker()


def media_poll_loop():
    while True:
        try:
            st = media_worker.command("poll")
            if st and st.get("title"):
                record_yt_history(st.get("title"), st.get("artist") or st.get("app") or "")
        except Exception:
            pass
        time.sleep(1.2)


def wmo_desc_vi(code):
    mapping = {
        0: ("Trời quang", "clear"),
        1: ("Ít mây", "partly_cloudy"),
        2: ("Có mây", "partly_cloudy"),
        3: ("Nhiều mây", "cloudy"),
        45: ("Sương mù", "fog"),
        48: ("Sương mù", "fog"),
        51: ("Mưa phùn nhẹ", "rain"),
        53: ("Mưa phùn", "rain"),
        55: ("Mưa phùn dày", "rain"),
        61: ("Mưa nhẹ", "rain"),
        63: ("Mưa vừa", "rain"),
        65: ("Mưa to", "rain"),
        80: ("Mưa rào nhẹ", "rain"),
        81: ("Mưa rào", "rain"),
        82: ("Mưa rào lớn", "rain"),
        95: ("Dông bão", "storm"),
        96: ("Dông kèm mưa đá", "storm"),
        99: ("Dông mạnh", "storm"),
    }
    return mapping.get(code, ("Thời tiết ổn định", "cloudy"))


def fetch_weather(city="Ho Chi Minh", lat=None, lon=None):
    key = f"{city}|{lat}|{lon}"
    now = time.time()
    with weather_lock:
        if weather_cache["data"] and weather_cache["key"] == key and now - weather_cache["ts"] < 600:
            return weather_cache["data"]

    try:
        resolved_city = city
        if lat is None or lon is None:
            q = urllib.parse.quote(city or "Ho Chi Minh")
            geo_url = f"https://geocoding-api.open-meteo.com/v1/search?name={q}&count=1&language=vi&format=json"
            req = urllib.request.Request(geo_url, headers={"User-Agent": "RotissKiosk/1.0"})
            with urllib.request.urlopen(req, timeout=5) as resp:
                gdata = json.loads(resp.read().decode("utf-8"))
            results = gdata.get("results") or []
            if results:
                lat = results[0]["latitude"]
                lon = results[0]["longitude"]
                resolved_city = results[0].get("name") or city
            else:
                lat, lon = 10.8231, 106.6297

        wurl = (
            f"https://api.open-meteo.com/v1/forecast?latitude={lat}&longitude={lon}"
            f"&current_weather=true"
            f"&daily=temperature_2m_max,temperature_2m_min,weathercode,precipitation_probability_max,sunrise,sunset"
            f"&hourly=temperature_2m,precipitation_probability,weathercode,relativehumidity_2m,surface_pressure"
            f"&timezone=auto&forecast_days=7"
        )
        req = urllib.request.Request(wurl, headers={"User-Agent": "RotissKiosk/1.0"})
        with urllib.request.urlopen(req, timeout=5) as resp:
            wdata = json.loads(resp.read().decode("utf-8"))

        cw = wdata.get("current_weather") or {}
        daily = wdata.get("daily") or {}
        hourly_raw = wdata.get("hourly") or {}
        code = int(cw.get("weathercode", 1))
        desc, icon = wmo_desc_vi(code)
        tmax = (daily.get("temperature_2m_max") or [cw.get("temperature", 30)])[0]
        tmin = (daily.get("temperature_2m_min") or [cw.get("temperature", 24)])[0]

        h_times = hourly_raw.get("time") or []
        h_temps = hourly_raw.get("temperature_2m") or []
        h_pops = hourly_raw.get("precipitation_probability") or []
        h_codes = hourly_raw.get("weathercode") or []
        hum_list = hourly_raw.get("relativehumidity_2m") or []
        pres_list = hourly_raw.get("surface_pressure") or []

        cur_time_str = str(cw.get("time") or "")
        start_idx = 0
        if cur_time_str and len(cur_time_str) >= 13:
            prefix = cur_time_str[:13]
            for idx, ts_str in enumerate(h_times):
                if str(ts_str).startswith(prefix):
                    start_idx = idx
                    break

        humidity = hum_list[start_idx] if start_idx < len(hum_list) and hum_list[start_idx] is not None else (hum_list[0] if hum_list else 75)
        pressure = pres_list[start_idx] if start_idx < len(pres_list) and pres_list[start_idx] is not None else 1012

        def parse_hhmm_hour(iso_str, fallback_hr):
            try:
                tpart = str(iso_str).split("T")[1][:5]
                hh, mm = tpart.split(":")
                return round(int(hh) + int(mm) / 60.0, 3)
            except Exception:
                return fallback_hr

        sunrise_raw = (daily.get("sunrise") or [""])[0]
        sunset_raw = (daily.get("sunset") or [""])[0]
        sunrise_hr = parse_hhmm_hour(sunrise_raw, 6.0)
        sunset_hr = parse_hhmm_hour(sunset_raw, 18.0)

        hourly_compact = []
        for idx in range(start_idx, min(len(h_times), start_idx + 8)):
            t_str = str(h_times[idx])
            hr_num = int(t_str.split("T")[1][:2]) if "T" in t_str else (idx % 24)
            hh_lbl = "Bây giờ" if idx == start_idx else f"{hr_num:02d}h"
            hc = int(h_codes[idx]) if idx < len(h_codes) and h_codes[idx] is not None else code
            _, h_icon = wmo_desc_vi(hc)
            if h_icon == "clear" and (hr_num >= int(sunset_hr) or hr_num < int(sunrise_hr)):
                h_icon = "moon"
            hourly_compact.append({
                "label": hh_lbl,
                "temp": round(float(h_temps[idx]), 1) if idx < len(h_temps) and h_temps[idx] is not None else round(float(cw.get("temperature", 25)), 1),
                "pop": int(h_pops[idx]) if idx < len(h_pops) and h_pops[idx] is not None else 0,
                "code": hc,
                "icon": h_icon,
            })

        d_times = daily.get("time") or []
        d_maxs = daily.get("temperature_2m_max") or []
        d_mins = daily.get("temperature_2m_min") or []
        d_codes = daily.get("weathercode") or []
        d_pops = daily.get("precipitation_probability_max") or []
        daily_compact = []
        for idx in range(min(7, len(d_times))):
            dc = int(d_codes[idx]) if idx < len(d_codes) and d_codes[idx] is not None else code
            d_desc, d_icon = wmo_desc_vi(dc)
            daily_compact.append({
                "date": str(d_times[idx]),
                "tempMax": round(float(d_maxs[idx]), 1) if idx < len(d_maxs) and d_maxs[idx] is not None else round(float(tmax), 1),
                "tempMin": round(float(d_mins[idx]), 1) if idx < len(d_mins) and d_mins[idx] is not None else round(float(tmin), 1),
                "pop": int(d_pops[idx]) if idx < len(d_pops) and d_pops[idx] is not None else 0,
                "code": dc,
                "icon": d_icon,
                "desc": d_desc,
            })

        result = {
            "ok": True,
            "source": "pc",
            "city": resolved_city,
            "lat": round(float(lat), 4),
            "lon": round(float(lon), 4),
            "temp": round(float(cw.get("temperature", 30)), 1),
            "tempMax": round(float(tmax), 1),
            "tempMin": round(float(tmin), 1),
            "wind": round(float(cw.get("windspeed", 0)), 1),
            "windDir": int(cw.get("winddirection", 0) or 0),
            "humidity": int(humidity),
            "pressure": int(round(float(pressure))),
            "code": code,
            "desc": desc,
            "icon": icon,
            "sunrise": sunrise_raw,
            "sunset": sunset_raw,
            "sunriseHour": sunrise_hr,
            "sunsetHour": sunset_hr,
            "hourly": hourly_compact,
            "daily": daily_compact,
            "updatedAt": int(now),
        }
        with weather_lock:
            weather_cache["ts"] = now
            weather_cache["key"] = key
            weather_cache["data"] = result
        return result
    except Exception as e:
        return {
            "ok": False,
            "city": city,
            "temp": "--",
            "tempMax": "--",
            "tempMin": "--",
            "humidity": "--",
            "desc": "Không lấy được dữ liệu",
            "icon": "cloudy",
            "error": str(e),
        }


def process_bg_image(raw_path, image_id, blur_radius):
    sharp_name = f"{image_id}_sharp.jpg"
    blur_name = f"{image_id}_blur.jpg"
    sharp_path = os.path.join(ASSETS_DIR, sharp_name)
    blur_path = os.path.join(ASSETS_DIR, blur_name)
    creation_flags = 0x08000000 if os.name == "nt" else 0
    proc = subprocess.run(
        [
            "powershell.exe",
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            WIN_IMAGE_PS1,
            "-InputPath",
            raw_path,
            "-SharpOutPath",
            sharp_path,
            "-BlurOutPath",
            blur_path,
            "-BlurRadius",
            str(int(blur_radius)),
        ],
        capture_output=True,
        text=True,
        timeout=25,
        creationflags=creation_flags,
    )
    if proc.returncode != 0:
        raise RuntimeError(proc.stderr or proc.stdout or "Image processing failed")
    return sharp_name, blur_name


class StudioHandler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, format, *args):
        return

    def send_json(self, obj, code=200):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers()
        self.wfile.write(body)

    def send_bytes(self, data, content_type, code=200, cache_control="no-store"):
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", cache_control)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers()
        self.wfile.write(data)

    def read_body_json(self):
        length = int(self.headers.get("Content-Length", "0"))
        if length <= 0:
            return {}
        raw = self.rfile.read(length)
        return json.loads(raw.decode("utf-8"))

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path

        if path == "/" or path == "/index.html":
            return self.serve_file(os.path.join(STUDIO_DIR, "index.html"), "text/html; charset=utf-8")
        if path == "/styles.css":
            return self.serve_file(os.path.join(STUDIO_DIR, "styles.css"), "text/css; charset=utf-8")
        if path == "/app.js":
            return self.serve_file(os.path.join(STUDIO_DIR, "app.js"), "application/javascript; charset=utf-8")
        if path == "/liquid_glass_bg.png":
            return self.serve_file(os.path.join(STUDIO_DIR, "liquid_glass_bg.png"), "image/png")
        if path == "/liquid_water_bg.jpg":
            return self.serve_file(os.path.join(STUDIO_DIR, "liquid_water_bg.jpg"), "image/jpeg")
        if path == "/liquid_glass_overlay.png":
            return self.serve_file(os.path.join(STUDIO_DIR, "liquid_glass_overlay.png"), "image/png")
        if path == "/rotiss_youtube_sync.user.js":
            return self.serve_file(os.path.join(USERSCRIPTS_DIR, "rotiss_youtube_sync.user.js"), "application/javascript; charset=utf-8")

        if path.startswith("/assets/"):
            fname = os.path.basename(path)
            fpath = os.path.join(ASSETS_DIR, fname)
            if os.path.isfile(fpath):
                ctype = "image/jpeg" if fname.lower().endswith((".jpg", ".jpeg")) else "image/png"
                with open(fpath, "rb") as f:
                    return self.send_bytes(f.read(), ctype, 200, "public, max-age=3600")
            return self.send_json({"error": "Not found"}, 404)

        if path == "/api/config":
            cfg = read_json(CONFIG_PATH, {})
            cfg["pcIp"] = get_lan_ip(cfg.get("deviceIp", "8.8.8.8"))
            return self.send_json(cfg)

        if path == "/api/layout":
            return self.send_json(read_json(LAYOUT_PATH, {}))

        if path == "/api/backups":
            store = read_json(BACKUPS_PATH, {"lastPreTheme": None, "backups": []})
            if not isinstance(store, dict):
                store = {"lastPreTheme": None, "backups": []}
            return self.send_json({
                "ok": True,
                "lastPreTheme": store.get("lastPreTheme"),
                "backups": store.get("backups") or [],
            })

        if path == "/api/device_layout":
            qs = urllib.parse.parse_qs(parsed.query)
            cfg = read_json(CONFIG_PATH, {})
            ip = ((qs.get("ip") or [None])[0] or cfg.get("deviceIp") or "").strip()
            port = int((qs.get("port") or [None])[0] or cfg.get("devicePort") or 8766)
            if not ip:
                return self.send_json({"ok": False, "error": "Chưa có IP thiết bị"}, 400)
            try:
                req = urllib.request.Request(f"http://{ip}:{port}/layout", method="GET")
                with urllib.request.urlopen(req, timeout=3.0) as resp:
                    dev_layout = json.loads(resp.read().decode("utf-8"))
                if not isinstance(dev_layout, dict) or "widgets" not in dev_layout:
                    return self.send_json({"ok": False, "error": "Thiết bị chưa có layout hợp lệ"}, 404)
                return self.send_json({"ok": True, "layout": dev_layout, "ip": ip})
            except Exception as e:
                return self.send_json({"ok": False, "error": str(e)}, 502)

        if path == "/api/kiosk/bootstrap":
            cfg = read_json(CONFIG_PATH, {})
            layout = read_json(LAYOUT_PATH, {})
            pc_ip = get_lan_ip(cfg.get("deviceIp", "8.8.8.8"))
            port = cfg.get("serverPort", 8765)
            return self.send_json({
                "ok": True,
                "pcUrl": f"http://{pc_ip}:{port}",
                "layout": layout,
            })

        if path == "/api/media":
            state = {k: v for k, v in media_cache.items() if k != "thumbBytes"}
            return self.send_json(state)

        if path == "/api/media/thumb":
            data = media_cache.get("thumbBytes") or b""
            if not data:
                return self.send_bytes(b"", "application/octet-stream", 204)
            ctype = "image/png" if data.startswith(b"\x89PNG") else "image/jpeg"
            return self.send_bytes(data, ctype, 200)

        if path == "/api/weather":
            qs = urllib.parse.parse_qs(parsed.query)
            cfg = read_json(CONFIG_PATH, {})
            city = (qs.get("city") or [cfg.get("weatherCity", "Ho Chi Minh")])[0]
            return self.send_json(fetch_weather(city=city))

        if path == "/api/news":
            qs = urllib.parse.parse_qs(parsed.query)
            force = (qs.get("force") or ["0"])[0] == "1"
            topic = (qs.get("topic") or [""])[0]
            return self.send_json(fetch_news_vn(topic=topic, force=force))

        if path == "/api/yt_cmd":
            global yt_cmd_poll_ts
            qs = urllib.parse.parse_qs(parsed.query)
            try:
                since = int((qs.get("since") or ["0"])[0])
            except Exception:
                since = 0
            now = time.time()
            with yt_lock:
                yt_cmd_poll_ts = now
                cmd = None
                if yt_cmd_state["seq"] > since and (now - yt_cmd_state["ts"]) < 15.0:
                    cmd = {
                        "seq": yt_cmd_state["seq"],
                        "videoId": yt_cmd_state["videoId"],
                        "index": yt_cmd_state["index"],
                        "title": yt_cmd_state["title"],
                    }
            return self.send_json({"ok": True, "cmd": cmd})

        if path == "/api/yt_queue":
            now = time.time()
            with yt_lock:
                connected = (now - yt_cmd_poll_ts) < 12.0 or (yt_queue_cache["updatedAt"] > 0 and (now - yt_queue_cache["updatedAt"]) < 20.0)
                items = list(yt_queue_cache["items"])
                source = "userscript"
                list_title = yt_queue_cache["listTitle"]
                cur_vid = yt_queue_cache["currentVideoId"]
                cur_title = yt_queue_cache["currentTitle"] or media_cache.get("title", "")
                if not items and yt_history:
                    items = list(yt_history)
                    source = "history"
                    list_title = "Lịch sử phát gần đây (chưa kết nối YouTube Userscript)"
            return self.send_json({
                "ok": True,
                "connected": connected,
                "source": source,
                "currentVideoId": cur_vid,
                "currentTitle": cur_title,
                "listTitle": list_title,
                "items": items[:50],
                "updatedAt": yt_queue_cache["updatedAt"],
            })

        return self.send_json({"error": "Not found"}, 404)

    def do_POST(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        try:
            body = self.read_body_json()
        except Exception as e:
            return self.send_json({"ok": False, "error": f"Invalid JSON: {e}"}, 400)

        if path == "/api/config":
            cfg = read_json(CONFIG_PATH, {})
            for k in ("deviceIp", "devicePort", "weatherCity"):
                if k in body and body[k] is not None:
                    cfg[k] = body[k]
            write_json(CONFIG_PATH, cfg)
            return self.send_json({"ok": True, "config": cfg})

        if path == "/api/layout":
            if not body or "widgets" not in body:
                return self.send_json({"ok": False, "error": "Missing layout widgets"}, 400)
            write_json(LAYOUT_PATH, body)
            return self.send_json({"ok": True})

        if path == "/api/backup":
            lay = body.get("layout")
            if not isinstance(lay, dict) or "widgets" not in lay:
                return self.send_json({"ok": False, "error": "Missing layout widgets"}, 400)
            kind = (body.get("kind") or "manual").strip()
            ts = int(time.time())
            name = (body.get("name") or f"Backup {time.strftime('%H:%M:%S', time.localtime(ts))}").strip()
            snap_id = body.get("id") or f"bk_{ts}_{hashlib.md5(name.encode('utf-8')).hexdigest()[:6]}"
            entry = {
                "id": snap_id,
                "name": name,
                "kind": kind,
                "themeId": lay.get("themeId") or "custom",
                "widgetCount": len(lay.get("widgets") or []),
                "createdAt": ts,
                "layout": lay,
            }
            store = read_json(BACKUPS_PATH, {"lastPreTheme": None, "backups": []})
            if not isinstance(store, dict):
                store = {"lastPreTheme": None, "backups": []}
            if kind == "pre_theme":
                store["lastPreTheme"] = entry
            else:
                items = [x for x in (store.get("backups") or []) if x.get("id") != snap_id]
                items.insert(0, entry)
                store["backups"] = items[:20]
            write_json(BACKUPS_PATH, store)
            return self.send_json({"ok": True, "entry": entry, "lastPreTheme": store.get("lastPreTheme"), "backups": store.get("backups") or []})

        if path == "/api/restore":
            target_id = (body.get("id") or "").strip()
            store = read_json(BACKUPS_PATH, {"lastPreTheme": None, "backups": []})
            if not isinstance(store, dict):
                store = {"lastPreTheme": None, "backups": []}
            found = None
            if target_id == "pre_theme":
                found = store.get("lastPreTheme")
            else:
                for x in (store.get("backups") or []):
                    if x.get("id") == target_id or not target_id:
                        found = x
                        break
            if not found or not isinstance(found.get("layout"), dict):
                return self.send_json({"ok": False, "error": "Không tìm thấy bản backup"}, 404)
            write_json(LAYOUT_PATH, found["layout"])
            return self.send_json({"ok": True, "entry": found, "layout": found["layout"]})

        if path == "/api/backup/delete":
            target_id = (body.get("id") or "").strip()
            store = read_json(BACKUPS_PATH, {"lastPreTheme": None, "backups": []})
            if not isinstance(store, dict):
                store = {"lastPreTheme": None, "backups": []}
            if target_id == "pre_theme":
                store["lastPreTheme"] = None
            else:
                store["backups"] = [x for x in (store.get("backups") or []) if x.get("id") != target_id]
            write_json(BACKUPS_PATH, store)
            return self.send_json({"ok": True, "lastPreTheme": store.get("lastPreTheme"), "backups": store.get("backups") or []})

        if path == "/api/connect":
            ip = (body.get("ip") or "").strip()
            if not ip:
                return self.send_json({"ok": False, "error": "Thiếu địa chỉ IP"}, 400)
            cfg = read_json(CONFIG_PATH, {})
            cfg["deviceIp"] = ip
            port = int(body.get("port") or cfg.get("devicePort") or 8766)
            cfg["devicePort"] = port
            write_json(CONFIG_PATH, cfg)
            url = f"http://{ip}:{port}/ping"
            try:
                req = urllib.request.Request(url, method="GET")
                with urllib.request.urlopen(req, timeout=2.5) as resp:
                    info = json.loads(resp.read().decode("utf-8"))
                return self.send_json({"ok": True, "device": info, "ip": ip, "port": port})
            except Exception as e:
                return self.send_json({"ok": False, "ip": ip, "port": port, "error": str(e)})

        if path == "/api/update_ui":
            cfg = read_json(CONFIG_PATH, {})
            ip = (body.get("ip") or cfg.get("deviceIp") or "").strip()
            port = int(body.get("port") or cfg.get("devicePort") or 8766)
            layout = body.get("layout") or read_json(LAYOUT_PATH, {})
            write_json(LAYOUT_PATH, layout)
            if ip:
                cfg["deviceIp"] = ip
                cfg["devicePort"] = port
                write_json(CONFIG_PATH, cfg)

            if not ip:
                return self.send_json({"ok": False, "saved": True, "error": "Chưa có IP thiết bị"})

            pc_ip = get_lan_ip(ip)
            srv_port = int(cfg.get("serverPort") or 8765)
            payload = {
                "pcUrl": f"http://{pc_ip}:{srv_port}",
                "layout": layout,
            }
            data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
            url = f"http://{ip}:{port}/update"
            try:
                req = urllib.request.Request(
                    url,
                    data=data,
                    headers={"Content-Type": "application/json; charset=utf-8"},
                    method="POST",
                )
                with urllib.request.urlopen(req, timeout=4.0) as resp:
                    res = json.loads(resp.read().decode("utf-8"))
                return self.send_json({"ok": True, "saved": True, "device": res})
            except Exception as e:
                return self.send_json({"ok": False, "saved": True, "error": str(e)})

        if path == "/api/upload_bg":
            data_url = body.get("dataUrl") or ""
            blur_radius = int(body.get("blurRadius") or 16)
            if "," not in data_url:
                return self.send_json({"ok": False, "error": "Dữ liệu ảnh không hợp lệ"}, 400)
            header, b64 = data_url.split(",", 1)
            raw_bytes = base64.b64decode(b64)
            img_id = "bg_" + hashlib.md5(raw_bytes).hexdigest()[:10]
            ext = ".png" if "png" in header.lower() else ".jpg"
            raw_path = os.path.join(ASSETS_DIR, f"{img_id}_orig{ext}")
            with open(raw_path, "wb") as f:
                f.write(raw_bytes)
            try:
                sharp_name, blur_name = process_bg_image(raw_path, img_id, blur_radius)
                return self.send_json({
                    "ok": True,
                    "imageName": img_id,
                    "sharpUrl": f"/assets/{sharp_name}",
                    "blurUrl": f"/assets/{blur_name}",
                })
            except Exception as e:
                return self.send_json({"ok": False, "error": str(e)}, 500)

        if path == "/api/reblur":
            img_id = os.path.basename(body.get("imageName") or "")
            blur_radius = int(body.get("blurRadius") or 16)
            if not img_id:
                return self.send_json({"ok": False, "error": "Missing imageName"}, 400)
            orig = None
            for ext in (".jpg", ".png"):
                cand = os.path.join(ASSETS_DIR, f"{img_id}_orig{ext}")
                if os.path.isfile(cand):
                    orig = cand
                    break
            if not orig:
                return self.send_json({"ok": False, "error": "Image not found"}, 404)
            try:
                sharp_name, blur_name = process_bg_image(orig, img_id, blur_radius)
                return self.send_json({
                    "ok": True,
                    "imageName": img_id,
                    "sharpUrl": f"/assets/{sharp_name}?t={int(time.time())}",
                    "blurUrl": f"/assets/{blur_name}?t={int(time.time())}",
                })
            except Exception as e:
                return self.send_json({"ok": False, "error": str(e)}, 500)

        if path == "/api/open_url":
            url = (body.get("url") or "").strip()
            if not url.startswith(("http://", "https://")):
                return self.send_json({"ok": False, "error": "URL không hợp lệ"}, 400)
            try:
                opened = open_url_in_default_browser(url)
                return self.send_json({"ok": bool(opened), "url": url})
            except Exception as e:
                return self.send_json({"ok": False, "error": str(e)}, 500)

        if path == "/api/yt_queue":
            items_in = body.get("items") or []
            clean_items = []
            for it in items_in[:50]:
                if not isinstance(it, dict):
                    continue
                t = str(it.get("title") or "").strip()
                if not t:
                    continue
                clean_items.append({
                    "videoId": str(it.get("videoId") or "").strip(),
                    "title": t,
                    "channel": str(it.get("channel") or "").strip(),
                    "duration": str(it.get("duration") or "").strip(),
                    "active": bool(it.get("active", False)),
                    "kind": str(it.get("kind") or "upnext").strip(),
                })
            with yt_lock:
                yt_queue_cache["currentVideoId"] = str(body.get("currentVideoId") or "").strip()
                yt_queue_cache["currentTitle"] = str(body.get("currentTitle") or "").strip()
                yt_queue_cache["listTitle"] = str(body.get("listTitle") or "").strip()
                yt_queue_cache["items"] = clean_items
                yt_queue_cache["updatedAt"] = time.time()
            return self.send_json({"ok": True, "count": len(clean_items)})

        if path == "/api/yt_play":
            vid = str(body.get("videoId") or "").strip()
            title = str(body.get("title") or "").strip()
            try:
                idx = int(body.get("index", -1))
            except Exception:
                idx = -1
            now = time.time()
            with yt_lock:
                us_active = (now - yt_cmd_poll_ts) < 12.0
                if vid and us_active:
                    yt_cmd_state["seq"] += 1
                    yt_cmd_state["videoId"] = vid
                    yt_cmd_state["index"] = idx
                    yt_cmd_state["title"] = title
                    yt_cmd_state["ts"] = now
                    yt_queue_cache["currentVideoId"] = vid
                    if title:
                        yt_queue_cache["currentTitle"] = title
                    for it in yt_queue_cache["items"]:
                        it["active"] = (it.get("videoId") == vid)
                    return self.send_json({"ok": True, "mode": "userscript", "videoId": vid})
            if vid:
                yt_url = f"https://www.youtube.com/watch?v={urllib.parse.quote(vid)}"
                opened = open_url_in_default_browser(yt_url)
                return self.send_json({"ok": bool(opened), "mode": "browser", "url": yt_url})
            if title:
                q_url = f"https://www.youtube.com/results?search_query={urllib.parse.quote(title)}"
                opened = open_url_in_default_browser(q_url)
                return self.send_json({"ok": bool(opened), "mode": "search", "url": q_url})
            return self.send_json({"ok": False, "error": "Thiếu videoId hoặc title"}, 400)

        if path == "/api/media/control":
            action = (body.get("action") or "").strip()
            allowed = {"play_pause", "next", "prev", "vol_up", "vol_down", "mute"}
            if action == "vol_set":
                val = max(0, min(100, int(body.get("value", 50))))
                state = media_worker.command(f"vol_set:{val}")
                return self.send_json({"ok": True, "media": state})
            if action not in allowed:
                return self.send_json({"ok": False, "error": f"Unknown action: {action}"}, 400)
            state = media_worker.command(action)
            return self.send_json({"ok": True, "media": state})

        return self.send_json({"ok": False, "error": "Not found"}, 404)

    def serve_file(self, fpath, content_type):
        if not os.path.isfile(fpath):
            return self.send_json({"error": "File not found"}, 404)
        with open(fpath, "rb") as f:
            data = f.read()
        return self.send_bytes(data, content_type, 200)


def main():
    if sys.stdout is None or sys.stderr is None:
        log_path = os.path.join(DATA_DIR, "server.log")
        log_f = open(log_path, "w", encoding="utf-8", buffering=1)
        if sys.stdout is None:
            sys.stdout = log_f
        if sys.stderr is None:
            sys.stderr = log_f

    cfg = read_json(CONFIG_PATH, {})
    port = int(cfg.get("serverPort") or 8765)
    try:
        server = ThreadingHTTPServer(("0.0.0.0", port), StudioHandler)
    except OSError:
        # Port already running (e.g. second launch) — exit cleanly without error dialog
        return

    media_worker.start()
    t = threading.Thread(target=media_poll_loop, daemon=True)
    t.start()

    lan_ip = get_lan_ip(cfg.get("deviceIp", "8.8.8.8"))
    print(f"Rotiss Kiosk Studio Server running at:")
    print(f"  PC Browser : http://localhost:{port}")
    print(f"  LAN URL    : http://{lan_ip}:{port}")
    sys.stdout.flush()
    server.serve_forever()


if __name__ == "__main__":
    main()
