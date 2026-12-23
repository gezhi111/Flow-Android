import socket,struct,threading,ssl,gzip,subprocess,os,http.server
import time
os.chdir('out/test')
ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
ctx.load_cert_chain('localhost.pem','localhost.key')
class Handler(http.server.BaseHTTPRequestHandler):
 def do_GET(self):
  if self.path=='/ok':
   self.send_response(200);self.send_header('Content-Encoding','gzip');self.end_headers()
   self.wfile.write(gzip.compress(b'proxies: []'))
  elif self.path=='/redirect':
   self.send_response(302);self.send_header('Location','/ok');self.end_headers()
  else:self.send_error(403)
httpd=http.server.HTTPServer(('127.0.0.1',31235),Handler)
httpd.socket=ctx.wrap_socket(httpd.socket,server_side=True)
threading.Thread(target=httpd.serve_forever,daemon=True).start()
listener=socket.socket()
listener.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1)
listener.bind(('127.0.0.1',31234))
listener.listen()
errors=[]
def mock():
 for code in ('204 No Content','503 Unavailable','503 Unavailable','302 Found','200 OK',
              '999 Invalid',None,'204 No Content','slow','split','handoff','204 No Content'):
  with listener.accept()[0] as s:
   s.settimeout(10)
   def read(n):
    data=s.recv(n,socket.MSG_WAITALL);assert len(data)==n;return data
   assert read(1)==b'\5'
   read(read(1)[0])
   s.sendall(b'\5\0')
   assert read(4)==b'\5\1\0\3'
   assert read(read(1)[0])==b'www.gstatic.com'
   assert read(2)==struct.pack('!H',443)
   s.sendall(b'\5\0\0\1'+bytes(6))
   with ctx.wrap_socket(s,server_side=True) as tls:
    req=b''
    while b'\r\n\r\n' not in req:
     chunk=tls.recv(4096)
     assert chunk and len(req)+len(chunk)<=8192
     req+=chunk
    assert req.startswith(b'GET /generate_204 ')
    if code == 'slow':
     # Each gap is shorter than eight seconds. The whole prefix would take ten.
     tls.sendall(b'HTTP')
     time.sleep(5)
     tls.sendall(b'/1.1 ')
     tls.settimeout(5)
     try:
      assert tls.recv(1)==b""
     except socket.timeout:
      tls.sendall(b'204 OK\r\n\r\n')
      raise AssertionError("Partial status extended the HTTP deadline")
    elif code == 'split':
     tls.sendall(b'HTTP/1.')
     time.sleep(0.1)
     tls.sendall(b'1 204 OK\r\n\r\n')
    elif code == 'handoff':
     # Signal only after the entire request arrives. Never send HTTP headers.
     with open('handoff.ready','x'):
      pass
     assert tls.recv(1)==b""
    elif code is None:
     # Keep TLS open but do not send HTTP headers; the client must time out.
     assert tls.recv(1)==b""
    else:
     tls.sendall(('HTTP/1.1 '+code+'\r\nConnection: close\r\n\r\n').encode())
def run_mock():
 try:
  mock()
 except Exception as e:
  errors.append(e)
t=threading.Thread(target=run_mock,daemon=True);t.start()
subprocess.run(['java','-Djavax.net.ssl.trustStore=out/test/mock.p12','-Djavax.net.ssl.trustStorePassword=localdemo','-cp','out/test:yaml.jar:.deps/json.jar','cn.flow.app.Regression','loopback'],cwd='../..',check=True,timeout=80)
t.join(2);assert not t.is_alive()
assert not errors, errors
