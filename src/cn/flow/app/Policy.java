package cn.flow.app;

import java.util.*;
import org.json.*;

final class Policy {
  static final String[] MODES = {"全局代理", "规则分流", "全部直连"};
  static final String DEFAULT = "10.0.0.0/8\n172.16.0.0/12\n192.168.0.0/16";
  int mode;
  String dns = "1.1.1.1", bypass = DEFAULT;
  boolean retry = true, health = false;
  Set<String> exclude = new HashSet<>();

  static long address(String ip) {
    String[] fields = ip.split("[.]", -1);
    if (fields.length != 4) throw new IllegalArgumentException();
    long value = 0;
    for (String s : fields) {
      if (!s.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(s) > 255)
        throw new IllegalArgumentException();
      value = value * 256 + Integer.parseInt(s);
    }
    return value;
  }

  static String checkDns(String ip) {
    long a = address(ip);
    if ((a >>> 24) == 0 || (a >>> 24) == 127 || (a >>> 24) >= 224 || ip.equals("10.42.0.1"))
      throw new IllegalArgumentException();
    return ip;
  }

  static String networks(String raw) {
    Set<String> out = new LinkedHashSet<>();
    for (String line : raw.split("\n")) {
      line = line.trim();
      if (line.isEmpty()) continue;
      String[] field = line.split("/", -1);
      if (field.length != 2 || !field[1].matches("[1-9]|[12][0-9]|3[0-2]"))
        throw new IllegalArgumentException();
      int n = Integer.parseInt(field[1]);
      if ((address(field[0]) & ((1L << (32 - n)) - 1)) != 0) throw new IllegalArgumentException();
      out.add(line);
      if (out.size() > 64) throw new IllegalArgumentException();
    }
    return String.join("\n", out);
  }

  JSONArray rules(int localPort) throws JSONException {
    JSONArray rules = new JSONArray();
    rules.put("AND,((IP-CIDR,127.0.0.0/8,no-resolve),(DST-PORT," + localPort + ")),REJECT");
    rules.put("IP-CIDR,0.0.0.0/32,REJECT,no-resolve");
    if (mode == 1) {
      for (String n : networks(bypass).split("\n"))
        if (!n.isEmpty()) rules.put("IP-CIDR," + n + ",DIRECT,no-resolve");
    }
    return rules.put(mode == 2 ? "MATCH,DIRECT" : "MATCH,EXIT");
  }
}
