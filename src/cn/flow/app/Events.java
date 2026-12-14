package cn.flow.app;

import java.text.SimpleDateFormat;
import java.util.*;

final class Events {
  private static final ArrayDeque<String> lines = new ArrayDeque<>();

  static synchronized void note(String text) {
    if (lines.size() >= 120) lines.removeLast();
    lines.addFirst(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "   " + text);
  }

  static synchronized String show() {
    return String.join("\n", lines);
  }

  static synchronized void clear() {
    lines.clear();
  }
}
