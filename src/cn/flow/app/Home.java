package cn.flow.app;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.*;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.*;
import android.widget.*;
import hev.htproxy.TProxyService;
import java.io.*;
import java.util.*;

public final class Home extends Activity {
  private int INK = 0xff123934,
      TEAL = 0xff09665d,
      PALE = 0xffc8ffad,
      PAPER = 0xfff3f6f2,
      MUTED = 0xff526b63,
      MINT = 0xffe1eee7,
      WHITE = Color.WHITE;
  private final Handler timer = new Handler(Looper.getMainLooper());
  private TextView state, count, summary, testResult, task, lastEvent;
  private Button retry, select, action, profiles, probe, update, erase, addLink, load;

  private int dp(int x) {
    return Math.round(x * getResources().getDisplayMetrics().density);
  }

  private GradientDrawable shape(int c, int radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(c);
    d.setCornerRadius(dp(radius));
    return d;
  }

  private LinearLayout box(LinearLayout parent, int bg, int inset, int gap) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(LinearLayout.VERTICAL);
    v.setBackground(shape(bg, 22));
    v.setPadding(dp(inset), dp(inset), dp(inset), dp(inset));
    if (parent != null) {
      LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
      p.topMargin = dp(gap);
      parent.addView(v, p);
    }
    return v;
  }

  private TextView text(LinearLayout box, String s, int size, int color, int gap) {
    TextView v = new TextView(this);
    v.setText(s);
    v.setTextSize(size);
    v.setTextColor(color);
    v.setLineSpacing(dp(2), 1);
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.topMargin = dp(gap);
    box.addView(v, p);
    return v;
  }

  private Button button(LinearLayout parent, String s, int bg, int fg, View.OnClickListener fn) {
    Button b = new Button(this);
    b.setTextSize(15);
    b.setTextColor(fg);
    b.setAllCaps(false);
    b.setText(s);
    b.setBackground(shape(bg, 15));
    b.setMinHeight(dp(50));
    b.setPadding(dp(8), dp(7), dp(8), dp(7));
    b.setOnClickListener(fn);
    boolean row = parent.getOrientation() == LinearLayout.HORIZONTAL;
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(row ? 0 : -1, -2, row ? 1 : 0);
    p.topMargin = dp(10);
    if (row && parent.getChildCount() > 0) p.leftMargin = dp(9);
    parent.addView(b, p);
    return b;
  }

  private LinearLayout row(LinearLayout parent) {
    LinearLayout l = box(parent, 0, 0, 0);
    l.setOrientation(LinearLayout.HORIZONTAL);
    return l;
  }

  private void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  private LinearLayout[] screens = new LinearLayout[3];
  private Button[] tabs = new Button[3];
  private int page;
  private ScrollView scroll;
  private boolean dark;
  private Policy policy;
  private Button batch, reconnect, mode, dns, networks, apps, retryMode, health;
  private TextView eyebrow, foot;
  private int panel = 0xff123934, light = Color.WHITE;

  private void theme() {
    int pref = Prefs.db(this).getInt("theme", 0);
    dark = pref == 2 || pref == 0 && (getResources().getConfiguration().uiMode & 48) == 32;
    if (dark) {
      setTheme(android.R.style.Theme_Material_NoActionBar);
      INK = 0xffe3f6ef;
      TEAL = 0xffa6f2c5;
      PAPER = 0xff0b1716;
      MUTED = 0xffacc3ba;
      MINT = 0xff233e36;
      WHITE = 0xff162825;
      panel = 0xff16483f;
    }
  }

  private void tab(int index) {
    page = index;
    for (int i = 0; i < 3; i++) {
      show(screens[i], i == index);
      tabs[i].setTextColor(i == index ? TEAL : MUTED);
      tabs[i].setBackground(shape(i == index ? MINT : WHITE, 16));
      tabs[i].setSelected(i == index);
    }
    scroll.scrollTo(0, 0);
  }

  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putInt("page", page);
  }

  protected void onCreate(Bundle saved) {
    super.onCreate(saved);
    theme();
    Session.init(this);
    policy = Prefs.read(this);
    LinearLayout shell = box(null, PAPER, 0, 0);
    shell.setOnApplyWindowInsetsListener(
        (v, w) -> {
          android.graphics.Insets i =
              w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
          v.setPadding(i.left, i.top, i.right, i.bottom);
          return w;
        });
    scroll = new ScrollView(this);
    shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout root = box(null, PAPER, 18, 0);
    scroll.addView(root);
    LinearLayout brand = row(root);
    TextView title = text(brand, "流舟   /   FLOW", 20, INK, 0);
    title.setTypeface(Typeface.DEFAULT_BOLD);
    title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
    title.setCompoundDrawablesWithIntrinsicBounds(
        getResources().getIdentifier("mark", "drawable", getPackageName()), 0, 0, 0);
    title.setCompoundDrawablePadding(dp(11));
    title.setGravity(Gravity.CENTER_VERTICAL);
    TextView ver = text(brand, "V1.0", 13, TEAL, 0);
    ver.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
    brand.setGravity(Gravity.CENTER_VERTICAL);
    for (int i = 0; i < 3; i++) screens[i] = box(root, 0, 0, 0);
    LinearLayout home = screens[0], config = screens[1], settings = screens[2];
    LinearLayout card = box(home, panel, 20, 15);
    eyebrow = text(card, "", 13, PALE, 0);
    state = text(card, "未连接", 26, light, 12);
    state.setTypeface(Typeface.DEFAULT_BOLD);
    count = text(card, "", 15, light, 6);
    LinearLayout actions = row(card);
    action = button(actions, "连接", PALE, 0xff123934, v -> toggle());
    reconnect =
        button(
            actions,
            "重新连接",
            0xff356357,
            light,
            v -> startService(new Intent(this, Tunnel.class).setAction("restart")));
    LinearLayout nodes = box(home, WHITE, 16, 14);
    text(nodes, "当前节点", 17, INK, 0).setTypeface(Typeface.DEFAULT_BOLD);
    select = button(nodes, "选择节点", PAPER, INK, v -> choose(false));
    testResult = text(nodes, "", 14, MUTED, 9);
    LinearLayout tests = row(nodes);
    probe = button(tests, "测延迟", MINT, TEAL, v -> probe());
    batch = button(tests, "批量测速", MINT, TEAL, v -> batchDialog());
    button(home, "连接日志", MINT, TEAL, v -> logs());
    lastEvent = text(home, "", 13, MUTED, 8);
    foot = text(home, "", 13, MUTED, 12);
    text(config, "配置与订阅", 21, INK, 20).setTypeface(Typeface.DEFAULT_BOLD);
    summary = text(config, "", 14, MUTED, 7);
    retry = button(config, "重新读取配置", MINT, TEAL, v -> Session.retry());
    profiles = button(config, "", WHITE, INK, v -> choose(true));
    LinearLayout items = row(config);
    addLink = button(items, "添加订阅", TEAL, WHITE, v -> addSubscription());
    load =
        button(
            items,
            "导入 YAML",
            MINT,
            TEAL,
            v ->
                startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*"),
                    1));
    LinearLayout manage = row(config);
    update = button(manage, "更新订阅", MINT, TEAL, v -> sync());
    erase = button(manage, "删除当前配置", 0xfff9f1ec, 0xff914335, v -> remove());
    task = text(config, "", 14, TEAL, 8);
    text(config, "仅导入 proxies 列表中的兼容节点。请使用可信来源，更新后核对节点。分流与 DNS 在设置里单独管理。", 14, MUTED, 14);
    text(settings, "路由与连接", 21, INK, 18).setTypeface(Typeface.DEFAULT_BOLD);
    text(settings, "断开后可修改。规则模式只让指定 IPv4 网段直连，其他地址通过节点。分流排除的应用不进入 VPN。", 13, MUTED, 6);
    mode =
        button(
            settings,
            "",
            WHITE,
            INK,
            v ->
                new AlertDialog.Builder(this)
                    .setTitle("路由模式")
                    .setSingleChoiceItems(
                        Policy.MODES,
                        policy.mode,
                        (d, i) -> {
                          policy.mode = i;
                          save();
                          d.dismiss();
                        })
                    .show());
    networks = button(settings, "编辑直连网段", WHITE, INK, v -> editor(false));
    apps = button(settings, "", WHITE, INK, v -> appList());
    dns = button(settings, "", WHITE, INK, v -> editor(true));
    retryMode =
        button(
            settings,
            "",
            WHITE,
            INK,
            v -> {
              policy.retry = !policy.retry;
              if (!policy.retry) policy.health = false;
              save();
            });
    health = button(settings, "", WHITE, INK, v -> checkDialog());
    text(settings, "外观", 17, INK, 17);
    button(
        settings,
        "切换主题",
        MINT,
        TEAL,
        v ->
            new AlertDialog.Builder(this)
                .setTitle("外观")
                .setSingleChoiceItems(
                    new String[] {"跟随系统", "浅色", "深色"},
                    Prefs.db(this).getInt("theme", 0),
                    (d, i) -> {
                      Prefs.db(this).edit().putInt("theme", i).apply();
                      d.dismiss();
                      recreate();
                    })
                .show());
    text(settings, "流舟 1.0    ·    Mihomo 1.19.34    ·    GPLv3", 12, MUTED, 16);
    LinearLayout nav = row(shell);
    nav.setPadding(dp(10), 0, dp(10), dp(9));
    nav.setBackgroundColor(WHITE);
    String[] names = {"连接", "配置", "设置"};
    for (int i = 0; i < 3; i++) {
      final int n = i;
      tabs[i] = button(nav, names[i], WHITE, INK, v -> tab(n));
    }
    setContentView(shell);
    WindowInsetsController win = getWindow().getDecorView().getWindowInsetsController();
    if (win != null) win.setSystemBarsAppearance(dark ? 0 : 24, 24);
    tab(saved == null ? 0 : saved.getInt("page", 0));
  }

  private void save() {
    Prefs.save(this, policy);
    Session.offlineTest = "";
    refresh();
  }

  private void checkDialog() {
    if (policy.health) {
      policy.health = false;
      save();
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("开启定时连通检查？")
        .setMessage("连接时约每分钟访问 www.gstatic.com/generate_204。失败后约 15 秒复测。两次均为 HTTP 响应超时，或收到有效的非 204 最终状态码时，保持连接。其他连续两次失败会尝试重连，最多每 5 分钟一次。测速站故障仍可能引起误重连。")
        .setNegativeButton("取消", null)
        .setPositiveButton(
            "开启",
            (d, w) -> {
              policy.health = true;
              save();
            })
        .show();
  }

  private void batchDialog() {
    if (Session.batch) {
      Session.stopBatch();
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("批量测试当前配置")
        .setMessage(
            "逐个通过节点访问 www.gstatic.com/generate_204，会产生少量流量。完成后点节点列表按 HTTPS 延迟查看排名，不会自动切换节点。")
        .setNegativeButton("取消", null)
        .setPositiveButton("开始", (d, w) -> Session.testAll())
        .show();
  }

  private void editor(boolean address) {
    LinearLayout panel = box(null, 0, 18, 0);
    text(
        panel,
        address ? "输入一个 IPv4 DNS 地址。请确认你信任该解析服务。" : "每行一个 IPv4 CIDR，最多 64 行。清空表示没有直连网段。",
        14,
        MUTED,
        0);
    EditText input = new EditText(this);
    input.setSingleLine(address);
    input.setMaxLines(address ? 1 : 7);
    input.setText(address ? policy.dns : policy.bypass);
    panel.addView(input);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(address ? "DNS 服务器" : "直连网段")
            .setView(panel)
            .setNeutralButton("恢复默认", null)
            .setPositiveButton("保存", null)
            .setNegativeButton("取消", null)
            .create();
    dialog.setOnShowListener(
        unused -> {
          dialog
              .getButton(-3)
              .setOnClickListener(v -> input.setText(address ? "1.1.1.1" : Policy.DEFAULT));
          dialog
              .getButton(-1)
              .setOnClickListener(
                  v -> {
                    try {
                      String value = input.getText().toString().trim();
                      if (address) policy.dns = Policy.checkDns(value);
                      else policy.bypass = Policy.networks(value);
                      save();
                      dialog.dismiss();
                    } catch (IllegalArgumentException e) {
                      input.setError(address ? "请填写有效 IPv4 地址" : "请检查网段与掩码，如 192.168.0.0/16");
                    }
                  });
        });
    dialog.show();
  }

  private void appList() {
    toast("正在读取可启动应用");
    new Thread(
            () -> {
              android.content.pm.PackageManager pm = getPackageManager();
              Map<String, String> names = new LinkedHashMap<>();
              for (String id : policy.exclude) names.put(id, id);
              for (android.content.pm.ResolveInfo item :
                  pm.queryIntentActivities(
                      new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                String id = item.activityInfo.packageName;
                if (!getPackageName().equals(id))
                  names.put(id, item.loadLabel(pm).toString() + "\n" + id);
              }
              ArrayList<String> ids = new ArrayList<>(names.keySet());
              ids.sort(Comparator.comparing(names::get));
              boolean[] checks = new boolean[ids.size()];
              String[] labels = new String[ids.size()];
              for (int i = 0; i < ids.size(); i++) {
                checks[i] = policy.exclude.contains(ids.get(i));
                labels[i] = names.get(ids.get(i));
              }
              runOnUiThread(
                  () -> {
                    if (isFinishing() || isDestroyed() || !Session.idle()) return;
                    new AlertDialog.Builder(this)
                        .setTitle("勾选的应用将直连")
                        .setMultiChoiceItems(labels, checks, (d, i, b) -> checks[i] = b)
                        .setNeutralButton(
                            "全部走 VPN",
                            (d, w) -> {
                              policy.exclude.clear();
                              save();
                            })
                        .setNegativeButton("取消", null)
                        .setPositiveButton(
                            "保存",
                            (d, w) -> {
                              policy.exclude.clear();
                              for (int i = 0; i < ids.size(); i++)
                                if (checks[i]) policy.exclude.add(ids.get(i));
                              save();
                            })
                        .show();
                  });
            })
        .start();
  }

  private static String label(Feed f, int i) {
    Map<String, Object> n = f.nodes.get(i);
    String name = String.valueOf(n.get("name")).replaceAll("[\\p{Cc}\\p{Cf}]", " ");
    if (name.length() > 56) name = name.substring(0, 55) + "…";
    return name + "   ·   " + n.get("type");
  }

  private void choose(boolean config) {
    Catalog cat = Session.data;
    Feed f = cat.active();
    String[] labels = new String[config ? cat.feeds.size() : f.nodes.size()];
    boolean ranked = !config && Session.results.matches(f);
    List<Integer> order = ranked ? Session.results.order(f.nodes.size()) : new ArrayList<>();
    for (int i = 0; i < labels.length; i++) {
      if (config) {
        Feed x = cat.feeds.get(i);
        labels[i] = x.title + "   ·   " + x.nodes.size() + " 个节点";
      } else
        labels[i] =
            ranked ? label(f, order.get(i)) + Session.results.suffix(order.get(i)) : label(f, i);
    }
    new AlertDialog.Builder(this)
        .setTitle(config ? "切换配置" : "选择节点")
        .setSingleChoiceItems(
            labels,
            config ? cat.current : ranked ? order.indexOf(f.index) : f.index,
            (d, position) -> {
              int i = ranked ? order.get(position) : position;
              d.dismiss();
              Session.edit(
                  "正在切换",
                  () -> {
                    Catalog c = Session.copy();
                    if (config) c.current = i;
                    else c.feeds.set(c.current, new Feed(f.title, f.link, f.updated, f.raw, i));
                    return c;
                  },
                  config ? "已切换配置" : "已切换节点",
                  "切换失败");
            })
        .show();
  }

  private void addSubscription() {
    LinearLayout l = box(null, 0, 20, 0);
    EditText name = new EditText(this);
    name.setHint("名称（选填）");
    name.setSingleLine();
    l.addView(name);
    EditText url = new EditText(this);
    url.setHint("https://…");
    url.setSingleLine();
    url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    url.setSaveEnabled(false);
    url.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    l.addView(url);
    text(l, "仅支持直接返回 Clash YAML 的 HTTPS 链接。仅添加可信来源，订阅会加密保存在本机，需手动更新。", 14, MUTED, 8);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle("添加订阅")
            .setView(l)
            .setNegativeButton("取消", null)
            .setPositiveButton("下载", null)
            .create();
    dialog.setOnShowListener(
        ignore ->
            dialog
                .getButton(-1)
                .setOnClickListener(
                    v -> {
                      String link = url.getText().toString().trim();
                      try {
                        Feed.check(link);
                      } catch (Exception e) {
                        url.setError("请输入有效的 HTTPS 链接");
                        return;
                      }
                      String title = name.getText().toString().trim();
                      if (title.length() > 32) {
                        name.setError("名称最多 32 个字符");
                        return;
                      }
                      dialog.dismiss();
                      importFeed(title, link, null);
                    }));
    dialog.show();
  }

  private void importFeed(String title, String link, android.net.Uri uri) {
    Session.edit(
        "正在导入配置",
        () -> {
          Catalog c = Session.copy();
          byte[] raw;
          if (uri == null) raw = Feed.download(link);
          else
            try (InputStream in = Session.app.getContentResolver().openInputStream(uri)) {
              raw = Feed.read(in);
            }
          String display = title;
          if (display.isEmpty()) {
            String prefix = uri == null ? "订阅 " : "本地 ";
            Set<String> used = new HashSet<>();
            for (Feed saved : c.feeds) used.add(saved.title);
            int id = 1;
            while (used.contains(prefix + id)) id++;
            display = prefix + id;
          }
          Feed added = new Feed(display, link, System.currentTimeMillis(), raw, 0);
          if (uri == null) Session.engine("probe").validate(added);
          c.feeds.add(added);
          c.current = c.feeds.size() - 1;
          return c;
        },
        "已导入并选用新配置",
        "导入失败，请检查来源、可用空间和 YAML 中的 proxies");
  }

  private void sync() {
    Session.edit(
        "正在更新订阅",
        () -> {
          Catalog c = Session.copy();
          Feed f = c.active();
          Feed next = f.replace(Feed.download(f.link));
          Session.engine("probe").validate(next);
          c.feeds.set(c.current, next);
          return c;
        },
        "订阅已更新，请确认所选节点",
        "订阅获取或校验失败，已保留原配置");
  }

  private void remove() {
    new AlertDialog.Builder(this)
        .setTitle("删除当前配置？")
        .setMessage("将删除本机保存的节点和订阅链接。原文件不受影响。")
        .setNegativeButton("取消", null)
        .setPositiveButton(
            "删除",
            (d, w) ->
                Session.edit(
                    "正在删除",
                    () -> {
                      Catalog c = Session.copy();
                      c.feeds.remove(c.current);
                      c.current = Math.max(0, c.current - 1);
                      return c;
                    },
                    "已删除配置",
                    "删除失败"))
        .show();
  }

  private void logs() {
    ScrollView s = new ScrollView(this);
    TextView body = new TextView(this);
    body.setTextSize(14);
    body.setTextColor(INK);
    body.setLineSpacing(dp(6), 1);
    body.setTextIsSelectable(true);
    body.setPadding(dp(20), dp(12), dp(20), dp(12));
    s.addView(body);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle("连接日志 · 最近 120 条")
            .setView(s)
            .setNegativeButton("清空", (d, w) -> Events.clear())
            .setPositiveButton("关闭", null)
            .create();
    dialog.show();
    Runnable updateLog =
        new Runnable() {
          public void run() {
            String data = Events.show();
            String next = data.isEmpty() ? "暂无记录，仅在本次运行中保存。" : data;
            if (!body.getText().toString().equals(next)) body.setText(next);
            timer.postDelayed(this, 1000);
          }
        };
    dialog.setOnDismissListener(d -> timer.removeCallbacks(updateLog));
    updateLog.run();
  }

  private void probe() {
    new AlertDialog.Builder(this)
        .setTitle("测量 HTTPS 延迟")
        .setMessage(
            "连接时按当前路由、断开时通过所选节点访问 www.gstatic.com/generate_204，测量收到 HTTP 204 的耗时。无需启动系统"
                + " VPN，结果不代表带宽或手机 DNS 状态。")
        .setPositiveButton("开始测试", (d, w) -> Session.probe())
        .setNegativeButton("取消", null)
        .show();
  }

  private void toggle() {
    Intent s = new Intent(this, Tunnel.class);
    if (Tunnel.busy) {
      startService(s.setAction("stop"));
      return;
    }
    if (!Session.idle() || Session.data == null) return;
    if (Session.data.active() == null) {
      tab(1);
      return;
    }
    Intent auth = VpnService.prepare(this);
    if (auth != null) startActivityForResult(auth, 2);
    else startForegroundService(s);
  }

  protected void onActivityResult(int req, int result, Intent data) {
    super.onActivityResult(req, result, data);
    if (result != RESULT_OK) {
      if (req == 2) {
        Events.note("未获 VPN 授权");
        toast("未获 VPN 授权");
      }
      return;
    }
    if (req == 1 && data != null && data.getData() != null && Session.idle()) {
      if ("content".equals(data.getData().getScheme())) importFeed("", "", data.getData());
      else toast("请使用系统文件选择器");
    }
    if (req == 2 && Session.idle() && Session.data != null)
      startForegroundService(new Intent(this, Tunnel.class));
  }

  private void enable(Button b, boolean yes) {
    b.setEnabled(yes);
    b.setAlpha(yes ? 1f : .48f);
  }

  private void show(View v, boolean yes) {
    v.setVisibility(yes ? View.VISIBLE : View.GONE);
  }

  private void refresh() {
    Catalog c = Session.data;
    Feed f = c == null ? null : c.active();
    boolean ready = Session.idle() && c != null,
        busy = Tunnel.busy,
        room = c != null && c.feeds.size() < Catalog.MAX;
    state.setText(Tunnel.status);
    enable(action, busy || ready);
    show(reconnect, Tunnel.up);
    eyebrow.setText("IPv4    /    " + Policy.MODES[policy.mode]);
    foot.setText(
        "DNS  "
            + policy.dns
            + "    ·    "
            + policy.exclude.size()
            + " 个应用直连\nVPN 内 IPv6 不可用。断开后可能恢复普通网络。");
    mode.setText("路由模式     ·     " + Policy.MODES[policy.mode]);
    show(networks, policy.mode == 1);
    apps.setText("应用分流     ·     " + policy.exclude.size() + " 个直连");
    dns.setText("DNS     ·     " + policy.dns);
    retryMode.setText("异常与切网重连     ·     " + (policy.retry ? "开" : "关"));
    health.setText("定时连通检查     ·     " + (policy.health ? "开" : "关"));
    for (Button b : new Button[] {mode, networks, apps, dns, retryMode}) enable(b, ready);
    enable(health, ready && policy.retry);
    show(batch, f != null && !busy);
    batch.setText(Session.batch ? "停止测试" : "批量测速");
    enable(batch, ready || Session.batch);
    action.setText(busy ? "断开" : f == null ? "添加配置" : policy.mode == 2 ? "启动直连" : "连接");
    show(retry, Session.failed && Session.idle());
    enable(addLink, ready && room);
    enable(load, ready && room);
    show(select, f != null);
    show(profiles, f != null);
    show(probe, f != null);
    show(erase, f != null);
    show(update, f != null && !f.link.isEmpty());
    enable(profiles, ready);
    enable(select, ready);
    enable(erase, ready);
    enable(update, ready);
    enable(probe, Session.working.isEmpty() && (!busy || Tunnel.live != null));
    String lastTest = Session.lastTest();
    testResult.setText(
        f == null
            ? "添加订阅或导入本地 YAML 后，可选择节点并测延迟。"
            : Session.batch
                ? Session.working
                : Session.working.equals("正在测延迟")
                    ? "正在测试…"
                    : lastTest.isEmpty() ? "尚未测试" : lastTest);
    if (f != null) {
      select.setText(label(f, f.index) + "   ▾");
      profiles.setText(f.title + "   ·   " + f.nodes.size() + " 个节点   ▾");
      summary.setText(
          (f.link.isEmpty() ? "本地导入" : "订阅更新")
              + " · "
              + DateUtils.formatDateTime(
                  this, f.updated, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME)
              + "   ·   "
              + c.feeds.size()
              + "/8");
    } else summary.setText(Session.failed ? "读取失败，请重试。原配置仍保留。" : "最多 8 份配置，每份不超过 2 MiB");
    String hint =
        !Session.working.isEmpty()
            ? Session.working
            : busy ? "断开后可更换节点或管理配置" : !room && c != null ? "已达上限，请先删除一份配置" : "";
    task.setText(hint);
    show(task, !hint.isEmpty());
    String events = Events.show();
    show(lastEvent, !events.isEmpty());
    lastEvent.setText(events.split("\n", 2)[0]);
    if (Tunnel.up) {
      long[] stat = TProxyService.TProxyGetStats();
      if (stat != null)
        count.setText(
            String.format(
                Locale.US, "↑  %.2f MiB      ↓  %.2f MiB", stat[1] / 1048576d, stat[3] / 1048576d));
    } else count.setText("↑  —        ↓  —");
  }

  private final Runnable tick =
      new Runnable() {
        public void run() {
          refresh();
          timer.postDelayed(this, 700);
        }
      };

  protected void onResume() {
    super.onResume();
    tick.run();
  }

  protected void onPause() {
    timer.removeCallbacks(tick);
    super.onPause();
  }

  protected void onDestroy() {
    timer.removeCallbacksAndMessages(null);
    super.onDestroy();
  }
}
