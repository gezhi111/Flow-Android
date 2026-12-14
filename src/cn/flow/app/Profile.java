package cn.flow.app;

import java.io.*;
import java.util.*;
import org.json.JSONObject;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.constructor.SafeConstructor;

final class Profile {
  static final String KEYS =
      "type server port uuid password username cipher alterId udp network tls servername sni flow"
          + " client-fingerprint reality-opts ws-opts grpc-opts alpn packet-encoding";

  static List<Map<String, Object>> parse(byte[] raw) throws Exception {
    if (raw.length > 2097152) throw new IOException();
    LoaderOptions opts = new LoaderOptions();
    opts.setMaxAliasesForCollections(0);
    opts.setNestingDepthLimit(24);
    opts.setAllowDuplicateKeys(false);
    Map<?, ?> root =
        new Yaml(
                new SafeConstructor(opts),
                new org.yaml.snakeyaml.representer.Representer(new DumperOptions()),
                new DumperOptions(),
                opts)
            .load(new String(raw, "UTF-8"));
    List<Map<String, Object>> list = new ArrayList<>();
    for (Object item : (List<?>) root.get("proxies")) {
      if (!(item instanceof Map)) continue;
      Map<?, ?> m = (Map<?, ?>) item;
      if (!Arrays.asList("vless", "trojan", "vmess", "ss", "socks5").contains(m.get("type"))
          || !(m.get("server") instanceof String)
          || m.containsKey("plugin")
          || m.containsKey("dialer-proxy")) continue;
      int p;
      try {
        p = Integer.parseInt(String.valueOf(m.get("port")));
      } catch (Exception e) {
        continue;
      }
      if (p < 1 || p > 65535 || Boolean.TRUE.equals(m.get("skip-cert-verify"))) continue;
      Map<String, Object> node = new LinkedHashMap<>();
      for (String k : KEYS.split(" ")) if (m.get(k) != null) node.put(k, m.get(k));
      node.put("port", p);
      node.put("name", String.valueOf(m.get("name") == null ? m.get("type") : m.get("name")));
      node.put("udp", true);
      if (list.size() >= 500) throw new IOException();
      list.add(node);
    }
    if (list.isEmpty()) throw new IOException();
    return list;
  }

  static String config(Map<String, Object> node, int port, String secret) throws Exception {
    return config(node, port, secret, new Policy());
  }

  static String config(Map<String, Object> node, int port, String secret, Policy policy)
      throws Exception {
    Map<String, Object> n = new LinkedHashMap<>(node);
    n.put("name", "EXIT");
    JSONObject j = new JSONObject();
    if (policy.mode != 2) j.put("proxies", new org.json.JSONArray().put(new JSONObject(n)));
    j.put("mode", "rule").put("rules", policy.rules(port));
    j.put("allow-lan", false).put("socks-port", port).put("log-level", "error");
    j.put("authentication", new org.json.JSONArray().put("flow:" + secret));
    return render(j);
  }

  // Android JSONStringer escapes slashes. The core's YAML parser rejects that
  // optional JSON escape. Preserve pairs of backslashes representing literal text.
  static String render(JSONObject obj) {
    String source = obj.toString();
    StringBuilder result = new StringBuilder(source.length());
    for (int i = 0; i < source.length(); i++) {
      char ch = source.charAt(i);
      if (ch == 92 && i + 1 < source.length()) {
        char next = source.charAt(++i);
        if (next != '/') result.append(ch);
        result.append(next);
      } else result.append(ch);
    }
    return result.toString();
  }

  static String bridge(int port, String secret) {
    return "tunnel:\n  mtu: 1400\n  ipv4: 10.42.0.1\nsocks5:\n  address: 127.0.0.1\n  port: "
        + port
        + "\n  udp: 'udp'\n  username: 'flow'\n  password: '"
        + secret
        + "'\n";
  }
}
