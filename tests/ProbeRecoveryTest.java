package cn.flow.app;

import static cn.flow.app.ProbeSchedule.Action.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ProbeRecoveryTest {

  private static void expect(boolean ok) {
    if (!ok) throw new AssertionError();
  }

  private static void limits() {
    Recovery session = new Recovery();
    expect(session.allowProbeRestart(91000));
    expect(session.nextDelay(91000) == 1000);
    // A manual restart or network handoff still uses only the shared budget.
    expect(session.nextDelay(93000) == 4000);
    expect(!session.allowProbeRestart(390999));
    expect(session.allowProbeRestart(391000));
    expect(session.nextDelay(391000) == 1000);
    expect(new Recovery().allowProbeRestart(391001));

    Recovery busy = new Recovery();
    expect(busy.nextDelay(0) == 1000);
    expect(busy.nextDelay(1) == 4000);
    expect(busy.nextDelay(2) == 16000);
    expect(!busy.allowProbeRestart(119999));
    // A denial does not spend a retry or start the five-minute cooldown.
    expect(busy.allowProbeRestart(120000));
    expect(busy.nextDelay(120000) == 16000);
    System.out.println("Probe cooldown boundary and shared restart budget passed");
  }

  private static void timeoutPairs() {
    for (Engine.ProbePhase first : Engine.ProbePhase.values()) {
      for (Engine.ProbePhase second : Engine.ProbePhase.values()) {
        ProbeSchedule probes = new ProbeSchedule(0);
        expect(probes.completed(68000, new Engine.ProbeTimeout(first)) == RETRY);
        boolean httpOnly = first == Engine.ProbePhase.HTTP && second == Engine.ProbePhase.HTTP;
        expect(probes.completed(91000, new Engine.ProbeTimeout(second))
            == (httpOnly ? KEEP_AFTER_HTTP_TIMEOUTS : REQUEST_RESTART));
        expect(!probes.due(150999) && probes.due(151000));
        expect(probes.completed(159000, new Engine.ProbeTimeout(first)) == RETRY);
      }
    }
    System.out.println("All timeout phase pairs and fresh failure streaks passed");
  }

  private static void sustainedTimeouts(Engine.ProbePhase phase) {
    Exception timeout = new Engine.ProbeTimeout(phase);
    Recovery session = new Recovery();
    ProbeSchedule probes = new ProbeSchedule(0);
    List<Long> restarts = new ArrayList<>();
    int deferred = 0, kept = 0;
    // A virtual clock, eight seconds per failed check, no device startup time.
    for (long now = 0; now + 8000 <= 900000; now += 1000) {
      if (!probes.due(now)) continue;
      now += 8000;
      ProbeSchedule.Action decision = probes.completed(now, timeout);
      if (decision == RETRY) {
        expect(!probes.due(now + 14999) && probes.due(now + 15000));
        continue;
      }
      if (decision == KEEP_AFTER_HTTP_TIMEOUTS) {
        kept++;
        expect(!probes.due(now + 59999) && probes.due(now + 60000));
        continue;
      }
      expect(decision == REQUEST_RESTART);
      if (!session.allowProbeRestart(now)) {
        deferred++;
        expect(!probes.due(now + 59999) && probes.due(now + 60000));
        continue;
      }
      restarts.add(now);
      int delay = session.nextDelay(now);
      expect(delay == 1000);
      probes = new ProbeSchedule(now + delay);
    }
    if (phase == Engine.ProbePhase.HTTP) {
      expect(restarts.isEmpty() && deferred == 0 && kept == 9);
      System.out.println("15 simulated minutes of HTTP timeouts: 0 restarts, 9 pairs retained");
      return;
    }
    expect(kept == 0);
    expect(restarts.equals(Arrays.asList(91000L, 456000L, 821000L)));
    expect(deferred == 6);
    System.out.println("15 simulated minutes of proxy connect timeouts: 3 restarts, 6 deferred");
  }

  public static void main(String[] args) {
    limits();
    timeoutPairs();
    sustainedTimeouts(Engine.ProbePhase.HTTP);
    sustainedTimeouts(Engine.ProbePhase.CONNECT);
  }
}
