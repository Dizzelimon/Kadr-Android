"""Loopback-only HTTPS for a disposable Android emulator. Supply test certificate and private key."""
import sys,ssl,re,os
from pathlib import Path
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
root=Path(sys.argv[1])
class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path not in ('/sintel.mp4','/llama-drama.mp4'):
            return self.send_error(404)
        with (root/self.path[1:]).open('rb') as f:
            size=os.fstat(f.fileno()).st_size
            header=self.headers.get('Range','')
            match=re.fullmatch(r'bytes=(\d+)-(\d*)',header)
            start=int(match[1]) if match else 0
            end=min(size-1,int(match[2])) if match and match[2] else size-1
            if (header and not match) or end<start:return self.send_error(416)
            self.send_response(206 if match else 200)
            self.send_header('Content-Type','video/mp4')
            self.send_header('Content-Length',str(end-start+1))
            self.send_header('Accept-Ranges','bytes')
            if match:self.send_header('Content-Range',f'bytes {start}-{end}/{size}')
            self.end_headers()
            print(self.path,start,end,size,flush=True)
            f.seek(start)
            try:
                while f.tell()<=end:
                    block=f.read(min(65536,end-f.tell()+1))
                    if not block:break
                    self.wfile.write(block)
            except (BrokenPipeError,ConnectionResetError,ssl.SSLError):pass
server=ThreadingHTTPServer(('127.0.0.1',18443),Handler)
ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
ctx.load_cert_chain(sys.argv[2],sys.argv[3])
server.socket=ctx.wrap_socket(server.socket,server_side=True)
server.serve_forever()
