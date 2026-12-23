package cn.flow.app;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.spec.SecretKeySpec;

public class Regression {
  static void require(boolean ok) {
    if (!ok) throw new AssertionError();
  }

  static void expectTimeout(Engine engine, Engine.ProbePhase phase, String label) throws Exception {
    try {
      engine.measure();
      throw new AssertionError("Expected timeout at " + phase);
    } catch (Engine.ProbeTimeout timeout) {
      require(timeout.phase == phase && label.equals(timeout.getMessage()));
      require(timeout.getCause() == null && timeout.getSuppressed().length == 0);
      System.out.println("Probe timeout stage verified: " + phase);
    }
  }

  static void checkSchedule() {
    ProbeSchedule schedule = new ProbeSchedule(1000);
    require(!schedule.due(60999) && schedule.due(61000));
    Exception timeout = new Engine.ProbeTimeout(Engine.ProbePhase.HTTP);
    require(!schedule.completed(69000, timeout));
    require(!schedule.due(83999) && schedule.due(84000));
    require(!schedule.completed(85000, new Engine.UnexpectedStatus()));
    require(!schedule.due(144999) && schedule.due(145000));
    require(!schedule.completed(153000, timeout));
    require(!schedule.completed(169000, null));
    require(!schedule.completed(237000, timeout));
    schedule.interrupted();
    require(!schedule.completed(260000, timeout));
    require(schedule.completed(276000, new IOException()));
    System.out.println("Probe timing, streak reset and consecutive failure checks passed");
  }

  static void checkHandoff(Engine engine) throws Exception {
    NetworkState<String> state = new NetworkState<>();
    state.available("wifi", 0);
    Path ready = Path.of("out/test/handoff.ready");
    Files.deleteIfExists(ready);
    FutureTask<Long> probe = new FutureTask<>(() -> engine.measure(state));
    new Thread(probe, "handoff-test").start();
    try {
      long start = System.nanoTime();
      while (!Files.exists(ready)) {
        require(!probe.isDone() && System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5));
        Thread.sleep(10);
      }
      require(!probe.isDone());
      long switched = System.nanoTime();
      state.available("mobile", 1000);
      try {
        probe.get(2, TimeUnit.SECONDS);
        throw new AssertionError("Stalled request returned a latency");
      } catch (ExecutionException e) {
        require(e.getCause() instanceof IOException && !(e.getCause() instanceof Engine.ProbeTimeout));
      }
      long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - switched);
      require(elapsed < 2000 && state.action(2499) == NetworkState.Action.WAIT);
      require(state.action(2500) == NetworkState.Action.RESTART);
      require(engine.measure() > 0);
      System.out.println("Handoff cancelled stalled HTTPS probe in " + elapsed
          + " ms; manual HTTPS 204 still works");
    } finally {
      Files.deleteIfExists(ready);
    }
  }

  public static void main(String[] args) throws Exception {
    String a = "  - {name: A, type: socks5, server: 127.0.0.1, port: 31234}\n";
    String b = a.replace("name: A", "name: B");
    byte[] doc = ("proxies:\n" + a + b).getBytes();
    String link = "https://test.invalid/sub?token=secret";
    for (String url :
        new String[] {
          "http://test.invalid",
          "file:///tmp/1",
          "https://me@test.invalid/",
          "https://",
          "https://x:70000"
        }) {
      try {
        Feed.check(url);
        throw new AssertionError();
      } catch (Exception ok) {
      }
    }
    try {
      Feed.read(new ByteArrayInputStream(new byte[Feed.MAX + 1]));
      throw new AssertionError();
    } catch (IOException ok) {
    }
    Feed f = new Feed("订阅", link, 1, doc, 1);
    require(f.replace(("proxies:\n" + b + a).getBytes()).index == 0);
    try {
      f.replace("proxies: []".getBytes());
      throw new AssertionError();
    } catch (Exception ok) {
    }
    require(f.selected().get("name").equals("B"));
    Catalog cat = new Catalog();
    cat.feeds.add(f);
    cat.feeds.add(new Feed("本地", "", 2, doc, 0));
    cat.current = 1;
    SecretKeySpec key = new SecretKeySpec(new byte[32], "AES");
    byte[] enc = cat.seal(key);
    require(!new String(enc, "ISO-8859-1").contains("secret"));
    Catalog decoded = Catalog.open(key, enc);
    require(
        decoded.current == 1
            && decoded.feeds.get(0).index == 1
            && decoded.feeds.get(0).link.equals(link));
    enc[20] ^= 1;
    try {
      Catalog.open(key, enc);
      throw new AssertionError();
    } catch (javax.crypto.AEADBadTagException ok) {
    }
    for (int i = 0; i < 125; i++) Events.note("test" + i);
    require(Events.show().split("\n").length == 120);
    Events.clear();
    require(Events.show().isEmpty());
    System.out.println("Catalog, encryption, feed validation and log tests passed");
    checkSchedule();
    if (args.length == 0) return;
    byte[] fresh = Feed.download("https://localhost:31235/ok");
    require(Arrays.equals(fresh, "proxies: []".getBytes()));
    for (String path : new String[] {"/bad", "/redirect"}) {
      try {
        Feed.download("https://localhost:31235" + path);
        throw new AssertionError();
      } catch (IOException ok) {
      }
    }
    try (Engine engine =
        new Engine(new File("out/test"), new File(".deps/mih").getCanonicalPath(), "probe")) {
      engine.validate(f);
      Feed invalid = f.replace(("proxies:\n" + a.replace("socks5", "vless")).getBytes());
      try {
        engine.validate(invalid);
        throw new AssertionError();
      } catch (IOException ok) {
      }
      require(!new File("out/test/probe/config.yaml").exists());
      engine.launch(f.selected());
      System.out.println("HTTPS via Mihomo + local mock SOCKS: " + engine.measure() + " ms");
      ProbeSchedule schedule = new ProbeSchedule(0);
      for (int i = 1; i <= 4; i++) {
        try {
          engine.measure();
          throw new AssertionError("Non-204 response counted as latency");
        } catch (Engine.UnexpectedStatus status) {
          require(status.getMessage() == null && status.getCause() == null);
          require(!schedule.completed(i * 60000L, status));
          require(!schedule.due(i * 60000L + 59999));
        }
      }
      System.out.println("HTTPS 503 twice, 302 and 200 rejected without scheduling a restart");
      try {
        engine.measure();
        throw new AssertionError("Invalid status accepted");
      } catch (IOException error) {
        require(!(error instanceof Engine.UnexpectedStatus || error instanceof Engine.ProbeTimeout));
        require(!schedule.completed(300000, error) && schedule.due(315000));
      }
      expectTimeout(engine, Engine.ProbePhase.HTTP, "HTTP 响应");
      require(engine.measure() > 0);
      System.out.println("HTTPS 204 succeeded again on the same engine after timeout");
      NetworkState<String> wifi = new NetworkState<>();
      wifi.available("wifi", 0);
      long start = System.nanoTime();
      try {
        engine.measure(wifi);
        throw new AssertionError("Late fragmented status accepted");
      } catch (Engine.ProbeTimeout timeout) {
        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        // Include TLS cleanup. The peer withholds the rest until second 11.
        require(timeout.phase == Engine.ProbePhase.HTTP && elapsed >= 7900 && elapsed < 10000);
        require(wifi.action(elapsed) == NetworkState.Action.NORMAL);
        System.out.println("Slow HTTP prefix timed out after " + elapsed + " ms");
      }
      require(engine.measure(wifi) > 0);
      System.out.println("Timely split 204 succeeded without an engine or network change");
      checkHandoff(engine);
    }
    try (Engine stalled = new Engine(new File("out/test"),
        new File("tests/stalled_core.py").getCanonicalPath(), "stalled")) {
      stalled.launch(f.selected());
      expectTimeout(stalled, Engine.ProbePhase.LOCAL, "本地代理");
      expectTimeout(stalled, Engine.ProbePhase.CONNECT, "代理连接");
      expectTimeout(stalled, Engine.ProbePhase.TLS, "TLS 握手");
    }
  }
}
