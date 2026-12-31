package cn.flow.app;

import java.io.IOException;
import java.net.Socket;

/** Default-network callbacks and the tunnel worker run on different threads. */
final class NetworkState<T> {
  static final long SETTLE_MS = 1500;
  enum Action { NORMAL, WAIT, RESTART }

  private T current;
  private boolean observed, pending;
  private long changedAt;

  private Socket probe;
  private ManualProbe manual;

  // Register before any blocking I/O, including when a callback raced the worker's last poll.
  synchronized boolean beginProbe(Socket socket) {
    if (pending || (observed && current == null) || probe != null) return false;
    probe = socket;
    return true;
  }

  synchronized void endProbe(Socket socket) {
    if (probe == socket) probe = null;
  }

  private static void cancelProbe(Socket socket) {
    if (socket == null) return;
    try {
      socket.close();
    } catch (IOException ignored) {
    }
  }

  void available(T network, long now) {
    Socket stale, staleManual;
    synchronized (this) {
      if (network.equals(current)) return;
      // The first callback establishes a baseline. After loss even the same handle is a return.
      pending = observed;
      observed = true;
      current = network;
      changedAt = now;
      if (!pending) return;
      staleManual = manual == null ? null : manual.clear();
      stale = probe;
      probe = null;
    }
    cancelProbe(stale);
    cancelProbe(staleManual);
  }

  synchronized boolean isCurrent(T network) {
    return network.equals(current);
  }

  boolean lost(T network) {
    Socket stale, staleManual;
    synchronized (this) {
      if (!isCurrent(network)) return false;
      current = null;
      staleManual = manual == null ? null : manual.clear();
      stale = probe;
      probe = null;
    }
    cancelProbe(stale);
    cancelProbe(staleManual);
    return true;
  }

  // A new engine already uses the network present when launch starts.
  synchronized void startingEngine(ManualProbe display) {
    manual = display;
    pending = false;
  }

  synchronized Action action(long now) {
    if (observed && current == null) return Action.WAIT;
    if (!pending) return Action.NORMAL;
    return now - changedAt < SETTLE_MS ? Action.WAIT : Action.RESTART;
  }
}
