package cn.flow.app;

import android.content.*;
import java.util.*;

final class Prefs {
  static SharedPreferences db(Context c) {
    return c.getSharedPreferences("settings", 0);
  }

  static Policy read(Context c) {
    SharedPreferences s = db(c);
    Policy p = new Policy();
    p.mode = s.getInt("mode", 0);
    p.dns = Policy.checkDns(s.getString("dns", p.dns));
    p.bypass = Policy.networks(s.getString("routes", p.bypass));
    p.retry = s.getBoolean("retry", true);
    p.health = s.getBoolean("health", false);
    p.exclude.addAll(s.getStringSet("exclude", Collections.emptySet()));
    return p;
  }

  static void save(Context c, Policy p) {
    db(c)
        .edit()
        .putInt("mode", p.mode)
        .putString("dns", p.dns)
        .putString("routes", p.bypass)
        .putBoolean("retry", p.retry)
        .putBoolean("health", p.health)
        .putStringSet("exclude", new HashSet<>(p.exclude))
        .apply();
  }
}
