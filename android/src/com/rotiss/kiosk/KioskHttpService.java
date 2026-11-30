package com.rotiss.kiosk;

import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;

public class KioskHttpService extends Service {
    public static final String PREFS = "rotiss_kiosk_prefs";
    public static final String ACTION_LAYOUT_UPDATED = "com.rotiss.kiosk.LAYOUT_UPDATED";
    public static final int PORT = 8766;

    private volatile boolean running = false;
    private ServerSocket serverSocket;

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                runServer();
            }
        }, "KioskHttpServer").start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void runServer() {
        try {
            serverSocket = new ServerSocket(PORT);
            while (running) {
                final Socket client = serverSocket.accept();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        handleClient(client);
                    }
                }).start();
            }
        } catch (Exception ignored) {}
    }

    private void handleClient(Socket sock) {
        try {
            sock.setSoTimeout(5000);
            InputStream in = sock.getInputStream();
            ByteArrayOutputStream headerBuf = new ByteArrayOutputStream();
            int prev = 0, cur;
            int headerEndMatch = 0;
            while ((cur = in.read()) != -1) {
                headerBuf.write(cur);
                if (cur == '\n' && prev == '\r') {
                    headerEndMatch++;
                    if (headerEndMatch == 2) break;
                } else if (cur != '\r') {
                    headerEndMatch = 0;
                }
                prev = cur;
                if (headerBuf.size() > 32768) break;
            }
            String headerText = new String(headerBuf.toByteArray(), "UTF-8");
            String[] lines = headerText.split("\r\n");
            if (lines.length == 0) { sock.close(); return; }
            String[] reqParts = lines[0].split(" ");
            String method = reqParts.length > 0 ? reqParts[0] : "GET";
            String path = reqParts.length > 1 ? reqParts[1] : "/";

            int contentLength = 0;
            for (int i = 1; i < lines.length; i++) {
                String lo = lines[i].toLowerCase();
                if (lo.startsWith("content-length:")) {
                    contentLength = Integer.parseInt(lines[i].substring(15).trim());
                }
            }

            byte[] bodyBytes = new byte[0];
            if (contentLength > 0 && contentLength < 2 * 1024 * 1024) {
                bodyBytes = new byte[contentLength];
                int readTotal = 0;
                while (readTotal < contentLength) {
                    int r = in.read(bodyBytes, readTotal, contentLength - readTotal);
                    if (r <= 0) break;
                    readTotal += r;
                }
            }

            if ("GET".equals(method) && path.startsWith("/ping")) {
                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("model", Build.MODEL);
                res.put("sdk", Build.VERSION.SDK_INT);
                res.put("app", "RotissKiosk");
                writeResponse(sock, 200, res.toString());
            } else if ("GET".equals(method) && path.startsWith("/layout")) {
                String jsonStr = getSharedPreferences(PREFS, MODE_PRIVATE).getString("layoutJson", "{}");
                writeResponse(sock, 200, jsonStr);
            } else if ("POST".equals(method) && path.startsWith("/update")) {
                String jsonStr = new String(bodyBytes, "UTF-8");
                JSONObject payload = new JSONObject(jsonStr);
                String pcUrl = payload.optString("pcUrl", "");
                JSONObject layout = payload.optJSONObject("layout");
                if (layout != null) {
                    SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
                    SharedPreferences.Editor ed = sp.edit();
                    if (pcUrl.length() > 0) ed.putString("pcUrl", pcUrl);
                    ed.putString("layoutJson", layout.toString());
                    ed.commit();

                    // Download background image if configured
                    JSONObject bg = layout.optJSONObject("background");
                    if (bg != null && pcUrl.length() > 0) {
                        String bgMode = bg.optString("mode", "");
                        String imgName = bg.optString("imageName", "");
                        if (imgName.length() > 0 && ("image".equals(bgMode) || "image_blur_pan".equals(bgMode))) {
                            String suffix = "image_blur_pan".equals(bgMode) ? "_blur.jpg" : "_sharp.jpg";
                            downloadBgImage(pcUrl + "/assets/" + imgName + suffix, imgName + suffix);
                        }
                    }

                    Intent bc = new Intent(ACTION_LAYOUT_UPDATED);
                    sendBroadcast(bc);
                    JSONObject ok = new JSONObject();
                    ok.put("ok", true);
                    writeResponse(sock, 200, ok.toString());
                } else {
                    writeResponse(sock, 400, "{\"ok\":false,\"error\":\"Missing layout\"}");
                }
            } else {
                writeResponse(sock, 404, "{\"ok\":false}");
            }
        } catch (Exception e) {
            try {
                writeResponse(sock, 500, "{\"ok\":false}");
            } catch (Exception ignored) {}
        } finally {
            try { sock.close(); } catch (Exception ignored) {}
        }
    }

    private void downloadBgImage(String urlStr, String localName) {
        try {
            URL url = new URL(urlStr);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(8000);
            if (conn.getResponseCode() == 200) {
                File out = new File(getFilesDir(), localName);
                BufferedInputStream bis = new BufferedInputStream(conn.getInputStream());
                FileOutputStream fos = new FileOutputStream(out);
                byte[] buf = new byte[8192];
                int n;
                while ((n = bis.read(buf)) > 0) fos.write(buf, 0, n);
                fos.flush();
                fos.close();
                bis.close();
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("bgImagePath", out.getAbsolutePath()).commit();
            }
            conn.disconnect();
        } catch (Exception ignored) {}
    }

    private void writeResponse(Socket sock, int code, String body) throws Exception {
        byte[] b = body.getBytes("UTF-8");
        String status = code == 200 ? "OK" : (code == 400 ? "Bad Request" : "Error");
        String hdr = "HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + b.length + "\r\n"
                + "Connection: close\r\n\r\n";
        sock.getOutputStream().write(hdr.getBytes("UTF-8"));
        sock.getOutputStream().write(b);
        sock.getOutputStream().flush();
    }
}
