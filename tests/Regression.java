package cn.flow.app;

import static cn.flow.app.ProbeSchedule.Action.*;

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

  static void checkFragments(Engine engine, Engine.ProbePhase phase) throws Exception {
    long start = System.nanoTime();
    expectTimeout(engine, phase, phase.label);
    long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    System.out.println("Fragmented " + phase + " timeout in " + elapsed + " ms");
    require(elapsed >= 7900 && elapsed < 10000);
  }

  static void checkSchedule() {
    ProbeSchedule schedule = new ProbeSchedule(1000);
    require(!schedule.due(60999) && schedule.due(61000));
    Exception timeout = new Engine.ProbeTimeout(Engine.ProbePhase.HTTP);
    require(schedule.completed(69000, timeout) == RETRY);
    require(!schedule.due(83999) && schedule.due(84000));
    require(schedule.completed(85000, new Engine.UnexpectedStatus()) == NORMAL);
    require(!schedule.due(144999) && schedule.due(145000));
    require(schedule.completed(153000, timeout) == RETRY);
    require(schedule.completed(169000, null) == NORMAL);
    require(schedule.completed(237000, timeout) == RETRY);
    schedule.interrupted();
    require(schedule.completed(260000, timeout) == RETRY);
    require(schedule.completed(276000, new IOException()) == REQUEST_RESTART);
    System.out.println("Probe timing, streak reset and consecutive failure checks passed");
  }

  enum Change { PERIODIC_SWITCH, MANUAL_SWITCH, MANUAL_LOSS }

  static void checkHandoff(Engine engine, Change change) throws Exception {
    boolean manual = change != Change.PERIODIC_SWITCH;
    NetworkState<String> state = new NetworkState<>();
    state.available("wifi", 0);
    Path ready = Path.of("out/test/handoff.ready");
    Files.deleteIfExists(ready);
    state.startingEngine(engine.manual);
    Object ticket = manual ? engine.manual.begin() : null;
    FutureTask<Long> probe = new FutureTask<>(
        () -> manual ? engine.measureManual(ticket) : engine.measure(state));
    new Thread(probe, "handoff-test").start();
    try {
      long start = System.nanoTime();
      while (!Files.exists(ready)) {
        require(!probe.isDone() && System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5));
        Thread.sleep(10);
      }
      require(!probe.isDone());
      long switched = System.nanoTime();
      if (change == Change.MANUAL_LOSS) require(state.lost("wifi"));
      else state.available("mobile", 1000);
      try {
        probe.get(2, TimeUnit.SECONDS);
        throw new AssertionError("Stalled request returned a latency");
      } catch (ExecutionException e) {
        require(e.getCause() instanceof IOException && !(e.getCause() instanceof Engine.ProbeTimeout));
      }
      long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - switched);
      require(elapsed < 2000);
      if (manual) require(!engine.manual.publish(ticket, "stale timeout"));
      if (change == Change.MANUAL_LOSS) {
        require(state.action(3000) == NetworkState.Action.WAIT);
        state.available("wifi", 4000);
      }
      long returned = change == Change.MANUAL_LOSS ? 4000 : 1000;
      require(state.action(returned + 1499) == NetworkState.Action.WAIT);
      require(state.action(returned + 1500) == NetworkState.Action.RESTART);
      // With auto-recovery disabled, a user can still test on the same engine.
      Object fresh = engine.manual.begin();
      require(engine.measureManual(fresh) > 0 && engine.manual.publish(fresh, "ok"));
      System.out.println(change + " cancelled stalled HTTPS probe in " + elapsed
          + " ms; manual HTTPS 204 still works");
    } finally {
      Files.deleteIfExists(ready);
    }
  }

  static void checkRestart(Feed feed) throws Exception {
    File files = new File("out/test");
    String binary = new File(".deps/mih").getCanonicalPath();
    Recovery recovery = new Recovery();
    NetworkState<String> network = new NetworkState<>();
    network.available("wifi", 0);
    ProbeSchedule schedule = new ProbeSchedule(0);
    long now = 60000;
    try (Engine old = new Engine(files, binary, "recovery")) {
      network.startingEngine(old.manual);
      old.launch(feed.selected());
      for (int attempt = 0; attempt < 2; attempt++) {
        require(schedule.due(now));
        long start = System.nanoTime();
        try {
          old.measure(network);
          throw new AssertionError("Expected stalled handshake");
        } catch (Engine.ProbeTimeout timeout) {
          require(timeout.phase == Engine.ProbePhase.TLS && old.alive());
          now += TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
          require(schedule.completed(now, timeout) == (attempt == 0 ? RETRY : REQUEST_RESTART));
        }
        if (attempt == 0) {
          require(!schedule.due(now + 14999));
          now += 15000; // Advance the polling clock, not the socket timeouts.
        }
      }
      require(recovery.allowProbeRestart(now));
      // The worker has decided to replace this engine, but it is still published.
      old.requestRestart();
      require(old.restartRequested());
    }
    require(recovery.nextDelay(now) == 1000);
    now += 1000;
    try (Engine fresh = new Engine(files, binary, "recovery")) {
      network.startingEngine(fresh.manual);
      fresh.launch(feed.selected());
      require(recovery.liveAction(now, fresh.takeRestart(), network.action(now))
          == Recovery.LiveAction.CONTINUE);
      ProbeSchedule next = new ProbeSchedule(now);
      require(!next.due(now + 59999) && next.due(now + 60000));
      require(fresh.measure(network) > 0);
      require(next.completed(now + 60000, null) == NORMAL);
      PersistentRelay.checkNewConnection(fresh);
      require(!recovery.allowProbeRestart(now + 60000));
      require(fresh.alive() && !fresh.restartRequested());
      fresh.requestRestart();
      fresh.requestRestart();
      require(fresh.takeRestart() && !fresh.takeRestart());
    }
    System.out.println("Two TLS timeouts, one replacement, HTTPS 204 and new TCP echoes passed");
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
    ManualProbe retired;
    Object queued;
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
          require(schedule.completed(i * 60000L, status) == NORMAL);
          require(!schedule.due(i * 60000L + 59999));
        }
      }
      System.out.println("HTTPS 503 twice, 302 and 200 rejected without scheduling a restart");
      try {
        engine.measure();
        throw new AssertionError("Invalid status accepted");
      } catch (IOException error) {
        require(!(error instanceof Engine.UnexpectedStatus || error instanceof Engine.ProbeTimeout));
        require(schedule.completed(300000, error) == RETRY && schedule.due(315000));
      }
      expectTimeout(engine, Engine.ProbePhase.HTTP, "HTTP 响应");
      require(engine.measure() > 0);
      System.out.println("HTTPS 204 succeeded again on the same engine after timeout");
      NetworkState<String> wifi = new NetworkState<>();
      wifi.available("wifi", 0);
      PersistentRelay.check(engine, wifi);
      for (Change change : Change.values()) checkHandoff(engine, change);
      checkFragments(engine, Engine.ProbePhase.HTTP);
      long recovered = engine.measure();
      require(recovered >= 9500);
      System.out.println("HTTPS 204 after partial TLS record on the same engine in "
          + recovered + " ms across separate TLS and HTTP deadlines");
      Object cancelled = engine.manual.begin();
      engine.cancelChecks();
      require(!engine.manual.publish(cancelled, "cancelled check"));
      require(engine.manual.publish(engine.manual.begin(), "new result"));
      require(engine.manual.result().equals("new result"));
      retired = engine.manual;
      queued = retired.begin();
    }
    require(!retired.publish(queued, "late result") && retired.result().isEmpty());
    System.out.println("Cancelled and retired engine probe callbacks rejected");
    checkRestart(f);
    try (Engine stalled = new Engine(new File("out/test"),
        new File("tests/stalled_core.py").getCanonicalPath(), "stalled")) {
      stalled.launch(f.selected());
      expectTimeout(stalled, Engine.ProbePhase.LOCAL, "本地代理");
      expectTimeout(stalled, Engine.ProbePhase.CONNECT, "代理连接");
      expectTimeout(stalled, Engine.ProbePhase.TLS, "TLS 握手");
      checkFragments(stalled, Engine.ProbePhase.CONNECT);
      checkFragments(stalled, Engine.ProbePhase.TLS);
    }
  }
}
