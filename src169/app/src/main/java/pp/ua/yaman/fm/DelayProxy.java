package pp.ua.yaman.fm;

import java.io.*;
import java.net.*;
import java.util.concurrent.*;

/** Local loopback server: downloads the real stream and hands it to the player delayed by N seconds. */
public class DelayProxy {
    final String url; final long delayMs; ServerSocket ss; volatile boolean dead;
    public DelayProxy(String url, int sec) { this.url = url; this.delayMs = sec * 1000L; }

    public int start() throws IOException {
        ss = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
        new Thread(() -> {
            while (!dead) {
                try { final Socket c = ss.accept(); new Thread(() -> serve(c)).start(); }
                catch (Exception e) { return; }
            }
        }).start();
        return ss.getLocalPort();
    }
    public void stop() { dead = true; try { ss.close(); } catch (Exception ignored) {} }

    static class Chunk { final byte[] b; final int n; final long t; Chunk(byte[] b, int n, long t) { this.b = b; this.n = n; this.t = t; } }

    void serve(Socket c) {
        HttpURLConnection hc = null;
        try {
            // read and ignore the player's request headers
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()));
            String line; while ((line = r.readLine()) != null && !line.isEmpty()) {}
            String u = url;
            for (int i = 0; i < 6; i++) {
                hc = (HttpURLConnection) new URL(u).openConnection();
                hc.setInstanceFollowRedirects(false); hc.setConnectTimeout(10000); hc.setReadTimeout(20000);
                hc.setRequestProperty("User-Agent", "YamanFM/4"); hc.setRequestProperty("Icy-MetaData", "0");
                int code = hc.getResponseCode();
                if (code >= 300 && code < 400 && hc.getHeaderField("Location") != null) { u = new URL(new URL(u), hc.getHeaderField("Location")).toString(); hc.disconnect(); continue; }
                if (code >= 400) throw new IOException("http " + code);
                break;
            }
            String ct = hc.getContentType(); if (ct == null) ct = "audio/mpeg";
            final OutputStream out = c.getOutputStream();
            out.write(("HTTP/1.0 200 OK\r\nContent-Type: " + ct + "\r\nConnection: close\r\n\r\n").getBytes("ISO-8859-1")); out.flush();
            final LinkedBlockingQueue<Chunk> q = new LinkedBlockingQueue<>();
            final Chunk END = new Chunk(null, -1, 0);
            final InputStream in = hc.getInputStream();
            Thread rd = new Thread(() -> {
                try {
                    byte[] buf = new byte[4096]; int n;
                    while (!dead && (n = in.read(buf)) > 0) { q.add(new Chunk(buf.clone(), n, System.currentTimeMillis())); }
                } catch (Exception ignored) {}
                q.add(END);
            });
            rd.start();
            while (!dead) {
                Chunk ch = q.take();
                if (ch == END) break;
                long wait = ch.t + delayMs - System.currentTimeMillis();
                if (wait > 0) Thread.sleep(wait);
                out.write(ch.b, 0, ch.n);
            }
        } catch (Exception ignored) {
        } finally {
            try { c.close(); } catch (Exception ignored) {}
            if (hc != null) hc.disconnect();
        }
    }
}
