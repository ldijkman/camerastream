src=open('emu/test.py').read(); src=src[:src.index("apk='new.apk")]
assert "'level':30," in src
exec(src.replace("'level':30,","'level':S.get('level',5),**({'recent':S['recent']} if S.get('recent') else {}),"))
F=f'/data/data/{PK}/shared_prefs/{PK}_preferences.xml'
def note(i): return bool(re.search(r'camerastream[^\n]*(\|%d\||id=%d\b|id=0x%x\b)'%(i,i,i),shell('dumpsys notification').split('mArchive')[0]))
PL=API<33   # uiautomator does not get a quiet screen there: tap by place
TAPS={'^Normal':(.336,.491),'^OK$':(.83,.756),'Stop for 5 minutes':(.5,.506),'ok2':(.5,.506)}
def tp(k):
    if not PL: return tap('^OK$' if k=='ok2' else k)
    w,h=size(); shell(f'input tap {int(w*TAPS[k][0])} {int(h*TAPS[k][1])}'); time.sleep(1.5); return True
def setp(xml):
    shell(f'am force-stop {PK}'); d=f'/data/data/{PK}/shared_prefs'; shell('mkdir '+d); shell('chmod 777 '+d)
    open('/tmp/q.xml','w').write('<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name="role">watch</string><string name="watch_url">http://10.0.2.2:8090</string>'+xml+'</map>\n')
    sh('push','/tmp/q.xml','/data/local/tmp/q.xml'); shell(f'cat /data/local/tmp/q.xml > {F}; chmod 666 {F}')
QUIET_=[4,6,5,4,8,5,4,6,5,4]; BANG=[4,6,5,4,92,5,4,6,5,4]; CRY=[5,5,72,70,20,75,68,15,72,80]; MID=[60]*10
def set_(r,l): S['recent']=r; S['level']=l
def until(f,mx):
    t0=time.time()
    while time.time()-t0<mx:
        if f(): return round(time.time()-t0,1)
        time.sleep(1)
    return None
def texts(): return [x[0].replace('&#10;',' / ') for x in nodes() if x[0]]
def scr(on):
    if on and API<20: return
    if on: shell('input keyevent 224' if API>=20 else 'input keyevent 26'); time.sleep(1); shell('input keyevent 82'); time.sleep(1)
    elif API>=20: shell('input keyevent 223'); time.sleep(2)
sh('root'); time.sleep(3); sh('wait-for-device'); log('API',API,sh('install','new.apk',t=180).strip()[-10:]); shell('settings put secure immersive_mode_confirmations confirmed'); sh('logcat','-c')
if API>=33: shell(f'pm grant {PK} android.permission.POST_NOTIFICATIONS')
try:
    start(); set_(QUIET_,5); cam(True)
    log('--- 1. the window')
    if API>=21:
        setp(''); start('WatchActivity'); time.sleep(4); shot('watching'); tap('^Alarm'); time.sleep(1); shot('window'); log(texts())
        tp('^Normal'); shot('window_normal'); tp('^OK$'); time.sleep(2); shot('on_cry'); log('prefs',pref('watch_alarm'),pref('watch_cry')); check('saved',pref('watch_cry')=='55' and pref('watch_alarm')=='true'); log(texts())
    else:
        setp('<int name="watch_cry" value="55" />'); start('WatchActivity'); time.sleep(5); shot('on_cry'); w,h=size(); log('size',w,h); shell(f'input tap {w//2} {h-int(60*w/411) if h>w else h-90}'); time.sleep(2); shot('window'); shell('input keyevent 4'); time.sleep(1); shot('window_closed')
    check('service runs','ServiceRecord' in shell(f'dumpsys activity services {PK}')); scr(False)
    log('--- 2. quiet and one bang'); time.sleep(12); check('quiet: no alarm',not note(3) and not note(2)); set_(BANG,90); time.sleep(10); check('one bang: no alarm',not note(3)); set_(MID,60); 
    log('--- 3. crying, screen off'); set_(QUIET_,5); time.sleep(4); set_(CRY,75); s=until(lambda:note(3),15); check('rings',s is not None,f'after {s} s'); time.sleep(2); check('makes sound',playing(),[l.strip()[:160] for l in shell('dumpsys audio').split('\n') if 'ALARM' in l and 'started' in l][:2]); check('not the other alarm',not note(2))
    scr(True); start('WatchActivity') if API<21 else None; time.sleep(1); shot('crying'); log(texts()); 
    log('--- 4. stop = 5 minutes')
    if tp('Stop for 5 minutes'):
        time.sleep(3); shot('rest'); check('quiet after stop',not note(3) and not playing()); time.sleep(12); check('stays quiet while loud',not note(3)); log(texts())
        set_(QUIET_,5); time.sleep(26); shot('quiet_again'); log(texts()) if not PL else 0; check('says quiet again',PL or any('Quiet again' in t for t in texts()),'(see picture)' if PL else ''); tp('ok2'); shot('after_ok')
        (tap('^Alarm'),tp('^OK$')) if API>=21 else (setp('<int name="watch_cry" value="55" />'),start('WatchActivity')); time.sleep(3); set_(CRY,75); s=until(lambda:note(3),15); check('OK in the window ends the rest: rings',s is not None,s)
        set_(QUIET_,5); s=until(lambda:not note(3),40); check('stops by itself when quiet',s is not None,s); check('silent',until(lambda:not playing(),5) is not None)
    else: set_(QUIET_,5); s=until(lambda:not note(3),40); check('stops by itself when quiet',s is not None,s)
    log('--- 5. louder choice'); setp('<int name="watch_cry" value="70" />'); set_(MID,60); start('WatchActivity'); time.sleep(14); check('60 is under 70: no alarm',not note(3)); set_([75]*10,75); check('75: rings',until(lambda:note(3),12) is not None)
    log('--- 6. camera gone while crying'); cam(False); s=until(lambda:note(2),40); check('gone alarm rings',s is not None,s); time.sleep(3); check('cry note gone by then',not note(3)); check('sound',playing()); shot('gone'); set_(QUIET_,5); cam(True); check('quiet again',until(lambda:not note(2),20) is not None)
    log('--- 7. sound off at the camera, not listening'); S['sound']=False; s=until(lambda:note(2),40); check('rings: no cry alert without sound',s is not None,s); shot('sound_off'); S['sound']=True; check('quiet again',until(lambda:not note(2),20) is not None)
    log('--- 8. older camera without the list'); S['recent']=None; S['level']=5; time.sleep(8); S['level']=80; s=until(lambda:note(3),20); check('rings',s is not None,s); S['level']=5; check('stops',until(lambda:not note(3),40) is not None)
    log('--- 9. alert off'); setp('<boolean name="watch_alarm" value="true" />'); set_(CRY,80); start('WatchActivity'); time.sleep(14); check('off: no alarm',not note(3)); shell('input keyevent 4'); time.sleep(2); shell('input keyevent 4'); time.sleep(3); check('service gone','ServiceRecord' not in shell(f'dumpsys activity services {PK}'))
    log('--- 10. this phone as camera'); shell(f'am force-stop {PK}'); 
    if API>=23: shell(f'pm grant {PK} android.permission.RECORD_AUDIO'); shell(f'pm grant {PK} android.permission.CAMERA')
    setp('<boolean name="sound" value="true" />'); shell(f"sed -i 's/>watch</>cam</' {F}") if API>=23 else None
    if API>=23: start(); allow(); time.sleep(14); st=status(); check('10 seconds of loudness',len(st.get('recent',[]))==10,(st.get('sound'),st.get('level'),st.get('recent')))
except Exception as e:
    import traceback; log(traceback.format_exc())
log('crashes:',crash())
