package cn.flow.app;

public class Check {
  public static void main(String[] args) throws Exception {
    String y =
        "proxies:\n"
            + "  - {name: test, type: socks5, server: 127.0.0.1, port: 31234}\n"
            + "  - {name: fake, type: vless, server: example.org, port: 443, uuid:"
            + " '00000000-0000-4000-8000-000000000001', tls: true, servername: example.org,"
            + " client-fingerprint: chrome, reality-opts: {public-key:"
            + " 'AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA', short-id: '10'}}\n"
            + "external-controller: 0.0.0.0:9090";
    if (Profile.parse(y.getBytes()).size() != 2) throw new Error();
    for (String bad :
        new String[] {"foo", "proxies: []", "proxies: [{type: ss, server: a, port: 99999}]"}) {
      try {
        Profile.parse(bad.getBytes());
        throw new Error();
      } catch (Exception ok) {
      }
    }
    String json =
        Profile.config(Profile.parse(y.getBytes()).get(Integer.parseInt(args[0])), 31233, "demo");
    if (json.contains("external-controller")) throw new Error();
    System.out.println(json);
  }
}
