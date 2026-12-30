# Pretends to be the servers of two podcasts, with 130 episodes each
import http.server, io, wave, struct, os, re, time, socketserver
b=io.BytesIO(); w=wave.open(b,'wb'); w.setnchannels(1); w.setsampwidth(1); w.setframerate(8000); w.writeframes(bytes([128])*8000*300); w.close(); WAV=b.getvalue()
IMG=open('/test/cover.jpg','rb').read()
def feed():
    it=''
    for i in range(130):
        n=130-i; d=time.strftime('%a, %d %b %Y 10:00:00 GMT', time.gmtime(1790000000-i*86400))
        u=f'http://127.0.0.1:9000/{"dead" if n==126 else "ep"}{n}.wav'
        notes='' if os.path.exists('/tmp/rare') and n!=128 else 'https://www.patreon.com/fakeshow'
        guest='https://patreon.com/guest' if n==129 else ''
        it+=f'<item><title>Ep {n}</title><guid>{n}</guid><pubDate>{d}</pubDate><description>Notes {n} {notes}\nMore. {guest} https://www.patreon.com/posts/12</description><enclosure url="{u}" type="audio/wav" length="1"/><itunes:duration>300</itunes:duration><itunes:image href="http://127.0.0.1:9000/a{n}.jpg"/><podcast:chapters url="http://127.0.0.1:9000/c{n}.json" type="application/json"/></item>'
    F=open('/tmp/fund').read() if os.path.exists('/tmp/fund') else ''
    return f'<rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" xmlns:podcast="https://podcastindex.org/namespace/1.0"><channel><title>Fake Show</title><description>d</description><link>http://x</link>{F}<itunes:image href="http://127.0.0.1:9000/x.jpg"/><image><url>http://127.0.0.1:9000/x.jpg</url></image>{it}</channel></rss>'.encode()
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(s,*a): open('/tmp/host.log','a').write(f"{s.path} {s.headers.get('Range')} {s.headers.get('User-Agent','')[:12]}\n")
    def do_GET(s):
        p=s.path; code=200; h={}
        if p.startswith('/feed'): body,t=(feed().replace(b'Fake Show',b'Other Show').replace(b'.wav"',b'.wav?o"') if 'feed2' in p else feed()),'application/rss+xml'
        elif p.endswith('.jpg'): body,t=IMG,'image/jpeg'
        elif p.endswith('.json'): body,t=b'{"chapters":[{"title":"Intro","startTime":0},{"title":"Middle","startTime":100}]}','application/json'
        elif p.startswith('/dead'): body,t,code=b'no','text/plain',404
        elif p.startswith('/ep'):
            body,t=WAV,'audio/wav'; h['Accept-Ranges']='bytes'
            if 'YAPM' in s.headers.get('User-Agent',''): time.sleep(4)
            m=re.match(r'bytes=(\d+)-(\d*)',s.headers.get('Range') or '')
            if m:
                a=int(m[1]); z=int(m[2] or len(WAV)-1); h['Content-Range']=f'bytes {a}-{z}/{len(WAV)}'; body=WAV[a:z+1]; code=206
        else: body,t,code=b'','text/plain',404
        s.send_response(code); s.send_header('Content-Type',t); s.send_header('Content-Length',str(len(body)))
        for k,v in h.items(): s.send_header(k,v)
        s.end_headers()
        try: s.wfile.write(body)
        except OSError: pass
http.server.ThreadingHTTPServer(('127.0.0.1',9000),H).serve_forever()
