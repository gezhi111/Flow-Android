import socket,subprocess,time,threading,struct
from contextlib import closing
def recv(s,n):
 data=b''
 while len(data)<n:
  chunk=s.recv(n-len(data))
  assert chunk
  data+=chunk
 return data
def mock():
 with listener.accept()[0] as s:
  assert recv(s,1)==b'\5'
  recv(s,recv(s,1)[0])
  s.sendall(b'\5\0')
  assert recv(s,4)==b'\5\1\0\1'
  recv(s,6)
  s.sendall(b'\5\0\0\1'+bytes(6))
  s.sendall(recv(s,4))
socket.setdefaulttimeout(4)
listener=socket.socket()
listener.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1)
listener.bind(('127.0.0.1',31234))
listener.listen()
threading.Thread(target=mock,daemon=True).start()
p=subprocess.Popen(['.deps/mih','-d',__import__('os').path.abspath('out/test')])
try:
 time.sleep(.6)
 assert p.poll() is None
 with closing(socket.create_connection(('127.0.0.1',31233))) as s:
  s.sendall(b'\5\1\2')
  assert recv(s,2)==b'\5\2'
  s.sendall(b'\1\4flow\4demo')
  assert recv(s,2)==b'\1\0'
  s.sendall(b'\5\1\0\1'+socket.inet_aton('192.0.2.1')+struct.pack('!H',443))
  assert recv(s,10)[:2]==b'\5\0'
  s.sendall(b'flow')
  assert recv(s,4)==b'flow'
  print('relay OK')
finally:
 p.terminate();p.wait()
