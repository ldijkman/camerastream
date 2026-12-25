src=open('emu/test.py').read(); src=src[:src.index("apk='new.apk")]; exec(src)
def qr(): return pref('qr_show')!='false'
def tapxy(p): shell(f'input tap {p[0]} {p[1]}'); time.sleep(1.2)
def hold(p,ms): shell(f'input swipe {p[0]} {p[1]} {p[0]+1} {p[1]} {ms}'); time.sleep(1)
def flips(name,want):
    a=qr(); tapxy(QR); time.sleep(.6); b=qr(); check(name,(a!=b)==want,(a,b))
sh('root'); time.sleep(3); sh('wait-for-device'); log('API',API,sh('install','new.apk',t=180).strip()[-10:]); shell('settings put secure immersive_mode_confirmations confirmed'); sh('logcat','-c')
try:
    start(); tap('Baby camera'); allow(); time.sleep(3)
    if API<21: tap('^OK$'); shell('input keyevent 66')
    time.sleep(2); ns=nodes(); f=lambda s:[((b[0]+b[2])//2,(b[1]+b[3])//2) for t,r,c,b in ns if re.search(s,t)]
    w,h=size(); w,h=max(w,h),min(w,h); log('size',w,h,'texts',[x[0] for x in ns if x[0]])
    q=f('^QR'); st_=f('^Settings'); log(q,st_); QR=q[0] if q else (w*4//7,h-60); SET=st_[0] if st_ else (w*13//14,h-60)
    lk=[b for t,r,c,b in ns if r.endswith('/lock')]; L=((lk[0][0]+lk[0][2])//2,(lk[0][1]+lk[0][3])//2) if lk else (w//2,h//2); log('lock at',L)
    can=API>=18
    if can: hold(L,1400)
    shot('open'); flips('unlocked: QR works',True); flips('unlocked: QR works again',True)
    tapxy(L); shot('locked'); flips('locked: QR tap ignored',False); shot('tap_hint')
    tapxy(SET); check('locked: Settings ignored','MainActivity' in top(),top())
    for _ in range(3): shell('input keyevent 4'); time.sleep(.5)
    time.sleep(1); check('locked: Back ignored','MainActivity' in top(),top()); st=status(); check('stream alive while locked',st.get('live') is True,st)
    if can:
        hold(L,400); flips('short hold does not unlock',False)
        subprocess.Popen(['adb','shell',f'input swipe {L[0]} {L[1]} {L[0]+1} {L[1]} 900']); time.sleep(.9); shot('holding'); time.sleep(1.5)
        hold(L,1500); shot('unlocked'); flips('hold 1 s unlocks',True)
    log('--- by itself'); time.sleep(37); shot('dimmed'); tapxy(QR); shot('woken'); flips('auto lock: QR tap ignored',False); check('status',status().get('live') is True)
    if can: hold(L,1500); flips('unlocked again',True); tapxy(SET); check('Settings opens','SettingsActivity' in top(),top()); shot('settings'); shell('input keyevent 4'); time.sleep(3); flips('back from Settings: not locked',True)
    log('--- setting off'); shell(f'am force-stop {PK}'); fn=f'/data/data/{PK}/shared_prefs/{PK}_preferences.xml'
    x=re.sub(r'\s*<boolean name="touch_lock"[^>]*>','',shell('cat '+fn).replace('\r','')).replace('</map>','<boolean name="touch_lock" value="false" /></map>'); open('/tmp/p.xml','w').write(x)
    sh('push','/tmp/p.xml','/data/local/tmp/p.xml'); shell('cat /data/local/tmp/p.xml > '+fn); start(); time.sleep(37); tapxy(L); shot('off'); flips('off: QR works after 37 s',True)
except Exception as e:
    import traceback; log(traceback.format_exc())
log('crashes:',crash())
