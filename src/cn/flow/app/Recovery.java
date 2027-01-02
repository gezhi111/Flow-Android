package cn.flow.app;

import java.util.ArrayDeque;

final class Recovery {
  enum LiveAction { CONTINUE, WAIT, DEFER_NETWORK, REJECT_MANUAL, RESTART }

  private static final long PROBE_COOLDOWN_MS = 300000;
  private long nextProbeRestart;
  private final ArrayDeque<Long> attempts = new ArrayDeque<>();

  private boolean hasBudget(long now) {
    while (!attempts.isEmpty() && now - attempts.peekFirst() >= 120000) attempts.removeFirst();
    return attempts.size() < 3;
  }

  // A live engine must not be torn down if the next launch would be refused.
  // A handoff remains pending in NetworkState. A manual request is one-shot.
  LiveAction liveAction(long now, boolean manual, NetworkState.Action network) {
    if (manual) return hasBudget(now) ? LiveAction.RESTART : LiveAction.REJECT_MANUAL;
    if (network == NetworkState.Action.WAIT) return LiveAction.WAIT;
    if (network == NetworkState.Action.RESTART) {
      return hasBudget(now) ? LiveAction.RESTART : LiveAction.DEFER_NETWORK;
    }
    return LiveAction.CONTINUE;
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
