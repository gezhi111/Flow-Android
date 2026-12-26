package cn.flow.app;

/** Per-engine state for optional probes. Times are elapsed milliseconds. */
final class ProbeSchedule {
  private static final long NORMAL_MS = 60000;
  private static final long RETRY_MS = 15000;
  enum Action { NORMAL, RETRY, KEEP_AFTER_HTTP_TIMEOUTS, REQUEST_RESTART }
  private enum Failure { NONE, HTTP_TIMEOUT, OTHER }

  private Failure previous = Failure.NONE;
  private long next;

  ProbeSchedule(long now) {
    next = now + NORMAL_MS;
  }

  boolean due(long now) {
    return now >= next;
  }

  void interrupted() {
    previous = Failure.NONE;
  }

  private static Failure classify(Exception failure) {
    if (failure == null || failure instanceof Engine.UnexpectedStatus) return Failure.NONE;
    if (failure instanceof Engine.ProbeTimeout
        && ((Engine.ProbeTimeout) failure).phase == Engine.ProbePhase.HTTP) {
      return Failure.HTTP_TIMEOUT;
    }
    return Failure.OTHER;
  }

  Action completed(long now, Exception failure) {
    Failure current = classify(failure);
    Failure first = previous;
    // Consume the pair even if the session defers a restart.
    previous = Failure.NONE;
    next = now + NORMAL_MS;
    if (current == Failure.NONE) return Action.NORMAL;
    if (first == Failure.NONE) {
      previous = current;
      next = now + RETRY_MS;
      return Action.RETRY;
    }
    // Both checks completed verified TLS to the same endpoint. Slow HTTP
    // responses alone are weak evidence for tearing down unrelated streams.
    if (first == Failure.HTTP_TIMEOUT && current == Failure.HTTP_TIMEOUT) {
      return Action.KEEP_AFTER_HTTP_TIMEOUTS;
    }
    return Action.REQUEST_RESTART;
  }
}
