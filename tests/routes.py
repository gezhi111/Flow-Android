"""Exercise the actual direct, CIDR and proxy paths on a private loopback fixture."""
import socket,subprocess,threading,time,struct,os
def read(s,n):
 r=s.recv(n,socket.MSG_WAITALL)
 assert len(r)==n
 return r
def listen(port):
 s=socket.socket()
 s.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1)
 s.bind(("127.0.0.1",port));s.listen()
 return s
def addr(port):
 return b'\1\x7f\0\0\1'+struct.pack('!H',port)
def accept(server,relay):
 while True:
  with server.accept()[0] as s:
   if relay:
    assert read(s,1)==b'\5'
    read(s,read(s,1)[0])
    s.sendall(b'\5\0')
    assert read(s,10)==b'\5\1\0'+addr(31237)
    s.sendall(b'\5\0\0'+addr(31238))
   assert read(s,4)==b'ping'
   s.sendall(b'node' if relay else b'land')
def udp():
 while True:
  data,peer=echo.recvfrom(1024)
  echo.sendto(data[::-1],peer)
def connect():
 s=socket.create_connection(('127.0.0.1',31236),3)
 s.sendall(b'\5\1\2')
 assert read(s,2)==b'\5\2'
 s.sendall(b'\1\4flow\4demo')
 assert read(s,2)==b'\1\0'
 return s
echo=socket.socket(type=socket.SOCK_DGRAM);echo.bind(('127.0.0.1',31237))
threading.Thread(target=udp,daemon=True).start()
for port,relay in [(31237,False),(31238,True)]:
 threading.Thread(target=accept,args=(listen(port),relay),daemon=True).start()
path=os.path.abspath('out/test/route')
for mode in range(3):
 p=subprocess.Popen(['.deps/mih','-d',path,'-f',path+'/mode'+str(mode)],env=dict(os.environ, DISABLE_LOOPBACK_DETECTOR="true"),stdout=subprocess.DEVNULL)
 try:
  time.sleep(.5);assert p.poll() is None
  for i in range(25):
   with connect() as s:
    s.sendall(b'\5\1\0'+addr(31237))
    assert read(s,10)[:2]==b'\5\0'
    s.sendall(b'ping')
    assert read(s,4)==(b'node' if mode==0 else b'land')
  if mode!=0:
   with connect() as s, socket.socket(type=socket.SOCK_DGRAM) as u:
    u.settimeout(3)
    s.sendall(b'\5\3\0\1'+bytes(6))
    assert read(s,10)[:2]==b'\5\0'
    for j in range(20):
     data=os.urandom(30+j)
     u.sendto(bytes(3)+addr(31237)+data,('127.0.0.1',31236))
     assert u.recvfrom(512)[0][10:]==data[::-1]
  print("PASS routing mode",mode)
 finally:
  p.terminate();p.wait(timeout=5)
