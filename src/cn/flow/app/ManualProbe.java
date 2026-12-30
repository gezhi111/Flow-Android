package cn.flow.app;

/** One engine's latest manual result. Never retain the engine or network in the UI. */
final class ManualProbe {
  private Object pending;
  private String result = "";

  synchronized Object begin() {
    result = "";
    pending = new Object();
    return pending;
  }

  synchronized boolean publish(Object ticket, String value) {
    if (pending == null || ticket != pending) return false;
    pending = null;
    result = value;
    return true;
  }

  synchronized void clear() {
    pending = null;
    result = "";
  }

  synchronized String result() {
    return result;
  }
}
