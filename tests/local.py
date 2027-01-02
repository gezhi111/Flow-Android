import socket,struct,threading,ssl,gzip,subprocess,os,http.server
import time
soak=int(os.getenv('FLOW_SOAK_SECONDS','0'))
if not 0 <= soak <= 3600:
 raise ValueError('FLOW_SOAK_SECONDS must be between 0 and 3600')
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
streams=[]
def echo_stream(s):
 try:
  with s:
   s.settimeout(soak+40)
   assert s.recv(1)==b'\5'
   n=s.recv(1)[0]
   assert len(s.recv(n,socket.MSG_WAITALL))==n
   s.sendall(b'\5\0')
   target=b'\5\1\0\1'+socket.inet_aton('127.0.0.1')+struct.pack('!H',31237)
   assert s.recv(10,socket.MSG_WAITALL)==target
   s.sendall(b'\5\0\0\1'+bytes(6))
   while True:
    data=s.recv(1024)
    if not data: break
    s.sendall(data)
 except Exception as e:
  errors.append(e)

def mock():
 for code in ('204 No Content','503 Unavailable','503 Unavailable','302 Found','200 OK',
              '999 Invalid',None,'204 No Content','silent','slow','split',
              *('handoff','204 No Content')*3,'partial_record','separate_budgets',
              'stall_tls','stall_tls','204 No Content','echo_after_restart'):
  if code == 'silent':
   # Accept exactly two echo streams. Any reconnect breaks the HTTPS sequence.
   for _ in range(2):
    worker=threading.Thread(target=echo_stream,args=(listener.accept()[0],),daemon=True)
    streams.append(worker)
    worker.start()
  if code == 'echo_after_restart':
   echo_stream(listener.accept()[0])
   continue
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
   if code == 'stall_tls':
    # Receive a handshake but withhold the server response until the probe closes.
    assert read(1)==bytes([22])
    while s.recv(4096):
     pass
    continue
   if code == 'partial_record':
    raw=s.dup()
   if code == 'separate_budgets':
    assert s.recv(1,socket.MSG_PEEK)
    time.sleep(5)
   with ctx.wrap_socket(s,server_side=True) as tls:
    req=b''
    while b'\r\n\r\n' not in req:
     chunk=tls.recv(4096)
     assert chunk and len(req)+len(chunk)<=8192
     req+=chunk
    assert req.startswith(b'GET /generate_204 ')
    if code == 'partial_record':
     # After a real handshake, fragment one incomplete TLS application record.
     with raw:
      raw.sendall(bytes([23,3]))
      time.sleep(5)
      raw.sendall(bytes([3,0]))
      assert tls.recv(1)==b""
    elif code == 'separate_budgets':
     time.sleep(5)
     tls.sendall(b'HTTP/1.1 204 OK\r\n\r\n')
    elif code == 'slow':
     # Keep the peer open and do not read the client's TLS close notification.
     tls.sendall(b'HTTP')
     time.sleep(5)
     tls.sendall(b'/1.1 ')
     time.sleep(6)
     try:
      tls.sendall(b'204 OK\r\n\r\n')
     except OSError:
      pass  # The client should have disconnected already.
    elif code == 'split':
     tls.sendall(b'HTTP/1.')
     time.sleep(0.1)
     tls.sendall(b'1 204 OK\r\n\r\n')
    elif code == 'handoff':
     # Signal only after the entire request arrives. Never send HTTP headers.
     with open('handoff.ready','x'):
      pass
     assert tls.recv(1)==b""
    elif code is None or code == 'silent':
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
subprocess.run(['java','-Djavax.net.ssl.trustStore=out/test/mock.p12','-Djavax.net.ssl.trustStorePassword=localdemo','-cp','out/test:yaml.jar:.deps/json.jar','cn.flow.app.Regression','loopback'],cwd='../..',check=True,timeout=155+soak)
t.join(2);assert not t.is_alive()
assert len(streams)==2
for worker in streams:
 worker.join(2)
 assert not worker.is_alive()
assert not errors, errors
