# Sets up a scratch YAPM with the fake podcast, then answers /code and /db
import http.server,urllib.request,urllib.parse,http.cookiejar,re,sqlite3,json,time
B='http://127.0.0.1:8000'; op=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
def post(u,**k): return op.open(B+u,urllib.parse.urlencode(k).encode(),timeout=60).read().decode()
post('/setup',**{'username':'t','password':'testtest1234','password-repeat':'testtest1234'})
post('/settings-update',max_downloads=0,download_dir='static/podcasts',ntfy_url='http://127.0.0.1:1')
for f in ('feed','feed2'): post('/new-source',**{'podcast-rss-entry':'http://127.0.0.1:9000/'+f})
def db(q):
    c=sqlite3.connect('/app/data/database.db',isolation_level=None,timeout=10); r=c.execute(q).fetchall(); c.close(); return r
for _ in range(120):
    if db('select count(*) from episodes')[0][0]==260: break
    time.sleep(.5)
class H(http.server.BaseHTTPRequestHandler):
    def log_message(s,*a): pass
    def do_GET(s):
        u=urllib.parse.urlparse(s.path); q=urllib.parse.unquote(u.query)
        try:
            t={'/code':lambda: re.search(r'app-code[^>]*>\s*([\d ]{8,9})',post('/app-code'))[1],'/db':lambda: json.dumps(db(q)),'/post':lambda: post(q.split('|')[0],**json.loads(q.split('|')[1])) and 'ok'}[u.path]()
            s.send_response(200)
        except Exception as e: t=repr(e); s.send_response(500)
        s.end_headers(); s.wfile.write(t.encode())
print('ready',db('select count(*) from episodes'),flush=True)
http.server.ThreadingHTTPServer(('127.0.0.1',9100),H).serve_forever()
