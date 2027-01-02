package cn.flow.app;

import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.*;

// Shared by the VPN and short-lived, user-triggered HTTPS latency checks.
final class Engine implements AutoCloseable {
  private final String secret = UUID.randomUUID().toString();
  private final File folder;
  private final String exe;
  private volatile Process child;
  private int port;
  private final Set<Socket> active = java.util.concurrent.ConcurrentHashMap.newKeySet();

  final ManualProbe manual = new ManualProbe();

  // A request arriving during teardown belongs only to this engine.
  private final AtomicBoolean restart = new AtomicBoolean();

  void requestRestart() {
    restart.set(true);
    cancelChecks();
  }

  boolean restartRequested() {
    return restart.get();
  }

  boolean takeRestart() {
    return restart.getAndSet(false);
  }

  void cancelChecks() {
    manual.clear(); // The active set below includes the manual transport.
    for (Socket s : active)
      try {
        s.close();
      } catch (IOException ignored) {
      }
  }

  Engine(File files, String path, String name) {
    folder = new File(files, name);
    exe = path;
  }

  // Validate the filtered list with the same binary that will run the VPN.
  void validate(Feed f) throws Exception {
    folder.mkdirs();
    File cfg = new File(folder, "config.yaml");
    org.json.JSONArray all = new org.json.JSONArray();
    for (Map<String, Object> n : f.nodes) {
      org.json.JSONObject copy = new org.json.JSONObject(n);
      copy.put("name", "Node" + all.length());
      all.put(copy);
    }
    String json = Profile.render(new org.json.JSONObject().put("proxies", all));
    try {
      Files.write(cfg.toPath(), json.getBytes("UTF-8"));
      child =
          new ProcessBuilder(exe, "-t", "-d", folder.getAbsolutePath())
              .redirectErrorStream(true)
              .redirectOutput(new File("/dev/null"))
              .start();
      if (!child.waitFor(20, TimeUnit.SECONDS) || child.exitValue() != 0) throw new IOException();
    } finally {
      close();
      cfg.delete();
    }
  }

  boolean alive() {
    Process p = child;
    return p != null && p.isAlive();
  }

  void launch(Map<String, Object> node) throws Exception {
    launch(node, new Policy());
  }

  void launch(Map<String, Object> node, Policy policy) throws Exception {
    folder.mkdirs();
    try (ServerSocket ss = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      port = ss.getLocalPort();
    }
    File config = new File(folder, "config.yaml");
    try {
      Files.write(config.toPath(), Profile.config(node, port, secret, policy).getBytes("UTF-8"));
      // Android denies route-table enumeration to ordinary apps. The service
      // excludes our UID from the VPN and Policy rejects our own SOCKS endpoint.
      ProcessBuilder builder = new ProcessBuilder(exe, "-d", folder.getAbsolutePath());
      builder.environment().put("DISABLE_LOOPBACK_DETECTOR", "true");
      child = builder.redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
      // Slow devices can time out on the loopback handshake during a cold start.
      long start = System.nanoTime();
      while (alive() && System.nanoTime() - start < TimeUnit.SECONDS.toNanos(20)) {
        try (Socket s = new Socket()) {
          login(s);
          return;
        } catch (ConnectException | SocketTimeoutException e) {
          Thread.sleep(100);
        }
      }
      throw new IOException();
    } finally {
      config.delete();
    }
  }

  String bridge() {
    return Profile.bridge(port, secret);
  }

  private void login(Socket s) throws Exception {
    s.connect(new InetSocketAddress("127.0.0.1", port), 2000);
    s.setSoTimeout(4000);
    DataOutputStream out = new DataOutputStream(s.getOutputStream());
    DataInputStream in = new DataInputStream(s.getInputStream());
    out.write(new byte[] {5, 1, 2});
    if (in.readUnsignedShort() != 0x0502) throw new IOException();
    byte[] password = secret.getBytes("US-ASCII");
    out.writeByte(1);
    out.writeByte(4);
    out.writeBytes("flow");
    out.writeByte(password.length);
    out.write(password);
    if (in.readUnsignedShort() != 0x0100) throw new IOException();
  }

  enum ProbePhase {
    LOCAL("本地代理"), CONNECT("代理连接"), TLS("TLS 握手"), HTTP("HTTP 响应");

    final String label;

    ProbePhase(String label) {
      this.label = label;
    }
  }

  // Only a fixed label escapes this layer, never the node, URL, or exception details.
  static final class ProbeTimeout extends SocketTimeoutException {
    private static final long serialVersionUID = 1L;
    final ProbePhase phase;

    ProbeTimeout(ProbePhase phase) {
      super(phase.label);
      this.phase = phase;
    }
  }

  static final class UnexpectedStatus extends IOException {
    private static final long serialVersionUID = 1L;
  }

  // SO_TIMEOUT applies to each read. Fragments must share one status-prefix budget.
  private static String readStatusPrefix(SSLSocket tls, ProbeDeadline budget) throws IOException {
    byte[] status = new byte[13];
    InputStream response = tls.getInputStream();
    int offset = 0;
    while (offset < status.length) {
      tls.setSoTimeout(budget.remainingMillis());
      int n = response.read(status, offset, status.length - offset);
      budget.remainingMillis();
      if (n < 0) throw new EOFException();
      offset += n;
    }
    return new String(status, "US-ASCII");
  }

  long measure() throws Exception {
    return measure(null, null);
  }

  long measure(NetworkState<?> network) throws Exception {
    return measure(network, null);
  }

  long measureManual(Object ticket) throws Exception {
    return measure(null, Objects.requireNonNull(ticket));
  }

  private long measure(NetworkState<?> network, Object ticket) throws Exception {
    final String host = "www.gstatic.com";
    if (!alive()) throw new IOException();
    Socket connection = new Socket();
    active.add(connection);
    ProbeDeadline budget = new ProbeDeadline(connection);
    try (Socket socket = connection; ProbeDeadline timer = budget) {
      // A request may have arrived between the worker poll and socket registration.
      if (network != null && (restartRequested() || !network.beginProbe(socket)))
        throw new IOException();
      if (ticket != null && !manual.attach(ticket, socket)) throw new IOException();
      login(socket);
      timer.enter(ProbePhase.CONNECT);
      socket.setSoTimeout(timer.remainingMillis());
      DataInputStream in = new DataInputStream(socket.getInputStream());
      DataOutputStream out = new DataOutputStream(socket.getOutputStream());
      long start = System.nanoTime();
      ByteArrayOutputStream request = new ByteArrayOutputStream();
      request.write(new byte[] {5, 1, 0, 3, (byte) host.length()});
      request.write(host.getBytes("US-ASCII"));
      request.write(1);
      request.write(187);
      out.write(request.toByteArray());
      if (in.readUnsignedShort() != 0x0500 || in.readUnsignedByte() != 0) throw new IOException();
      int kind = in.readUnsignedByte();
      int len = kind == 1 ? 4 : kind == 4 ? 16 : kind == 3 ? in.readUnsignedByte() : 0;
      if (len == 0) throw new IOException();
      in.readFully(new byte[len + 2]);
      timer.enter(ProbePhase.TLS);
      SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
      try (SSLSocket tls = (SSLSocket) factory.createSocket(socket, host, 443, true)) {
        tls.setSoTimeout(timer.remainingMillis());
        SSLParameters params = tls.getSSLParameters();
        params.setEndpointIdentificationAlgorithm("HTTPS");
        params.setServerNames(Collections.singletonList(new SNIHostName(host)));
        tls.setSSLParameters(params);
        tls.startHandshake();
        timer.enter(ProbePhase.HTTP);
        tls.getOutputStream()
            .write(
                ("GET /generate_204 HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n\r\n")
                    .getBytes("US-ASCII"));
        String prefix;
        try {
          prefix = readStatusPrefix(tls, timer);
        } catch (SocketTimeoutException timeout) {
          // Closing TLS can wait for more input from the stalled peer. This
          // probe owns a one-use transport, so abort it before TLS cleanup.
          try {
            connection.close();
          } catch (IOException ignored) {
          }
          throw timeout;
        }
        if (!prefix.matches("HTTP/1[.][01] [2-5][0-9]{2} ")) throw new IOException();
        if (!prefix.startsWith("204", 9)) throw new UnexpectedStatus();
        return Math.max(1, (System.nanoTime() - start) / 1000000);
      }
    } catch (IOException error) {
      throw budget.failure(error);
    } finally {
      if (network != null) network.endProbe(connection);
      if (ticket != null) manual.detach(connection);
      active.remove(connection);
    }
  }

  public void close() {
    cancelChecks();
    Process p = child;
    child = null;
    if (p != null) {
      p.destroyForcibly();
      try {
        p.waitFor(1, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
  }
}
