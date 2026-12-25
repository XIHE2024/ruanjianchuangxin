"""Yitong single-operator console. The LAN receiver has no read or management routes."""
import base64
import io
import ipaddress
import json
import re
import secrets
import socket
import sqlite3
import sys
import threading
import time
import webbrowser
from collections import deque
from contextlib import closing
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from uuid import UUID

import psutil
from PIL import Image
import vault

HERE=Path(__file__).resolve().parent
HOME=vault.HOME
DB=HOME/"inbox.sqlite3"
ADMIN="127.0.0.1:17410"
ORIGIN="http://"+ADMIN
LEVELS=("待处理","跟进中","已解决")
CATS=("功能异常","功能建议","体验反馈","其他","用户登记")
LOCK=threading.RLock()
receiver=None
bad=deque(maxlen=80)
hits=deque(maxlen=120)
key=None
token=None

def need(condition):
    if not condition:
        raise ValueError("invalid data")

def clean(text,limit):
    need(isinstance(text,str) and len(text)<=limit and "\x00" not in text)
    return text.strip()

def picture(value):
    raw=base64.b64decode(clean(value,1100000),validate=True)
    with Image.open(io.BytesIO(raw),formats=["JPEG"]) as im:
        need(0<im.width<=1800 and 0<im.height<=1800)
        out=io.BytesIO()
        im.convert("RGB").save(out,"JPEG",quality=88)
        return base64.b64encode(out.getvalue()).decode("ascii")

def enc(obj):
    return vault.protect(json.dumps(obj,ensure_ascii=False).encode())

def dec(data):
    return json.loads(vault.reveal(data))

def db():
    return sqlite3.connect(DB,timeout=6)

def init():
    global key
    key=vault.load("box.dpapi")
    with closing(db()) as con,con:
        con.execute("""CREATE TABLE IF NOT EXISTS records(
            id TEXT PRIMARY KEY,received INTEGER,meta BLOB,pics BLOB,stage TEXT,memo BLOB)""")

def receive(blob,source):
    raw=json.loads(vault.unpack(key,blob))
    need(isinstance(raw,dict))
    rec={k:clean(raw.get(k,""),n) for k,n in {
        "name":64,"contact":100,"note":1500,"device":120,"category":12,"version":32}.items()}
    need(rec["category"] in CATS and re.fullmatch(r"\d+\.\d+\.\d+",rec["version"]))
    for k in ("handle","id"):
        rec[k]=str(UUID(raw[k]))
    pics=raw["images"]
    need(type(pics)==list and len(pics)<=3)
    if rec["category"]=="用户登记":
        need(rec["name"] and not rec["note"] and not pics)
    else:
        need(rec["note"])
    rec.update(source=source,count=len(pics))
    images=[picture(s) for s in pics]
    with closing(db()) as con, con:
        result=con.execute("INSERT OR IGNORE INTO records VALUES(?,?,?,?,?,?)",
            (rec["id"],time.time_ns()//1000000,enc(rec),enc(images),"待处理",enc("")))
        return {"id":rec["id"],"added":result.rowcount==1}

def addresses():
    result=[]
    for adapter,items in psutil.net_if_addrs().items():
        for item in items:
            if item.family!=socket.AF_INET:
                continue
            ip=ipaddress.ip_address(item.address)
            if any(ip in ipaddress.ip_network(n) for n in ("10.0.0.0/8","192.168.0.0/16","172.16.0.0/12")):
                result.append({"ip":str(ip),"name":adapter[:48]})
    return sorted(result,key=lambda a:not re.search(r"wlan|wi-fi|以太网|ethernet|无线",a["name"],re.I))

class LimitedServer(ThreadingHTTPServer):
    allow_reuse_address=False
    def __init__(self,*args):
        self.slots=threading.BoundedSemaphore(8)
        super().__init__(*args)
    def process_request(self,request,client_address):
        if not self.slots.acquire(False):
            request.close()
            return
        super().process_request(request,client_address)
    def process_request_thread(self,request,client_address):
        try:
            request.settimeout(18)
            if hasattr(self,"tls"):
                with self.tls.wrap_socket(request,server_side=True) as secure:
                    self.finish_request(secure,client_address)
            else:
                self.finish_request(request,client_address)
        except OSError:
            pass
        finally:
            self.shutdown_request(request)
            self.slots.release()
    def handle_error(self,*args):
        pass

class HTTP(BaseHTTPRequestHandler):
    def log_message(self,*args):
        pass
    def send(self,code=200,obj=None,mime="application/json"):
        payload=obj if isinstance(obj,bytes) else json.dumps(obj or {},ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type",mime)
        self.send_header("X-Content-Type-Options","nosniff")
        self.send_header("Content-Security-Policy","default-src 'self'; img-src 'self' data:; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
        self.send_header("Referrer-Policy","no-referrer")
        self.send_header("Cache-Control","no-store")
        self.send_header("Content-Length",str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)
    def body(self,limit=vault.LIMIT):
        n=int(self.headers.get("Content-Length","0"))
        need(0<n<=limit and not self.headers.get("Transfer-Encoding"))
        data=self.rfile.read(n)
        need(len(data)==n)
        return data

class Intake(HTTP):
    def do_POST(self):
        if self.path!="/ingest":
            return self.send(404)
        with LOCK:
            now=time.time()
            if self.server is not receiver or now>=self.server.until:
                return self.send(403)
            if sum(t>now-60 for t in bad)>=20 or sum(t>now-60 for t in hits)>=40:
                return self.send(429)
            if not secrets.compare_digest(self.headers.get("X-Invite","").encode(),self.server.pin.encode()):
                bad.append(now)
                return self.send(403)
            hits.append(now)
        try:
            blob=self.body()
            with LOCK:
                need(self.server is receiver and time.time()<self.server.until)
                receive(blob,"同网直传")
        except Exception:
            return self.send(400)
        self.send()

def stop(srv=None):
    global receiver
    with LOCK:
        if receiver and (srv is None or srv is receiver):
            old,receiver=receiver,None
            old.shutdown()
            old.server_close()

def start(ip,test=False):
    global receiver
    with LOCK:
        need((test and ip=="127.0.0.1") or any(ip==v["ip"] for v in addresses()))
        stop()
        tls=vault.tls([ip])
        server=LimitedServer((ip,17411),Intake)
        server.tls=tls
        server.pin="%08d"%secrets.randbelow(100000000)
        server.until=time.time()+3600
        server.ip=ip
        receiver=server
        threading.Thread(target=server.serve_forever,daemon=True).start()
        timer=threading.Timer(3600,stop,[server])
        timer.daemon=True
        timer.start()

def dashboard():
    with closing(db()) as con:
        rows=[dict(dec(meta),time=at,status=status,memo=dec(memo)) for at,meta,status,memo in
            con.execute("SELECT received,meta,stage,memo FROM records ORDER BY received DESC,rowid DESC")]
    with LOCK:
        info={"code":receiver.ip+"#"+receiver.pin,"until":int(receiver.until*1000)} if receiver else None
    return {"items":rows,"receiver":info,"addresses":addresses() if not info else []}

class Console(HTTP):
    def do_GET(self):
        if self.headers.get("Host")!=ADMIN:
            return self.send(403)
        if re.fullmatch(r"/check/[0-9a-f]{64}",self.path):
            import hmac
            return self.send(200,hmac.digest(token.encode(),self.path[7:].encode(),"sha256").hex().encode(),"text/plain")
        files={"/":("index.html","text/html; charset=utf-8"),"/app.js":("app.js","text/javascript"),"/app.css":("app.css","text/css"),"/icon.svg":("../yitong/public/icon.svg","image/svg+xml")}
        if self.path not in files:
            return self.send(404)
        path,mime=files[self.path]
        self.send(200,(HERE/path).read_bytes(),mime)

    def do_POST(self):
        if (self.headers.get("Host")!=ADMIN or self.headers.get("Origin")!=ORIGIN or
            not secrets.compare_digest(self.headers.get("Authorization","").encode(),("Bearer "+token).encode())):
            return self.send(403)
        try:
            if self.path=="/import":
                return self.send(200,receive(self.body(),"文件导入"))
            d=json.loads(self.body(16000))
            if self.path=="/open":
                start(d["ip"])
            elif self.path=="/close":
                stop()
            elif self.path=="/list":
                return self.send(200,dashboard())
            elif self.path=="/quit":
                self.send()
                threading.Thread(target=self.server.shutdown,daemon=True).start()
                return
            elif self.path in ("/save","/delete","/photos"):
                rid=str(UUID(d["id"]))
                with closing(db()) as con,con:
                    if self.path=="/photos":
                        row=con.execute("SELECT pics FROM records WHERE id=?",(rid,)).fetchone()
                        need(row)
                        return self.send(200,{"photos":dec(row[0])})
                    if self.path=="/save":
                        need(d["status"] in LEVELS)
                        query=con.execute("UPDATE records SET stage=?,memo=? WHERE id=?",
                                          (d["status"],enc(clean(d["memo"],1000)),rid))
                    else:
                        query=con.execute("DELETE FROM records WHERE id=?",(rid,))
                    need(query.rowcount==1)
            else:
                return self.send(404)
        except Exception:
            return self.send(400)
        self.send()

def main():
    global token
    path=HOME/"session.dpapi"
    init()
    try:
        server=LimitedServer(("127.0.0.1",17410),Console)
    except OSError:
        # Reopen only after verifying this is the original local process.
        import http.client, hmac
        secret=vault.reveal(path.read_bytes()).decode()
        conn=http.client.HTTPConnection(ADMIN,timeout=3)
        nonce=secrets.token_hex()
        conn.request("GET","/check/"+nonce)
        res=conn.getresponse()
        need(res.status==200 and secrets.compare_digest(res.read(64),hmac.digest(secret.encode(),nonce.encode(),"sha256").hex().encode()))
        webbrowser.open(ORIGIN+"/#"+secret)
        return
    token=secrets.token_urlsafe(32)
    path.write_bytes(vault.protect(token.encode()))
    if "--quiet" not in sys.argv:
        threading.Timer(.5,lambda:webbrowser.open(ORIGIN+"/#"+token)).start()
    try:
        server.serve_forever()
    finally:
        stop()
        server.server_close()
        path.unlink(missing_ok=True)

if __name__=="__main__":
    main()
