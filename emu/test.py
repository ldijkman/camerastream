import subprocess, sys, time, re, os, io, json, threading, socket, struct, math
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from PIL import Image, ImageDraw
API=int(sys.argv[1]); OUT=f'out/{API}'; os.makedirs(OUT,exist_ok=True)
PK='nl.dijkman.camerastream'; NS='com.arkconcepts.cameraserve'
logf=open(OUT+'/log.txt','w')
def log(*a):
    s=' '.join(map(str,a))
    if s.startswith('---'): crash()
    s=time.strftime('%H:%M:%S ')+s; print(s,flush=True); logf.write(s+'\n'); logf.flush()
def sh(*c,b=False,t=60):
    try: r=subprocess.run(['adb']+list(c),capture_output=True,timeout=t)
    except subprocess.TimeoutExpired: return b'' if b else 'TIMEOUT'
    return r.stdout if b else (r.stdout+r.stderr).decode(errors='replace')
def crash():
    lc=sh('logcat','-d',t=60); L=lc.split('\n')
    open(OUT+'/crash.txt','w').write('\n'.join(l for l in L if re.search(r'^E.AndroidRuntime|E AndroidRuntime|VerifyError|FATAL|ANR in',l))[-20000:]); return lc.count('FATAL EXCEPTION')
def shell(c,**k): return sh('shell',c,**k)
n=[0]
def shot(name):
    n[0]+=1
    shell('screencap -p /data/local/tmp/s.png'); sh('pull','/data/local/tmp/s.png',f'{OUT}/t.png')
    try:
        im=Image.open(f'{OUT}/t.png').convert('RGB'); 
        rot=shell('dumpsys input | grep -i SurfaceOrientation')
        j=im.copy(); j.thumbnail((1000,1000)); j.save(f'{OUT}/{n[0]:02d}_{name}.jpg',quality=80); os.remove(f'{OUT}/t.png'); return im
    except Exception as e: log('shot failed',name,e)
BAR=['^Listen','^Talk','^Alarm','^Cameras','^Close']
def nodes():
    for _ in range(2):
        shell('rm -f /data/local/tmp/u.xml'); shell('uiautomator dump /data/local/tmp/u.xml',t=14)
        x=shell('cat /data/local/tmp/u.xml')
        if '<hierarchy' in x:
            return [(m.group(1) or '',m.group(2) or '',m.group(3) or '',[int(v) for v in re.findall(r'\d+',m.group(4))]) for m in re.finditer(r'<node[^>]*?text="([^"]*)"[^>]*?resource-id="([^"]*)"[^>]*?class="([^"]*)"[^>]*?bounds="([^"]*)"',x)]
        time.sleep(1)
    return []
def tap(txt,rid=False,scroll=False):
    for k in range(6 if scroll else 2):
        for t,r,c,b in nodes():
            if (re.search(txt,r) if rid else re.search(txt,t.replace('&#10;','\n'),re.I)):
                shell(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1.5); return True
        if scroll:
            w,h=size(); shell(f'input swipe {w//3} {h*7//10} {w//3} {h*4//10} 400')
        time.sleep(1)
    w,h=size(); d=int(re.findall(r'\d+',shell('wm density'))[-1])/160 if API>=19 else 2.6
    if txt in BAR and h>w:
        shell(f'input tap {int((BAR.index(txt)+.5)*w/5)} {int(h-(48+35)*d)}'); time.sleep(1.5); log('  (by place)',txt); return True
    if txt=='Stop the alarm':
        im=shot('find'); px=im.load(); W,H=im.size; pts=[(x,y) for x in range(0,W,6) for y in range(H//3,H*7//10,6) if min(px[x,y])>245]
        if pts: shell(f'input tap {sum(p[0] for p in pts)//len(pts)} {max(p[1] for p in pts)-14}'); time.sleep(1); log('  (by place)',txt); return True
    log('  NOT FOUND:',txt); return False
def size():
    im=Image.open(io.BytesIO(sh('exec-out','screencap -p',b=True))) if API>=21 else None
    if im: return im.size
    shell('screencap -p /data/local/tmp/s.png'); sh('pull','/data/local/tmp/s.png','/tmp/z.png'); return Image.open('/tmp/z.png').size
def top(): return re.sub(r'\s+',' ',(lambda z: z.strip().split('\n')[0])(shell('dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity|ResumedActivity" '))).strip()
def prefs(): return shell(f'cat /data/data/{PK}/shared_prefs/{PK}_preferences.xml')
def pref(k):
    m=re.search(r'name="%s"(?: value="([^"]*)" ?/>|>([^<]*)<)'%k,prefs()); return m and (m.group(1) or m.group(2))
def check(name,ok,extra=''): log('OK  ' if ok else 'FAIL',name,extra)
def allow():
    for _ in range(4):
        time.sleep(1.5)
        hit=False
        for t,r,c,b in nodes():
            if re.search('permission_allow_foreground_only_button|permission_allow_button$',r):
                log('  dialog:', [x[0] for x in nodes() if 'permission_message' in x[1]])
                shell(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); hit=True; break
        if not hit: return
def status():
    sh('forward','tcp:18080','tcp:8080')
    r=subprocess.run(['curl','-s','-m','5','http://127.0.0.1:18080/status'],capture_output=True,text=True).stdout
    try: return json.loads(r)
    except Exception: return {'raw':r}
def start(a='MainActivity'): shell(f'am start -n {PK}/{NS}.{a}'); time.sleep(4)
def live(want=True,mx=40):
    t0=time.time()
    while time.time()-t0<mx:
        st=status()
        if st.get('live') is want: break
        time.sleep(2)
    log('  live',st.get('live'),'after',round(time.time()-t0),'s'); return st
def alarm(): return shell('dumpsys notification | grep -cE "channel=alarm |ALARM: "').strip()
def vib(): return shell('dumpsys vibrator | head -30')
def playing():
    x=shell('dumpsys audio'); return bool(re.search(r'usage=USAGE_ALARM[^\n]*',x) and re.search(r'state:started[^\n]*USAGE_ALARM',x))

# ---- fake camera on the host (10.0.2.2:8090)
S={'live':True,'sound':True,'up':True,'socks':[]}
def jpg(i):
    im=Image.new('RGB',(640,480),(40,60,90)); d=ImageDraw.Draw(im); d.rectangle([40+i%200,200,240+i%200,360],fill=(200,170,120)); d.text((20,20),f'fake camera {i}',fill='white')
    b=io.BytesIO(); im.save(b,'JPEG'); return b.getvalue()
class H(BaseHTTPRequestHandler):
    def log_message(s,*a): pass
    def do_GET(s):
        if not S['up']: s.connection.close(); return
        S['socks'].append(s.connection)
        try:
            if s.path=='/status':
                b=json.dumps({'camera':'Baby room','live':S['live'],'sound':S['sound'],'level':30,'talk':True,'talking':False}).encode()
                s.send_response(200); s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b)
            elif s.path=='/stream':
                s.send_response(200); s.send_header('Content-Type','multipart/x-mixed-replace; boundary=b'); s.end_headers(); s.wfile.write(b'--b\r\n'); i=0
                while S['up']:
                    f=jpg(i); i+=5
                    s.wfile.write(b'Content-Type: image/jpeg\r\nContent-Length: %d\r\n\r\n'%len(f)+f+b'\r\n--b\r\n'); time.sleep(.3)
            elif s.path=='/audio.wav':
                if not S['sound']: s.send_response(503); s.end_headers(); return
                S['listens']=S.get('listens',0)+1
                s.send_response(200); s.end_headers(); s.wfile.write(b'RIFF\xff\xff\xff\xffWAVEfmt '+struct.pack('<IHHIIHH',16,1,1,16000,32000,2,16)+b'data\xff\xff\xff\xff')
                while S['up'] and S['sound']: s.wfile.write(b'\0'*3200); time.sleep(.1)
        except Exception: pass
def cam(up):
    if up:
        S['up']=True; S['srv']=ThreadingHTTPServer(('0.0.0.0',8090),H); S['srv'].daemon_threads=True; threading.Thread(target=S['srv'].serve_forever,daemon=True).start()
    else:
        S['up']=False; S['srv'].shutdown(); S['srv'].server_close()
        for c in S['socks']:
            try: c.shutdown(socket.SHUT_RDWR)
            except Exception: pass
        S['socks'].clear()

apk='new.apk'; sh('root'); time.sleep(3); sh('wait-for-device')
log('API',API); log(sh('install',apk,t=180).strip()[-60:]); sh('logcat','-c'); log(shell('settings put secure immersive_mode_confirmations confirmed; id').strip())
try:
    log('--- 1. first question'); start(); shot('first'); check('asks',bool([1 for x in nodes() if 'What is this phone' in x[0]]),top())
    tap('Baby camera'); allow(); time.sleep(3)
    if API<21: tap('^OK$')
    shot('baby'); check('role/sound',pref('role')=='cam' and pref('sound')=='true',(pref('role'),pref('sound'))); 
    allow(); st=live(); log('status',st); check('live + sound',st.get('live') is True and st.get('sound') is True)
    shell('input keyevent 3'); time.sleep(9); st=status(); check('home = not live',st.get('live') is False,(st.get('live'),st.get('sound'))); start(); time.sleep(3); check('live again',live().get('live') is True); shot('camera')
    log('--- 2. settings'); w,h=size(); w,h=max(w,h),min(w,h); nb=0 if API<30 else 0
    for fx in (.86,.82,.9):
        shell(f'input tap {int(w*fx)} {h-60}'); time.sleep(4)
        if 'SettingsActivity' in top(): break
    log(top()); shot('settings1'); w,h=size(); log('texts',[x[0] for x in nodes() if x[0]])
    shell(f'input swipe {w//3} {h*8//10} {w//3} {h//10} 500'); time.sleep(1); shot('settings2'); shell(f'input swipe {w//3} {h//5} {w//3} {h*9//10} 300'); time.sleep(1)
    for p,inside in (('^Picture$','Picture size'),('^Text in the picture$','Time position'),('^Sound and talk$','Talk back'),('^Keep it running$','Dim the screen'),('^Away from home','Tailscale'),('^Advanced$','Port number'),('^About$','Website')):
        if tap(p,scroll=True):
            shot('page_'+re.sub(r'\W','',p)); check('page '+p,bool([1 for x in nodes() if inside in x[0]])); tap('Back to Settings'); check('  back',bool([1 for x in nodes() if re.search('Close settings|Camera name|Advanced',x[0])]))
    for _ in range(3): shell(f'input swipe {w//3} {h//4} {w//3} {h*9//10} 200')
    tap('^Picture$',scroll=True); tap('^Pictures per second$'); tap(r'^5 \('); tap('Back to Settings'); log('summary',[x[0] for x in nodes() if 'per second' in x[0]],pref('fps'))
    log('--- 3. this phone = watch')
    for _ in range(3): shell(f'input swipe {w//3} {h//4} {w//3} {h*9//10} 200')
    tap('What is this phone'); tap('^Watch'); time.sleep(3); shot('watch_pick'); check('watch screen','WatchActivity' in top(),top()); check('role',pref('role')=='watch')
    shell('input keyevent 3'); time.sleep(1); start(); check('opens in watch','WatchActivity' in top(),top())
    log('--- 4. alarm'); cam(True)
    xs=[x for x in nodes() if 'EditText' in x[2]]
    if xs:
        b=xs[0][3]; shell(f'input tap {b[2]-20} {(b[1]+b[3])//2}'); shell('input keyevent 123'); shell('input text 10.0.2.2:8090'); shell('input keyevent 66')
    time.sleep(5); log('url',pref('watch_url')); 
    if pref('watch_url')!='http://10.0.2.2:8090':
        log('typing failed:',pref('watch_url')); shell(f'am force-stop {PK}'); f=f'/data/data/{PK}/shared_prefs/{PK}_preferences.xml'
        open('/tmp/p.xml','w').write(re.sub(r'\s*<string name="watch_url">[^<]*</string>','',shell('cat '+f).replace('\r','')).replace('</map>','<string name="watch_url">http://10.0.2.2:8090</string></map>'))
        sh('push','/tmp/p.xml','/data/local/tmp/p.xml'); shell('cat /data/local/tmp/p.xml > '+f); start('WatchActivity'); time.sleep(4); log('url',pref('watch_url'),top())
    shot('watching'); w,h=size(); d=int(re.search(r'(\d+)\s*$',shell('wm density').strip()).group(1))/160 if API>=18 else 2.6
    im=shot('bar'); 
    def bar(k): tap(['^Listen','^Talk','^Alarm','^Cameras','^Close'][k])
    bar(0); allow(); time.sleep(5); shot('listening'); log('guard service',shell(f'dumpsys activity services {PK} | grep -E "ServiceRecord|isForeground"').strip()); check('sound asked',S.get('listens',0)>0)
    log('bar',[x[0] for x in nodes() if 'Alarm' in x[0] or 'Listen' in x[0] or 'Baby' in x[0]]); shell('input keyevent 26'); time.sleep(3); cam(False); t0=time.time(); time.sleep(10); a10=alarm(); time.sleep(14); a=alarm(); check('no alarm at 10 s',a10 in('0',''),a10); check('alarm rings, screen off',a not in('0','') or playing(),a); log('alarm sound playing:',playing())
    log([l for l in shell('dumpsys audio').split('\n') if 'ALARM' in l and 'started' in l][:3])
    shell('input keyevent 224' if API>=20 else 'input keyevent 26'); time.sleep(1); shell('input keyevent 82'); time.sleep(1); start(); im=shot('alarm')
    log('texts',[x[0] for x in nodes() if x[0]])
    # the white button on the red box
    W,Hh=im.size; px=im.load(); pts=[(x,y) for x in range(0,W,8) for y in range(Hh//4,Hh*4//5,8) if px[x,y][0]>245 and px[x,y][1]>245 and px[x,y][2]>245]
    if pts: cx=sum(p[0] for p in pts)//len(pts); cy=0; tap('Stop the alarm')
    time.sleep(3); shot('stopped'); check('stop works',alarm() in('0','') or not playing(),(alarm(),playing()))
    L=S.get('listens',0); cam(True); time.sleep(9); shot('back'); check('listens again by itself',S.get('listens',0)>L); check('alarm note gone',alarm() in('0',''),alarm())
    S['live']=False; time.sleep(22); shot('not_live'); check('rings when camera app closed',(alarm() not in('0','') or playing()),alarm()); S['live']=True; time.sleep(6); check('quiet again',alarm() in('0','') and not playing(),alarm())
    S['sound']=False; time.sleep(22); shot('sound_off'); check('rings when sound off',(alarm() not in('0','') or playing()),alarm()); L=S.get('listens',0); S['sound']=True; time.sleep(8); check('sound comes back',S.get('listens',0)>L); check('quiet',alarm() in('0',''))
    shell('input keyevent 4'); time.sleep(3); shot('pick_after'); check('service gone after Back','ServiceRecord' not in shell(f'dumpsys activity services {PK}'))
    log('--- 5. use this phone as camera'); tap('Use this phone as the camera',scroll=True); time.sleep(3); shot('as_camera'); check('camera','MainActivity' in top(),top()); check('role',pref('role')=='cam')
    log('--- 6. an update does not ask'); shell(f'am force-stop {PK}'); log(sh('install','-r',apk,t=180).strip()[-30:]); shell(f'pm clear {PK}'); start(); time.sleep(1); shot('after_update'); check('no question',not [1 for x in nodes() if 'What is this phone' in x[0]],top()+str(pref('role')))
except Exception as e:
    import traceback; log(traceback.format_exc())
log('crashes:',crash())
