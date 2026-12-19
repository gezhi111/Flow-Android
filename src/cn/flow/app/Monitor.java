package cn.flow.app;

import android.content.Context;
import android.net.*;

final class Monitor extends ConnectivityManager.NetworkCallback {
  private final ConnectivityManager manager;
  private boolean registered;
  final NetworkState<Network> state = new NetworkState<>();

  public void onAvailable(Network n) {
    state.available(n, android.os.SystemClock.elapsedRealtime());
  }

  private String last = "";

  Monitor(Context c) {
    manager = c.getSystemService(ConnectivityManager.class);
  }

  void start() {
    try {
      manager.registerDefaultNetworkCallback(this);
      registered = true;
    } catch (RuntimeException e) {
      Events.note("网络状态监测不可用");
    }
  }

  void stop() {
    if (registered)
      try {
        manager.unregisterNetworkCallback(this);
      } catch (RuntimeException ignored) {
      }
  }

  public void onCapabilitiesChanged(Network n, NetworkCapabilities cap) {
    if (!state.isCurrent(n)) return;
    String name =
        cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            ? "Wi-Fi"
            : cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "移动网络" : "其他网络";
    String current =
        name
            + (cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                ? " · 系统已验证"
                : " · 系统未验证");
    if (!last.equals(current)) {
      last = current;
      Events.note(current);
    }
  }

  public void onLost(Network n) {
    if (!state.lost(n)) return;
    last = "";
    Events.note("默认网络断开");
  }
}
