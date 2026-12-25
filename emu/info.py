src=open('emu/test.py').read(); src=src[:src.index("apk='new.apk")]; exec(src)
F=f'/data/data/{PK}/shared_prefs/{PK}_preferences.xml'
def setp(xml):
    shell(f'am force-stop {PK}'); d=f'/data/data/{PK}/shared_prefs'; shell('mkdir '+d); shell('chmod 777 '+d)
    open('/tmp/q.xml','w').write('<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>'+xml+'</map>\n')
    sh('push','/tmp/q.xml','/data/local/tmp/q.xml'); shell(f'cat /data/local/tmp/q.xml > {F}; chmod 666 {F}')
sh('root'); time.sleep(3); sh('wait-for-device'); log('API',API,sh('install','new.apk',t=180).strip()[-10:]); shell('settings put secure immersive_mode_confirmations confirmed'); sh('logcat','-c')
if API>=23: shell(f'pm grant {PK} android.permission.RECORD_AUDIO'); shell(f'pm grant {PK} android.permission.CAMERA')

def box(): 
    b=[x for x in nodes() if x[1].endswith('/info')] if API>=33 else []
    return b[0] if b else None
def hit(x,y): shell(f'input tap {int(x)} {int(y)}'); time.sleep(2.5)
C='<string name="role">cam</string><boolean name="touch_lock" value="false" /><boolean name="loc_asked" value="true" />'
try:
    start(); setp(C); start(); allow(); time.sleep(5)
    if API==19: [(shell('input tap 1218 367'),time.sleep(2)) for _ in range(2)]
    w,h=size(); w,h=max(w,h),min(w,h); d=int(re.findall(r'\d+',shell('wm density'))[-1])/160 if API>=19 else 2.6
    X,Y=60*d,30*d; shot('all'); log(box()); hit(X,Y); shot('small'); b=box(); log(b); check('small = one line',API<33 or (b and '\n' not in b[0] and '&#10;' not in b[0] and '/stream' in b[0]),b)
    check('saved',pref('info_small')=='true',pref('info_small')); start(); time.sleep(5); shot('after_restart'); shell(f'am force-stop {PK}'); start(); time.sleep(6); shot('new_start'); b=box(); check('still small after a new start',API<33 or (b and 'Picture' not in b[0]),b)
    hit(X,Y); shot('all_again'); b=box(); check('everything back',API<33 or 'Picture' in b[0],b); check('saved',pref('info_small')=='false')
    if API>=33:
        for p in('FINE','COARSE'): shell(f'pm revoke {PK} android.permission.ACCESS_{p}_LOCATION')
        start(); time.sleep(6); b=box(); log(b); t=b[0].replace('&#10;','\n').split('\n'); i=[k for k,l in enumerate(t) if l.startswith('Wi-Fi')][0]; l,to,r,bo=b[3]; lh=(bo-to-16*d)/len(t)
        hit(X,to+8*d+lh*(i+.5)); shot('wifi_line'); log([x[0] for x in nodes() if x[0]][:6]); check('Wi-Fi line asks for location, box not folded',pref('info_small')!='true'); shell('input keyevent 4'); time.sleep(2); hit(X,Y); check('another line folds it',pref('info_small')=='true')
        hit(X,Y); setp(C+'<boolean name="sound" value="true" />'); start(); allow(); time.sleep(5); hit(X,Y); shot('baby_small'); 
        sh('forward','tcp:18080','tcp:8080'); p=subprocess.Popen(['curl','-s','-m','9','-o','/dev/null','http://127.0.0.1:18080/stream']); time.sleep(4); shot('watching'); log(box()); p.wait()
    check('alive',status().get('version')=='2.36')
except Exception as e:
    import traceback; log(traceback.format_exc())
log('crashes:',crash())
