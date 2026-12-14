package cn.flow.app;

import java.util.*;

final class Results {
  final Map<Integer, Long> times = new java.util.concurrent.ConcurrentHashMap<>();
  String title;
  long updated;

  void reset(Feed feed) {
    times.clear();
    title = feed.title;
    updated = feed.updated;
  }

  boolean matches(Feed f) {
    return f.title.equals(title) && updated == f.updated;
  }

  List<Integer> order(int size) {
    List<Integer> list = new ArrayList<>();
    for (int i = 0; i < size; i++) list.add(i);
    list.sort(Comparator.comparingLong(i -> times.getOrDefault(i, Long.MAX_VALUE)));
    return list;
  }

  String suffix(int i) {
    Long t = times.get(i);
    return t == null ? "" : t == Long.MAX_VALUE ? "   ·   失败" : "   ·   " + t + " ms";
  }
}
