src=open('emu/test.py').read(); src=src[:src.index("apk='new.apk")]
exec(src.replace("'talk':True,","'talk':True,'lullaby':L,"))
import urllib.parse
L={'on':False,'song':'','want':-1,'left':0,'vol':0,'loud':35,'sound':0,'mute':False}; POSTS=[]
def do_POST(s):
    POSTS.append(s.path); q=dict(urllib.parse.parse_qsl(s.path.partition('?')[2]))
    if 'stop' in s.path: L.update(on=False,left=0)
    elif 'song' not in q: L.update(loud=int(q['loud']))
    else: L.update(loud=int(q.get('loud',35)),sound=int(q.get('sound',0)),on=True,want=int(q['song']),song=['All','Brahms'][int(q['song'])>=0],left=int(q['min']),vol=int(q['vol']))
    b=json.dumps(L).encode(); s.send_response(200); s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b)
H.do_POST=do_POST
F=f'/data/data/{PK}/shared_prefs/{PK}_preferences.xml'
def setp(xml):
    shell(f'am force-stop {PK}'); d=f'/data/data/{PK}/shared_prefs'; shell('mkdir '+d); shell('chmod 777 '+d)
    open('/tmp/q.xml','w').write('<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>'+xml+'</map>\n')
    sh('push','/tmp/q.xml','/data/local/tmp/q.xml'); shell(f'cat /data/local/tmp/q.xml > {F}; chmod 666 {F}')
def post(q,m='POST'):
    sh('forward','tcp:18080','tcp:8080'); return subprocess.run(['curl','-s','-m','6','-X',m,'-w',' [%{http_code}]','http://127.0.0.1:18080/lullaby?'+q],capture_output=True,text=True).stdout
def vol(v): shell(f'service call audio 3 i32 3 i32 {v} i32 0' if API<20 else f'media volume --stream 3 --set {v}' if API<30 else f'cmd media_session volume --stream 3 --set {v}')
def lu(): return status().get('lullaby',{})
def tracks(): return [l.strip()[:170] for l in shell('dumpsys media.audio_flinger').split('\n') if re.search(r'\b22050\b',l) and 'AT::' not in l and 'removeTrack' not in l and 'addTrack' not in l][:3]
def cpu(): 
    x=shell('top -n 1 -m 12' if API<26 else 'top -b -n 1 -m 12'); return [l.strip()[:120] for l in x.split('\n') if 'camerastream' in l or 'dijkman' in l]
sh('root'); time.sleep(3); sh('wait-for-device'); log('API',API,sh('install','new.apk',t=180).strip()[-10:]); shell('settings put secure immersive_mode_confirmations confirmed'); sh('logcat','-c')
if API>=33: shell(f'pm grant {PK} android.permission.POST_NOTIFICATIONS')
if API>=23: shell(f'pm grant {PK} android.permission.RECORD_AUDIO'); shell(f'pm grant {PK} android.permission.CAMERA')
try:
    start(); 
    log('--- 1. the camera phone'); setp('<string name="role">cam</string><boolean name="sound" value="true" />'); start(); allow(); time.sleep(6); st=status(); log(st); check('status has it',st.get('lullaby',{}).get('on') is False)
    check('GET refused','[409]' in post('song=0','GET')); check('quiet after GET',not lu().get('on'))
    vol(9)
    log(post('song=2&min=30&vol=1')); time.sleep(3); x=lu(); check('plays the song asked',x.get('on') and 'Twinkle' in x.get('song',''),x); t=tracks(); check('sound track at 22050',bool(t),t); log('cpu',cpu()); shot('cam_lullaby'); st=status(); check('mic alive while it plays',st.get('sound') is True,(st.get('level'),st.get('recent')))
    log(post('song=2&min=15&vol=2')); time.sleep(1); x=lu(); check('only time and loudness change',x.get('left')==15 and x.get('vol')==2 and x.get('loud')==100,x); log(post('loud=8')); x=lu(); check('slider: only the loudness',x.get('loud')==8 and x.get('left')==15 and 'Twinkle' in x.get('song',''),x); log(post('song=2&min=30&loud=60&sound=1')); time.sleep(2); x=lu(); check('music box sound',x.get('sound')==1 and x.get('loud')==60 and x.get('on') and bool(tracks()),x); log(post('song=2&min=30&vol=0')); time.sleep(2); x=lu(); check('organ is the standard, old vol=0 is 35',x.get('sound')==0 and x.get('loud')==35,x)
    log(post('song=-1&min=30&vol=0')); time.sleep(2); x=lu(); check('all: starts with the first','Brahms' in x.get('song',''),x); time.sleep(36); x=lu(); check('all: next song','Slaap' in x.get('song',''),x)
    log(post('song=9&min=30&vol=1')); time.sleep(3); x=lu(); check('new song plays','Ik ga slapen' in x.get('song',''),(x,tracks()))
    log(post('stop')); time.sleep(3); x=lu(); check('stop',not x.get('on') and not tracks(),(x,tracks()))
    log(post('song=8&min=1&vol=1')); time.sleep(45); check('still on at 45 s (song of 31 s starts again)',lu().get('on')); time.sleep(20); x=lu(); check('ends by itself after a minute',not x.get('on') and not tracks(),x)
    log(post('song=3&min=30&vol=1')); time.sleep(2); shell('input keyevent 3'); time.sleep(5); check('camera screen left: music stops',not tracks(),tracks()); r=post('song=1&min=30&vol=1'); check('refused while closed','[409]' in r,r); start(); time.sleep(3)
    for v,want in ((0,True),(9,False)):
        vol(v); time.sleep(1); check(f'volume {v}: mute={want}',lu().get('mute') is want or API<20,lu())
    setp('<string name="role">cam</string><boolean name="talk_ok" value="false" />'); start(); allow(); time.sleep(4); r=post('song=1&min=30&vol=1'); check('talk + lullaby off: refused','[409]' in r and 'off' in r,r)
    if API<20:   # is it the emulator? music without the microphone
        setp('<string name="role">cam</string>'); start(); allow(); time.sleep(4); log('no mic:',post('song=-1&min=30&vol=1')); 
        for _ in range(3): time.sleep(5); log(tracks()[:1])
        time.sleep(24); x=lu(); check('without the microphone: next song after 39 s','Slaap' in x.get('song',''),x); post('stop'); time.sleep(3); check('stopped',not tracks() or API==16,tracks())
    log('crashes:',crash()); log('--- 2. the watch phone'); cam(True); setp('<string name="role">watch</string><string name="watch_url">http://10.0.2.2:8090</string>'); start('WatchActivity'); time.sleep(5); shot('watching'); w,h=size(); log('size',w,h)
    d=int(re.findall(r'\d+',shell('wm density'))[-1])/160 if API>=19 else 2.6
    ok=API>=33 and tap('^Lullaby')
    if not ok: shell(f'input tap {int(2.5*w/6)} {int(h-(48+35)*d) if h>w else h-90}'); time.sleep(2)
    shot('window'); 
    if API>=33:
        log([x[0] for x in nodes() if x[0]]); check('all in the window',tap('Ik ga slapen',scroll=True)); shot('window_song'); tap('^Play$'); time.sleep(3); shot('playing'); log('posts',POSTS); check('asked the right song',POSTS[-1:]==['/lullaby?song=9&min=30&vol=0&loud=35&sound=0'],POSTS)
        tap('^Lullaby'); time.sleep(1); shot('window_playing')
        shell('uiautomator dump /sdcard/u.xml'); xm=shell('cat /sdcard/u.xml'); m=re.search(r'class="android.widget.SeekBar"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',xm); check('slider there',m); x0,y0,x1,y1=map(int,m.groups()); ym=(y0+y1)//2; shell(f'input swipe {x0+(x1-x0)*35//100} {ym} {x0+(x1-x0)*8//10} {ym} 900'); time.sleep(2); log('slider posts',POSTS[-6:]); check('slider sends the loudness while it plays','?loud=' in POSTS[-1] and L['loud']>65 and L['on'],(POSTS[-1],L)); shot('slider')
        tap('^Close$'); keep=dict(L); L.pop('loud'); L.pop('sound'); time.sleep(2); tap('^Lullaby'); time.sleep(1); shot('old_camera'); tt=' '.join(x[0] for x in nodes() if x[0]); check('old camera: no organ choice',"Soft organ" not in tt.replace('soft organ','') and 'How loud' in tt,tt); tap('^Close$'); L.update(keep); time.sleep(2); tap('^Lullaby'); time.sleep(1);  log([x[0] for x in nodes() if x[0]]); check('stop',tap('^Stop$') and 'stop' in POSTS[-1],POSTS); time.sleep(2); shot('stopped')
    else:   # by place: the Play button is the right one at the bottom of the window
        shell('input keyevent 20') if False else None; im=shot('w2')
except Exception as e:
    import traceback; log(traceback.format_exc())
log('crashes:',crash())
