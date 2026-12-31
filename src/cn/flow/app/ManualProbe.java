package cn.flow.app;

import java.net.Socket;

/** Tracks the live manual request independently of the periodic network check. */
final class ManualProbe {
  private Object pending;
  private Socket transport;
  private String result = "";

  synchronized Object begin() {
    result = "";
    pending = new Object();
    return pending;
  }

  // The network may have changed while the request waited in Session's queue.
  synchronized boolean attach(Object ticket, Socket socket) {
    if (pending == null || ticket != pending || transport != null) return false;
    transport = socket;
    return true;
  }

  synchronized void detach(Socket socket) {
    if (transport == socket) transport = null;
  }

  synchronized boolean publish(Object ticket, String value) {
    if (pending == null || ticket != pending) return false;
    pending = null;
    result = value;
    return true;
  }

  // Return the old transport so the callback can close it outside both locks.
  synchronized Socket clear() {
    Socket stale = transport;
    transport = null;
    pending = null;
    result = "";
    return stale;
  }

  synchronized String result() {
    return result;
  }
}
