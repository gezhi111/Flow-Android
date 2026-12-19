package cn.flow.app;

import static cn.flow.app.NetworkState.Action.*;

public class NetworkStateTest {
  static void expect(boolean ok) {
    if (!ok) throw new AssertionError();
  }

  public static void main(String[] args) {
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
