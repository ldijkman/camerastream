src=open('emu/test.py').read(); src=src[:src.index("apk='new.apk")]; exec(src)
def qr(): return pref('qr_show')!='false'
def cur(): x=shell('dumpsys activity activities'); m=re.search(r'm(?:Focused|Resumed)Activity:? ?.*',x); return m.group(0).strip() if m else x[:300]
def tapxy(p): shell(f'input tap {p[0]} {p[1]}'); time.sleep(1.2)
def hold(p,ms): shell(f'input swipe {p[0]} {p[1]} {p[0]+1} {p[1]} {ms}'); time.sleep(1)
def flips(name,want):
    a=qr(); tapxy(QR); time.sleep(.6); b=qr(); check(name,(a!=b)==want,(a,b))
sh('root'); time.sleep(3); sh('wait-for-device'); log('API',API,sh('install','new.apk',t=180).strip()[-10:]); shell('settings put secure immersive_mode_confirmations confirmed'); sh('logcat','-c')
try:
    start()
    if API<21:   # answer the first question in the settings file, uiautomator does not work here
        shell(f'am force-stop {PK}'); d=f'/data/data/{PK}/shared_prefs'; shell('mkdir '+d); shell('chmod 777 '+d)
        open('/tmp/q.xml','w').write('<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name="role">cam</string><boolean name="sound" value="true" /></map>\n')
        sh('push','/tmp/q.xml','/data/local/tmp/q.xml'); shell(f'cat /data/local/tmp/q.xml > {d}/{PK}_preferences.xml; chmod 666 {d}/{PK}_preferences.xml'); start(); time.sleep(2)
        if API==19: shell('input tap 1218 367'); time.sleep(1)
    else: tap('Baby camera'); allow(); time.sleep(3)
    time.sleep(2); ns=nodes(); f=lambda s:[((b[0]+b[2])//2,(b[1]+b[3])//2) for t,r,c,b in ns if re.search(s,t)]
    w,h=size(); w,h=max(w,h),min(w,h); log('size',w,h,'texts',[x[0] for x in ns if x[0]])
    q=f('^QR'); st_=f('^Settings'); log(q,st_); QR=q[0] if q else (int(w*.427),h-60); SET=st_[0] if st_ else (int(w*.862),h-60)
    lk=[b for t,r,c,b in ns if r.endswith('/lock')]; L=((lk[0][0]+lk[0][2])//2,(lk[0][1]+lk[0][3])//2) if lk else (w//2,h//2); log('lock at',L)
    can=API>=18
    if API>=21: tapxy((w*3//4,h//2))
    shot('start'); a=qr(); tapxy(QR)
    if can and qr()==a: hold(L,1500); log('was locked, now unlocked')
    shot('open'); flips('unlocked: QR works',True); flips('unlocked: QR works again',True)
    tapxy(L); shot('locked'); flips('locked: QR tap ignored',False); shot('tap_hint')
    tapxy(SET); check('locked: Settings ignored','MainActivity' in cur(),cur())
    for _ in range(3): shell('input keyevent 4'); time.sleep(.5)
    time.sleep(1); check('locked: Back ignored','MainActivity' in cur(),cur()); st=status(); check('stream alive while locked',st.get('live') is True,st)
    if can:
        hold(L,400); flips('short hold does not unlock',False)
        subprocess.Popen(['adb','shell',f'input swipe {L[0]} {L[1]} {L[0]+1} {L[1]} 900']); time.sleep(.9); shot('holding'); time.sleep(1.5)
        if API>=30: tapxy(QR); time.sleep(3.2); shell(f'input motionevent DOWN {L[0]} {L[1]}; screencap -p /data/local/tmp/r.png; input motionevent UP {L[0]} {L[1]}'); sh('pull','/data/local/tmp/r.png','/tmp/r.png'); Image.open('/tmp/r.png').convert('RGB').save(f'{OUT}/ring.jpg',quality=85); time.sleep(1); a=qr(); tapxy(QR); (tapxy(L) if qr()!=a else 0)
        hold(L,1500); shot('unlocked'); flips('hold 1 s unlocks',True)
    log('--- by itself'); time.sleep(37); shot('dimmed'); tapxy(QR); shot('woken'); flips('auto lock: QR tap ignored',False); check('status',status().get('live') is True)
    if can: hold(L,1500); flips('unlocked again',True); tapxy(SET); check('Settings opens','SettingsActivity' in cur(),cur()); shot('settings'); shell('input keyevent 4'); time.sleep(3); flips('back from Settings: not locked',True)
    log('--- setting off'); shell(f'am force-stop {PK}'); fn=f'/data/data/{PK}/shared_prefs/{PK}_preferences.xml'
    x=re.sub(r'\s*<boolean name="touch_lock"[^>]*>','',shell('cat '+fn).replace('\r','')).replace('</map>','<boolean name="touch_lock" value="false" /></map>'); open('/tmp/p.xml','w').write(x)
    sh('push','/tmp/p.xml','/data/local/tmp/p.xml'); shell('cat /data/local/tmp/p.xml > '+fn); start(); time.sleep(37); tapxy(L); shot('off'); flips('off: QR works after 37 s',True)
except Exception as e:
    import traceback; log(traceback.format_exc())
log('crashes:',crash())
