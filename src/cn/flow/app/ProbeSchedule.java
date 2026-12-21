package cn.flow.app;

/** Per-engine state for optional probes. Times are elapsed milliseconds. */
final class ProbeSchedule {
  private static final long NORMAL_MS = 60000;
  private static final long RETRY_MS = 15000;
  private boolean previousFailure;
  private long next;

  ProbeSchedule(long now) {
    next = now + NORMAL_MS;
  }

  boolean due(long now) {
    return now >= next;
  }

  void interrupted() {
    previousFailure = false;
  }

  // A final HTTP status over verified TLS breaks the failure streak, even when
  // the endpoint did not return the 204 required for a valid latency sample.
  boolean completed(long now, Exception failure) {
    boolean failed = failure != null && !(failure instanceof Engine.UnexpectedStatus);
    boolean restart = previousFailure && failed;
    // Consume a pair even if the session defers the restart. A new decision
    // requires a normal interval and a fresh pair, not every subsequent miss.
    previousFailure = failed && !restart;
    next = now + (previousFailure ? RETRY_MS : NORMAL_MS);
    return restart;
  }
}
