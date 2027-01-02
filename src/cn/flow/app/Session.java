package cn.flow.app;

import android.content.Context;
import android.os.*;
import android.widget.Toast;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Publish only fully committed snapshots to the main thread.
final class Session {
  static volatile Catalog data;
  static volatile String working = "", offlineTest = "";
  static volatile boolean failed;
  static Context app;
  static boolean initialized;
  static final Handler main = new Handler(Looper.getMainLooper());
  private static final ExecutorService queue = Executors.newSingleThreadExecutor();

  interface Work {
    Catalog run() throws Exception;
  }

  static void init(Context ctx) {
    if (initialized) return;
    initialized = true;
    app = ctx.getApplicationContext();
    retry();
  }

  static void retry() {
    submit("正在读取配置", () -> Vault.load(app), "", "读取失败，原配置仍保留");
  }

  static boolean idle() {
    return working.isEmpty() && !Tunnel.busy;
  }

  static void finish(String msg) {
    working = "";
    if (!msg.isEmpty()) {
      Events.note(msg);
      Toast.makeText(app, msg, Toast.LENGTH_LONG).show();
    }
  }

  private static void submit(String label, Work work, String ok, String error) {
    if (!idle()) return;
    working = label;
    queue.execute(
        () -> {
          try {
            Catalog next = work.run();
            main.post(
                () -> {
                  data = next;
                  failed = false;
                  offlineTest = "";
                  finish(ok);
                });
          } catch (Exception | StackOverflowError | LinkageError e) {
            main.post(
                () -> {
                  failed = data == null;
                  finish(error);
                });
          }
        });
  }

  static void edit(String label, Work work, String ok, String error) {
    if (data == null) return;
    submit(
        label,
        () -> {
          Catalog c = work.run();
          Vault.write(app, c);
          return c;
        },
        ok,
        error);
  }

  static Catalog copy() {
    Catalog c = new Catalog();
    c.current = data.current;
    c.feeds.addAll(data.feeds);
    return c;
  }

  static Engine engine(String dir) {
    return new Engine(
        app.getFilesDir(), app.getApplicationInfo().nativeLibraryDir + "/libmihomo.so", dir);
  }

  static String lastTest() {
    Engine running = Tunnel.live;
    if (running != null) return running.manual.result();
    return Tunnel.busy ? "" : offlineTest;
  }

  static void probe() {
    if (!working.isEmpty() || data == null || data.active() == null) return;
    Engine running = Tunnel.live;
    if (Tunnel.busy && running == null) return;
    final Feed feed = data.active();
    Object ticket = running == null ? null : running.manual.begin();
    working = "正在测延迟";
    Events.note("开始 HTTPS 测试");
    queue.execute(
        () -> {
          Engine e = running == null ? engine("probe") : running;
          String outcome;
          try {
            if (running == null) e.launch(feed.selected());
            long latency = running == null ? e.measure() : running.measureManual(ticket);
            outcome = "HTTPS 延迟 " + latency + " ms";
          } catch (Engine.UnexpectedStatus ex) {
            outcome = "测速站已响应，未返回 204";
          } catch (Engine.ProbeTimeout ex) {
            outcome = "HTTPS 测试超时 · " + ex.phase.label;
          } catch (Exception | LinkageError ex) {
            outcome = "测试失败，请检查节点或测试站点";
          } finally {
            if (running == null) e.close();
          }
          String result = outcome;
          main.post(
              () -> {
                if (running == null) {
                  offlineTest = result;
                } else if (running != Tunnel.live || !running.manual.publish(ticket, result)) {
                  finish("连接状态已变化或测速已取消，本次结果已忽略");
                  return;
                }
                finish(result);
              });
        });
  }

  static final Results results = new Results();
  static volatile boolean batch, abort;
  static volatile Engine testing;

  static void stopBatch() {
    abort = true;
    Engine e = testing;
    if (e != null) e.cancelChecks();
  }

  static void testAll() {
    if (!idle() || data == null || data.active() == null) return;
    Feed f = data.active();
    results.reset(f);
    batch = true;
    abort = false;
    working = "准备批量测试";
    Events.note("批量测试开始");
    queue.execute(
        () -> {
          int count = 0;
          for (int i = 0; i < f.nodes.size() && !abort; i++) {
            working = "测试节点 " + (i + 1) + " / " + f.nodes.size();
            try (Engine e = engine("probe")) {
              testing = e;
              e.launch(f.nodes.get(i));
              if (abort) break;
              long t = e.measure();
              results.times.put(i, t);
              count++;
            } catch (Exception | LinkageError ex) {
              if (!abort) results.times.put(i, Long.MAX_VALUE);
            } finally {
              testing = null;
            }
          }
          String msg = (abort ? "已停止" : "测试完成") + " · " + count + " 个成功，点节点查看排名";
          main.post(
              () -> {
                batch = false;
                offlineTest = msg;
                finish(msg);
              });
        });
  }
}
