src=open('emu/test.py').read(); src=src[:src.index("apk='new.apk")]; exec(src)
F=f'/data/data/{PK}/shared_prefs/{PK}_preferences.xml'
def setp(xml):
    shell(f'am force-stop {PK}'); d=f'/data/data/{PK}/shared_prefs'; shell('mkdir '+d); shell('chmod 777 '+d)
    open('/tmp/q.xml','w').write('<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>'+xml+'</map>\n')
    sh('push','/tmp/q.xml','/data/local/tmp/q.xml'); shell(f'cat /data/local/tmp/q.xml > {F}; chmod 666 {F}')
sh('root'); time.sleep(3); sh('wait-for-device'); log('API',API,sh('install','new.apk',t=180).strip()[-10:]); shell('settings put secure immersive_mode_confirmations confirmed'); sh('logcat','-c')
if API>=23: shell(f'pm grant {PK} android.permission.RECORD_AUDIO'); shell(f'pm grant {PK} android.permission.CAMERA')
try:
    start()
    for nm,(wm,snd) in {'normal':(None,True),'narrow':('720x1280 320',True),'small':('480x800 240',False)}.items():
        if wm and API>=19: shell('wm size '+wm.split()[0]); shell('wm density '+wm.split()[1]); time.sleep(2)
        elif wm: continue
        if wm and API<30: shell('wm size reset; wm density reset'); continue   # old emulators lose the picture after a size change
        setp('<string name="role">cam</string><boolean name="touch_lock" value="false" /><boolean name="sound" value="%s" />'%str(snd).lower()); start(); allow(); time.sleep(5)
        if API==19: [(shell('input tap 1218 367'),time.sleep(2)) for _ in range(2)]
        w,h=size(); w,h=max(w,h),min(w,h); d=int(re.findall(r'\d+',shell('wm density'))[-1])/160 if API>=19 else 2.6
        shot(nm); cnt=6+1; x=int(48*d+(w-96*d)*(cnt-1.5)/cnt); y=int(h-22*d); log(nm,w,h,d,'tap',x,y); shell(f'input tap {x} {y}'); time.sleep(3.5); shot(nm+'_big');
        if API==19: shell(f'input tap {w//2} {h//3}'); time.sleep(2); shell(f'input tap {x} {y}'); time.sleep(3); shot(nm+'_big2')
        
        if API>=28: log([t[0] for t in nodes() if t[0]])
        r=int((x-48*d)-2.5*(w-96*d)/cnt+48*d); shell(f'input tap {x} {y}'); time.sleep(1.5); shot(nm+'_closed'); shell(f'input tap {int(w*.445)} {int(h-105*d)}'); time.sleep(2.5); shot(nm+'_home'); shell(f'input tap {w//2} {h//2}'); time.sleep(1); check('stream alive',status().get('version')=='2.35')
except Exception as e:
    import traceback; log(traceback.format_exc())
log('crashes:',crash())
