package cn.flow.app;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;

public class Routing {
  static void expect(boolean ok) {
    if (!ok) throw new AssertionError();
  }

  static void reject(Runnable test) {
    try {
      test.run();
      throw new AssertionError();
    } catch (IllegalArgumentException ok) {
    }
  }

  public static void main(String[] args) throws Exception {
    for (String ip :
        new String[] {
          "0.0.0.0",
          "127.0.0.1",
          "256.1.1.1",
          "01.1.1.1",
          "example.com",
          "224.0.0.1",
          "8.8.8.8,REJECT"
        }) reject(() -> Policy.checkDns(ip));
    for (String n :
        new String[] {"1.1.1.1/23", "10.0.0.0/0", "10.0.0.0/33", "10.0.0.0/8,DIRECT", "bogus"})
      reject(() -> Policy.networks(n));
    expect(Policy.networks("10.0.0.0/8\n10.0.0.0/8").equals("10.0.0.0/8"));
    expect(Policy.checkDns("9.9.9.9").equals("9.9.9.9"));
    Results r = new Results();
    r.times.put(0, 130L);
    r.times.put(1, Long.MAX_VALUE);
    r.times.put(2, 25L);
    expect(r.order(4).equals(Arrays.asList(2, 0, 1, 3)));
    Recovery guard = new Recovery();
    expect(
        guard.nextDelay(0) == 1000 && guard.nextDelay(1) == 4000 && guard.nextDelay(10) == 16000);
    expect(guard.nextDelay(119999) == -1 && guard.nextDelay(120010) == 1000);
    System.out.println("DNS, CIDR, ranking and recovery checks passed");
    Map<String, Object> node =
        Profile.parse(
                "proxies: [{name: local, type: socks5, server: 127.0.0.1, port: 31238}]".getBytes())
            .get(0);
    Policy p = new Policy();
    File folder = new File("out/test/route");
    folder.mkdirs();
    for (int mode = 0; mode < 3; mode++) {
      p.mode = mode;
      p.bypass = "127.0.0.0/8";
      String s = Profile.config(node, 31236, "demo", p);
      JSONObject json = new JSONObject(s);
      JSONArray arr = json.getJSONArray("rules");
      expect(arr.length() == (mode == 1 ? 4 : 3));
      expect(arr.getString(arr.length() - 1).equals(mode == 2 ? "MATCH,DIRECT" : "MATCH,EXIT"));
      expect(json.has("proxies") == (mode != 2));
      Files.write(new File(folder, "mode" + mode).toPath(), s.getBytes("UTF-8"));
    }
    for (int i = 0; i < 30; i++) {
      p.mode = i % 3;
      try (Engine e = new Engine(folder, new File(".deps/mih").getCanonicalPath(), "cycle")) {
        e.launch(node, p);
        expect(e.alive());
      }
      expect(!new File(folder, "cycle/config.yaml").exists());
    }
    System.out.println("30 native core start, auth, stop and cleanup cycles passed");
  }
}
