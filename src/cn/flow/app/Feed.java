package cn.flow.app;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.HttpsURLConnection;

final class Feed {
  static final int MAX = 2 * 1024 * 1024;

  static byte[] read(InputStream stream) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    byte[] chunk = new byte[8192];
    long start = System.nanoTime();
    for (int n; (n = stream.read(chunk)) != -1; ) {
      if (n + bytes.size() > MAX) throw new IOException();
      if (System.nanoTime() - start > 25000000000L) throw new SocketTimeoutException();
      bytes.write(chunk, 0, n);
    }
    return bytes.toByteArray();
  }

  static URL check(String s) throws Exception {
    URI uri = new URI(s);
    if (!"https".equalsIgnoreCase(uri.getScheme())
        || uri.getHost() == null
        || uri.getUserInfo() != null
        || uri.getFragment() != null
        || s.length() > 4096
        || uri.getPort() == 0
        || uri.getPort() > 65535) throw new IOException();
    return uri.toURL();
  }

  static byte[] download(String s) throws Exception {
    HttpsURLConnection c = (HttpsURLConnection) check(s).openConnection(Proxy.NO_PROXY);
    c.setUseCaches(false);
    c.setConnectTimeout(8000);
    c.setReadTimeout(10000);
    c.setInstanceFollowRedirects(false);
    c.setRequestProperty("User-Agent", "clash.meta/1.19.34 Flow/1.0");
    c.setRequestProperty("Accept-Encoding", "gzip");
    try {
      if (c.getResponseCode() != 200) throw new IOException();
      try (InputStream in = c.getInputStream()) {
        if (!"gzip".equalsIgnoreCase(c.getContentEncoding())) return read(in);
        try (GZIPInputStream gz = new GZIPInputStream(in)) {
          return read(gz);
        }
      }
    } finally {
      c.disconnect();
    }
  }

  final String title, link;
  final long updated;
  final byte[] raw;
  final List<Map<String, Object>> nodes;
  int index;

  Feed(String title, String link, long time, byte[] raw, int index) throws Exception {
    if (!link.isEmpty()) check(link);
    this.title = title;
    this.link = link;
    updated = time;
    this.raw = raw;
    nodes = Profile.parse(raw);
    this.index = index >= 0 && index < nodes.size() ? index : 0;
  }

  Map<String, Object> selected() {
    return nodes.get(index);
  }

  Feed replace(byte[] fresh) throws Exception {
    Feed next = new Feed(title, link, System.currentTimeMillis(), fresh, 0);
    for (int i = 0; i < next.nodes.size(); i++) {
      Map<String, Object> n = next.nodes.get(i);
      if (n.get("name").equals(selected().get("name"))
          && n.get("type").equals(selected().get("type"))) {
        next.index = i;
        break;
      }
    }
    return next;
  }
}
