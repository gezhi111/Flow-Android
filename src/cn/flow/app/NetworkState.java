package cn.flow.app;

/** Default-network callbacks and the tunnel worker run on different threads. */
final class NetworkState<T> {
  static final long SETTLE_MS = 1500;
  enum Action { NORMAL, WAIT, RESTART }

  private T current;
  private boolean observed, pending;
  private long changedAt;

  synchronized void available(T network, long now) {
    if (network.equals(current)) return;
    // The first callback establishes a baseline. After loss even the same handle is a return.
    pending = observed;
    observed = true;
    current = network;
    changedAt = now;
  }

  synchronized boolean isCurrent(T network) {
    return network.equals(current);
  }

  synchronized boolean lost(T network) {
    if (!isCurrent(network)) return false;
    current = null;
    return true;
  }

  // A new engine already uses the network present when launch starts.
  synchronized void startingEngine() {
    pending = false;
  }

  synchronized Action action(long now) {
    if (observed && current == null) return Action.WAIT;
    if (!pending) return Action.NORMAL;
    return now - changedAt < SETTLE_MS ? Action.WAIT : Action.RESTART;
  }
}
