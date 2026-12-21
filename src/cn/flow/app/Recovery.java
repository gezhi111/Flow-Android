package cn.flow.app;

import java.util.ArrayDeque;

final class Recovery {
  private static final long PROBE_COOLDOWN_MS = 300000;
  private long nextProbeRestart;
  private final ArrayDeque<Long> attempts = new ArrayDeque<>();

  private boolean hasBudget(long now) {
    while (!attempts.isEmpty() && now - attempts.peekFirst() >= 120000) attempts.removeFirst();
    return attempts.size() < 3;
  }

  // One owner (the tunnel worker) keeps this state across engine replacements.
  // Reject optional restarts before tearing down a working tunnel. nextDelay
  // still accounts for the actual retry once, just like any other restart.
  boolean allowProbeRestart(long now) {
    if (now < nextProbeRestart || !hasBudget(now)) return false;
    nextProbeRestart = now + PROBE_COOLDOWN_MS;
    return true;
  }

  int nextDelay(long now) {
    if (!hasBudget(now)) return -1;
    int pause = 1000 << (2 * attempts.size());
    attempts.addLast(now);
    return pause;
  }
}
