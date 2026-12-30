package cn.flow.app;

import android.app.*;
import android.content.*;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import hev.htproxy.TProxyService;
import java.io.*;
import java.nio.file.Files;

public final class Tunnel extends VpnService {
  static volatile boolean busy, up;
  static volatile String status = "未连接";
  static volatile Engine live;
  private volatile boolean cancel, requested;

  private void stopNow() {
    cancel = true;
    Engine e = live;
    if (e != null) e.cancelChecks();
  }

  private Monitor monitor;
  private Thread worker;

  public int onStartCommand(Intent i, int flags, int id) {
    if (i == null || "stop".equals(i.getAction())) {
      stopNow();
      if (worker == null) stopSelf();
      return START_NOT_STICKY;
    }
    if (worker != null) {
      if ("restart".equals(i.getAction()) && up) {
        requested = true;
        Engine e = live;
        if (e != null) e.cancelChecks();
      }
      return START_NOT_STICKY;
    }
    if ("restart".equals(i.getAction())) {
      stopSelf();
      return START_NOT_STICKY;
    }
    if (Session.data == null || Session.data.active() == null || !Session.idle()) {
      stopSelf();
      return START_NOT_STICKY;
    }
    cancel = false;
    requested = false;
    NotificationManager nm = getSystemService(NotificationManager.class);
    nm.createNotificationChannel(
        new NotificationChannel("vpn", "隧道状态", NotificationManager.IMPORTANCE_LOW));
    PendingIntent home =
        PendingIntent.getActivity(
            this, 0, new Intent(this, Home.class), PendingIntent.FLAG_IMMUTABLE);
    PendingIntent stop =
        PendingIntent.getService(
            this,
            1,
            new Intent(this, Tunnel.class).setAction("stop"),
            PendingIntent.FLAG_IMMUTABLE);
    startForeground(
        7,
        new Notification.Builder(this, "vpn")
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("流舟 · VPN 服务")
            .setContentText("点按查看连接状态")
            .setOngoing(true)
            .setContentIntent(home)
            .addAction(
                new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(
                            this, android.R.drawable.ic_delete),
                        "断开",
                        stop)
                    .build())
            .build());
    Session.offlineTest = "";
    busy = true;
    status = "正在启动";
    Events.note(status);
    monitor = new Monitor(this);
    monitor.start();
    worker = new Thread(this::runTunnel);
    worker.start();
    return START_NOT_STICKY;
  }

  public void onRevoke() {
    Events.note("系统收回 VPN 授权");
    stopNow();
  }

  public void onDestroy() {
    stopNow();
    super.onDestroy();
  }

  private void message(String value) {
    status = value;
    Events.note(value);
  }

  private void runTunnel() {
    File dir = new File(getFilesDir(), "runtime");
    File bridge = new File(dir, "tun.yml");
    ParcelFileDescriptor vpn = null;
    Recovery recovery = new Recovery();
    try {
      Policy policy = Prefs.read(this);
      Feed feed = Session.data.active();
      boolean first = true;
      while (!cancel) {
        if (!first) {
          int delay = recovery.nextDelay(android.os.SystemClock.elapsedRealtime());
          if (delay < 0) {
            message("重连次数已达上限");
            break;
          }
          message("等待重连 · " + (delay / 1000) + " 秒");
          for (int i = 0; i < delay / 100 && !cancel; i++) Thread.sleep(100);
          if (cancel) break;
        }
        first = false;
        boolean manual = false;
        boolean started = false;
        String error = "内核启动失败，请检查节点";
        try (Engine core = Session.engine("runtime")) {
          monitor.state.startingEngine(core.manual);
          core.launch(feed.selected(), policy);
          if (cancel) break;
          if (vpn == null) {
            error = "无法建立 VPN，请重新授权";
            Builder builder =
                new Builder()
                    .setSession("流舟")
                    .setMtu(1400)
                    .addAddress("10.42.0.1", 32)
                    .addRoute("0.0.0.0", 0)
                    .addDnsServer(policy.dns)
                    .addDisallowedApplication(getPackageName());
            for (String app : policy.exclude) {
              try {
                builder.addDisallowedApplication(app);
              } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
                Events.note("一项应用分流配置已失效");
              }
            }
            vpn = builder.establish();
            if (vpn == null) throw new IOException();
          }
          if (cancel) break;
          error = "转发模块启动失败";
          Files.write(bridge.toPath(), core.bridge().getBytes("UTF-8"));
          started = TProxyService.TProxyStartService(bridge.getPath(), vpn.getFd());
          if (!started) throw new IOException();
          Thread.sleep(450);
          if (!TProxyService.TProxyIsRunning()) throw new IOException();
          bridge.delete();
          live = core;
          up = true;
          message(policy.mode == 2 ? "直连运行中" : "隧道已启动");
          ProbeSchedule probes = new ProbeSchedule(android.os.SystemClock.elapsedRealtime());
          boolean notedDeferral = false;
          while (!cancel) {
            if (!core.alive() || !TProxyService.TProxyIsRunning()) {
              manual = requested;
              requested = false;
              message("转发服务中断");
              break;
            }
            long now = android.os.SystemClock.elapsedRealtime();
            boolean userRequest = requested;
            if (userRequest) requested = false;
            NetworkState.Action network =
                policy.retry ? monitor.state.action(now) : NetworkState.Action.NORMAL;
            Recovery.LiveAction action = recovery.liveAction(now, userRequest, network);
            if (action == Recovery.LiveAction.RESTART) {
              manual = userRequest;
              message(userRequest ? "手动重连" : "默认网络已切换或恢复");
              break;
            }
            if (action != Recovery.LiveAction.CONTINUE) {
              if (action == Recovery.LiveAction.REJECT_MANUAL) {
                Events.note("手动重连受限，保留当前隧道，请稍后重试");
              } else if (action == Recovery.LiveAction.DEFER_NETWORK && !notedDeferral) {
                Events.note("切网重连受限，保留当前隧道，等待重试");
                notedDeferral = true;
              }
              // Poll again so stop, core exit and newer network callbacks still take priority.
              probes.interrupted();
              Thread.sleep(400);
              continue;
            }
            if (policy.retry && policy.health && probes.due(now)) {
              Exception failure = null;
              try {
                core.measure(monitor.state);
              } catch (Exception e) {
                failure = e;
              }
              if (cancel) break;
              long finished = android.os.SystemClock.elapsedRealtime();
              if (requested || monitor.state.action(finished) != NetworkState.Action.NORMAL) {
                probes.interrupted();
                continue;
              }
              if (failure instanceof Engine.UnexpectedStatus) {
                Events.note("测速站已响应，未返回 204，保持连接");
              } else if (failure instanceof Engine.ProbeTimeout) {
                Events.note("连通性检查超时 · " + ((Engine.ProbeTimeout) failure).phase.label);
              } else if (failure != null) {
                Events.note("连通性检查失败");
              }
              ProbeSchedule.Action decision = probes.completed(finished, failure);
              if (decision == ProbeSchedule.Action.KEEP_AFTER_HTTP_TIMEOUTS) {
                Events.note("两次 HTTP 响应超时，保留当前隧道");
              } else if (decision == ProbeSchedule.Action.REQUEST_RESTART) {
                if (recovery.allowProbeRestart(finished)) {
                  message("连续两次检查失败");
                  break;
                }
                Events.note("检查连续失败，重连受限，保留当前隧道");
              }
            }
            Thread.sleep(400);
          }
        } catch (Exception e) {
          if (!cancel) message(error);
          if (vpn == null) break;
        } finally {
          live = null;
          up = false;
          if (started) TProxyService.TProxyStopService();
          bridge.delete();
        }
        if (!policy.retry && !manual) break;
      }
    } catch (Exception | LinkageError e) {
      if (!cancel) message("服务异常，请检查配置");
    } finally {
      monitor.stop();
      if (vpn != null)
        try {
          vpn.close();
        } catch (IOException ignored) {
        }
      Events.note("隧道已关闭");
      if (cancel) status = "未连接";
      new android.os.Handler(getMainLooper())
          .post(
              () -> {
                worker = null;
                busy = false;
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
              });
    }
  }
}
