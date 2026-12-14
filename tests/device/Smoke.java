package cn.flow.app;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import java.io.*;
import java.nio.file.*;

public final class Smoke extends Instrumentation {
  public void onCreate(Bundle args) {
    start();
  }

  private void check(boolean ok, String stage) throws Exception {
    if (!ok) throw new IOException(stage);
    android.util.Log.i("FlowCheck", "PASS " + stage);
  }

  private int readPort(Engine e) throws Exception {
    java.lang.reflect.Field port = Engine.class.getDeclaredField("port");
    port.setAccessible(true);
    return port.getInt(e);
  }

  public void onStart() {
    Bundle result = new Bundle();
    try {
      Context c = getTargetContext();
      if (!Build.FINGERPRINT.contains("generic") && !Build.MODEL.startsWith("Android SDK built for "))
        throw new IOException("Disposable emulator only");
      File legacy = new File(c.getFilesDir(), "nodes");
      if (!Vault.file(c).getBaseFile().exists() && !legacy.exists()) {
        Files.write(
            legacy.toPath(),
            ("proxies:\n  - {name: Loopback, type: socks5, server: 127.0.0.1, port: 31234}\n")
                .getBytes("UTF-8"));
      }
      Catalog cat = Vault.load(c);
      check(
          !legacy.exists()
              && cat.active().title.equals("本地配置 · 0.1")
              && Vault.load(c).active().nodes.size() == 1,
          "keystore + YAML migration");
      Engine core =
          new Engine(
              c.getFilesDir(), c.getApplicationInfo().nativeLibraryDir + "/libmihomo.so", "probe");
      try {
        core.validate(cat.active());
        core.launch(cat.active().selected());
        check(core.alive(), "native core + SOCKS login");
      } finally {
        core.close();
      }
      try (java.net.DatagramSocket server =
              new java.net.DatagramSocket(0, java.net.InetAddress.getByName("127.0.0.1"));
          java.net.DatagramSocket client = new java.net.DatagramSocket();
          Engine direct =
              new Engine(
                  c.getFilesDir(),
                  c.getApplicationInfo().nativeLibraryDir + "/libmihomo.so",
                  "probe")) {
        server.setSoTimeout(6000);
        client.setSoTimeout(6000);
        Policy rule = new Policy();
        rule.mode = 2;
        direct.launch(cat.active().selected(), rule);
        int dst = server.getLocalPort();
        byte[] msg = new byte[] {0, 0, 0, 1, 127, 0, 0, 1, (byte) (dst >> 8), (byte) dst, 55, 23};
        client.send(
            new java.net.DatagramPacket(
                msg, msg.length, java.net.InetAddress.getByName("127.0.0.1"), readPort(direct)));
        java.net.DatagramPacket resp = new java.net.DatagramPacket(new byte[128], 128);
        server.receive(resp);
        check(resp.getLength() == 2 && resp.getData()[1] == 23, "UDP outbound");
        server.send(resp);
        resp.setLength(128);
        client.receive(resp);
        check(resp.getLength() == 12 && resp.getData()[11] == 23, "UDP inbound");
      }
      Activity home =
          startActivitySync(new Intent(c, Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      for (int i = 0; i < 150 && Session.data == null; i++) Thread.sleep(200);
      check(Session.data != null && !home.isFinishing(), "Home and catalog");
      if (VpnService.prepare(c) != null) throw new IOException("VPN approval needed");
      Intent tunnel = new Intent(c, Tunnel.class);
      c.startForegroundService(tunnel);
      for (int i = 0; i < 250 && !Tunnel.up; i++) Thread.sleep(200);
      check(Tunnel.up, "VPN established");
      Engine first = Tunnel.live;
      c.startService(new Intent(c, Tunnel.class).setAction("restart"));
      for (int i = 0; i < 250 && (Tunnel.live == first || !Tunnel.up); i++) Thread.sleep(200);
      check(Tunnel.up && Tunnel.live != first, "VPN reconnect");
      Engine lost = Tunnel.live;
      lost.close();
      for (int i = 0; i < 250 && (Tunnel.live == lost || !Tunnel.up); i++) Thread.sleep(200);
      check(Tunnel.up && Tunnel.live != lost && Tunnel.live.alive(), "automatic recovery after core exit");
      c.startService(new Intent(c, Tunnel.class).setAction("stop"));
      for (int i = 0; i < 150 && Tunnel.busy; i++) Thread.sleep(200);
      check(!Tunnel.busy && !Tunnel.up, "VPN stopped");
      result.putString("status", "OK");
      finish(Activity.RESULT_OK, result);
    } catch (Throwable t) {
      android.util.Log.e("FlowCheck", "device failure", t);
      result.putString("failure", t.toString());
      finish(Activity.RESULT_CANCELED, result);
    }
  }
}
