package cn.flow.app;

import java.io.*;
import java.net.*;
import java.util.Map;
import java.util.concurrent.*;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import static cn.flow.app.Regression.require;

/** Two one-shot SOCKS connections through the same core as the HTTPS probe. */
final class PersistentRelay {
  private final DataInputStream in;
  private final DataOutputStream out;

  private PersistentRelay(Socket socket, Map<?, ?> proxy) throws IOException {
    int port = (Integer) proxy.get("port");
    socket.connect(new InetSocketAddress("127.0.0.1", port), 3000);
    socket.setSoTimeout(3000);
    in = new DataInputStream(socket.getInputStream());
    out = new DataOutputStream(socket.getOutputStream());
    out.write(new byte[] {5, 1, 2});
    require(in.readUnsignedShort() == 0x0502);
    out.writeByte(1);
    for (String field : new String[] {"username", "password"}) {
      byte[] value = proxy.get(field).toString().getBytes("US-ASCII");
      out.writeByte(value.length);
      out.write(value);
    }
    require(in.readUnsignedShort() == 0x0100);
    out.write(new byte[] {5, 1, 0, 1, 127, 0, 0, 1});
    out.writeShort(31237);
    require(in.readInt() == 0x05000001);
    in.readFully(new byte[6]);
  }

  private void echo(int seq) throws IOException {
    out.writeInt(seq);
    require(in.readInt() == seq);
  }

  private static Engine.ProbeTimeout slowProbe(Engine engine, NetworkState<String> wifi) throws Exception {
    long start = System.nanoTime();
    try {
      engine.measure(wifi);
      throw new AssertionError("Late fragmented status accepted");
    } catch (Engine.ProbeTimeout timeout) {
      require(timeout.phase == Engine.ProbePhase.HTTP);
      long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
      require(elapsed >= 7900 && elapsed < 10000);
      return timeout;
    }
  }

  private static Map<?, ?> proxyFor(Engine engine) {
    Map<?, ?> bridge = new Yaml(new SafeConstructor(new LoaderOptions())).load(engine.bridge());
    return (Map<?, ?>) bridge.get("socks5");
  }

  static void checkNewConnection(Engine engine) throws IOException {
    try (Socket socket = new Socket()) {
      PersistentRelay relay = new PersistentRelay(socket, proxyFor(engine));
      relay.echo(1);
      relay.echo(2);
    }
  }

  static void check(Engine engine, NetworkState<String> wifi) throws Exception {
    int seconds = Integer.parseInt(System.getenv().getOrDefault("FLOW_SOAK_SECONDS", "0"));
    Map<?, ?> proxy = proxyFor(engine);
    try (Socket first = new Socket(); Socket second = new Socket()) {
      PersistentRelay active = new PersistentRelay(first, proxy);
      PersistentRelay idle = new PersistentRelay(second, proxy);
      idle.echo(-1);
      int seq = 0;
      long opened = System.nanoTime();
      do {
        active.echo(++seq);
        if (seconds > 0) Thread.sleep(1000);
      } while (System.nanoTime() - opened < TimeUnit.SECONDS.toNanos(seconds));

      ProbeSchedule schedule = new ProbeSchedule(0);
      long now = 60000;
      for (int attempt = 1; attempt <= 2; attempt++) {
        require(schedule.due(now));
        FutureTask<Engine.ProbeTimeout> probe = new FutureTask<>(() -> slowProbe(engine, wifi));
        long start = System.nanoTime();
        new Thread(probe, "slow-response-test").start();
        int before = seq;
        while (!probe.isDone()) {
          require(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(10));
          active.echo(++seq);
          Thread.sleep(250);
        }
        Engine.ProbeTimeout failure = probe.get();
        now += TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        require(engine.alive() && wifi.action(now) == NetworkState.Action.NORMAL);
        require(seq - before >= 2);
        System.out.println("HTTP timeout " + attempt + ": " + (seq - before) + " concurrent echoes");
        ProbeSchedule.Action expected = attempt == 1
            ? ProbeSchedule.Action.RETRY : ProbeSchedule.Action.KEEP_AFTER_HTTP_TIMEOUTS;
        require(schedule.completed(now, failure) == expected);
        // Advance only the scheduling clock. The sockets and timeout waits are real.
        now += attempt == 1 ? 15000 : 60000;
        require(!schedule.due(now - 1) && schedule.due(now));
      }
      active.echo(++seq);
      idle.echo(-2);
      long held = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - opened);
      require(engine.measure(wifi) > 0);
      require(schedule.completed(now, null) == ProbeSchedule.Action.NORMAL);
      active.echo(++seq);
      idle.echo(-3);
      System.out.println("Active and idle TCP streams survived two timeouts and split 204; "
          + seq + " active echoes, idle gap " + held + " ms");

      // Use a fresh virtual retry window while keeping the same two real sockets.
      Recovery busy = new Recovery();
      require(busy.nextDelay(now) == 1000);
      require(busy.nextDelay(now + 10000) == 4000);
      require(busy.nextDelay(now + 30000) == 16000);
      wifi.available("mobile", now + 50000);
      long settled = now + 51500;
      require(busy.liveAction(settled, false, wifi.action(settled))
          == Recovery.LiveAction.DEFER_NETWORK);
      require(busy.liveAction(settled, true, wifi.action(settled))
          == Recovery.LiveAction.REJECT_MANUAL);
      active.echo(++seq);
      idle.echo(-4);
      require(engine.alive());
      System.out.println("Both original streams echoed with a deferred handoff and denied manual retry");
    }
  }
}
