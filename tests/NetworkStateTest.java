package cn.flow.app;

import static cn.flow.app.NetworkState.Action.*;

import java.io.IOException;
import java.net.Socket;

public class NetworkStateTest {
  static void expect(boolean ok) {
    if (!ok) throw new AssertionError();
  }

  static void checkProbeLifecycle() throws IOException {
    NetworkState<String> state = new NetworkState<>();
    try (Socket first = new Socket(); Socket next = new Socket(); Socket other = new Socket()) {
      expect(state.beginProbe(first));
      state.available("wifi", 0);
      state.available("wifi", 20);
      expect(!state.lost("old") && !first.isClosed());
      expect(!state.beginProbe(other));
      expect(state.lost("wifi") && first.isClosed());
      expect(!state.beginProbe(next));
      state.available("wifi", 50);
      expect(!state.beginProbe(next));
      state.startingEngine();
      expect(state.beginProbe(next));
      state.endProbe(first);
      state.available("mobile", 2000);
      expect(next.isClosed() && !other.isClosed());
      expect(!state.beginProbe(other));
      state.startingEngine();
      expect(state.beginProbe(other));
      state.endProbe(other);
      expect(state.lost("mobile") && !other.isClosed());
    }
  }

  private static Recovery exhausted() {
    Recovery r = new Recovery();
    expect(r.nextDelay(0) == 1000);
    expect(r.nextDelay(10000) == 4000);
    expect(r.nextDelay(30000) == 16000);
    return r;
  }

  private static void checkDeferredHandoff() {
    Recovery r = exhausted();
    NetworkState<String> s = new NetworkState<>();
    s.available("wifi", 0);
    s.available("mobile", 50000);
    expect(r.liveAction(51499, false, s.action(51499)) == Recovery.LiveAction.WAIT);
    for (long now = 51500; now < 120000; now += 400) {
      expect(r.liveAction(now, false, s.action(now)) == Recovery.LiveAction.DEFER_NETWORK);
    }
    expect(r.liveAction(119999, true, s.action(119999)) == Recovery.LiveAction.REJECT_MANUAL);
    expect(r.liveAction(120000, false, s.action(120000)) == Recovery.LiveAction.RESTART);
    expect(r.nextDelay(120000) == 16000);
    s.startingEngine();
    expect(r.liveAction(136000, false, s.action(136000)) == Recovery.LiveAction.CONTINUE);

    // A newer loss supersedes the deferred switch, even when a retry becomes available.
    r = exhausted();
    s = new NetworkState<>();
    s.available("wifi", 0);
    s.available("mobile", 50000);
    expect(r.liveAction(51500, false, s.action(51500)) == Recovery.LiveAction.DEFER_NETWORK);
    expect(s.lost("mobile"));
    expect(r.liveAction(120000, false, s.action(120000)) == Recovery.LiveAction.WAIT);
    s.available("wifi", 121000);
    expect(r.liveAction(122499, false, s.action(122499)) == Recovery.LiveAction.WAIT);
    expect(r.liveAction(122500, false, s.action(122500)) == Recovery.LiveAction.RESTART);

    // Manual denials are not queued. A failed core still has a bounded retry count.
    r = exhausted();
    expect(r.liveAction(119999, true, NORMAL) == Recovery.LiveAction.REJECT_MANUAL);
    expect(r.nextDelay(119999) == -1);
    expect(r.liveAction(120000, false, NORMAL) == Recovery.LiveAction.CONTINUE);
    expect(r.liveAction(120000, true, NORMAL) == Recovery.LiveAction.RESTART);
    expect(r.nextDelay(120000) == 16000);
    System.out.println("Deferred handoff, newer loss, manual denial and retry boundary passed");
  }

  public static void main(String[] args) throws IOException {
    checkProbeLifecycle();
    checkDeferredHandoff();
    NetworkState<String> s = new NetworkState<>();
    // No callbacks (or monitor registration failed) must not disable normal checks.
    expect(s.action(0) == NORMAL);
    s.available("wifi", 10);
    s.available(new String("wifi"), 50);
    expect(s.action(3000) == NORMAL);
    expect(s.lost("wifi"));
    expect(!s.lost("wifi") && s.action(90000) == WAIT);
    s.available("wifi", 100000);
    s.available("wifi", 101000);
    expect(s.action(101499) == WAIT && s.action(101500) == RESTART);
    s.startingEngine();
    expect(s.action(101501) == NORMAL);
    // Late callbacks for the previous network cannot invalidate the new one.
    s.available("mobile", 102000);
    expect(!s.isCurrent("wifi") && !s.lost("wifi") && s.isCurrent("mobile"));
    s.available("wifi", 102900);
    expect(s.action(103500) == WAIT);
    expect(s.action(104400) == RESTART);
    // Changes during startup remain pending. A loss cancels the pending deadline.
    s.startingEngine();
    s.available("mobile", 105000);
    expect(s.lost("mobile") && s.action(108000) == WAIT);
    s.startingEngine();
    expect(s.action(108100) == WAIT);
    s.available("mobile", 109000);
    expect(s.action(110500) == RESTART);
    s.startingEngine();
    expect(s.action(110501) == NORMAL);
    System.out.println("Network loss, same-network return, handoff and startup checks passed");
  }
}
