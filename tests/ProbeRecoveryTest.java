package cn.flow.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ProbeRecoveryTest {
  private static final Exception TIMEOUT = new Engine.ProbeTimeout(Engine.ProbePhase.HTTP);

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

  private static void sustainedTimeouts() {
    Recovery session = new Recovery();
    ProbeSchedule probes = new ProbeSchedule(0);
    List<Long> restarts = new ArrayList<>();
    int deferred = 0;
    // A virtual clock, eight seconds per failed check, no device startup time.
    for (long now = 0; now + 8000 <= 900000; now += 1000) {
      if (!probes.due(now)) continue;
      now += 8000;
      if (!probes.completed(now, TIMEOUT)) {
        expect(!probes.due(now + 14999) && probes.due(now + 15000));
        continue;
      }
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
    expect(restarts.equals(Arrays.asList(91000L, 456000L, 821000L)));
    expect(deferred == 6);
    System.out.println("15 simulated minutes of probe timeout: 3 restarts, 6 deferred");
  }

  public static void main(String[] args) {
    limits();
    sustainedTimeouts();
  }
}
