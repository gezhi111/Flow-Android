package cn.flow.app;

import java.util.ArrayDeque;

final class Recovery {
  private final ArrayDeque<Long> attempts = new ArrayDeque<>();

  int nextDelay(long now) {
    while (!attempts.isEmpty() && now - attempts.peekFirst() >= 120000) attempts.removeFirst();
    if (attempts.size() >= 3) return -1;
    int pause = 1000 << (2 * attempts.size());
    attempts.addLast(now);
    return pause;
  }
}
