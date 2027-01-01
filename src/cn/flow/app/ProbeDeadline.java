package cn.flow.app;

import cn.flow.app.Engine.ProbePhase;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** SO_TIMEOUT alone can restart inside a single SOCKS read or TLS operation. */
final class ProbeDeadline implements AutoCloseable {
  private static final int LIMIT_MS = 8000;
  private static final ScheduledThreadPoolExecutor TIMER =
      new ScheduledThreadPoolExecutor(1, task -> {
        Thread thread = new Thread(task, "flow-probe-timeout");
        thread.setDaemon(true);
        return thread;
      });

  static {
    TIMER.setRemoveOnCancelPolicy(true);
  }

  private final Socket transport;
  private ProbePhase phase = ProbePhase.LOCAL;
  private ScheduledFuture<?> alarm;
  private long deadline;
  private boolean expired;

  ProbeDeadline(Socket transport) {
    this.transport = transport;
  }

  // Each probe enters CONNECT, TLS and HTTP once, in order. Login has its own timeouts.
  synchronized void enter(ProbePhase next) throws SocketTimeoutException {
    if (alarm != null) {
      remainingMillis();
      alarm.cancel(false);
    }
    phase = next;
    deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LIMIT_MS);
    alarm = TIMER.schedule(() -> expire(next), LIMIT_MS, TimeUnit.MILLISECONDS);
  }

  private void expire(ProbePhase expected) {
    synchronized (this) {
      // A cancelled task may already have started on the timer thread.
      if (alarm == null || phase != expected || transport.isClosed()) return;
      expired = true;
    }
    try {
      transport.close();
    } catch (IOException ignored) {
    }
  }

  synchronized int remainingMillis() throws SocketTimeoutException {
    long left = deadline - System.nanoTime();
    if (expired || left <= 0) throw new SocketTimeoutException();
    // Zero would disable the socket timeout.
    return (int) (1 + TimeUnit.NANOSECONDS.toMillis(left - 1));
  }

  synchronized IOException failure(IOException error) {
    // A verified status still counts if shutting down TLS was slow.
    if (error instanceof Engine.UnexpectedStatus) return error;
    if (expired || error instanceof SocketTimeoutException) return new Engine.ProbeTimeout(phase);
    return error;
  }

  public synchronized void close() {
    if (alarm != null) alarm.cancel(false);
    alarm = null;
  }
}
