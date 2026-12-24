import sys,re; sys.argv=['x','19']
src=open('emu/test.py').read(); src=src[:src.index("apk='app/build")]; exec(src)
def snap(): 
    sh('forward','tcp:18080','tcp:8080'); r=subprocess.run(['curl','-s','-m','6','-o','/dev/null','-w','%{http_code} %{size_download} %{time_total}','http://127.0.0.1:18080/snapshot.jpg'],capture_output=True,text=True).stdout; return r
def pid(): return re.findall(r'(?m)^\S+\s+(\d+).*'+PK,shell('ps'))
def look(tag):
    for k in range(4): log(tag,'snapshot',snap(),{k:v for k,v in status().items() if k in('version','live','sound')}); time.sleep(4)
    shot(tag); p=pid(); log('pid',p,shell('dumpsys media.camera | head -40')[:300].replace('\n',' | '))
    l=sh('logcat','-d'); open(f'{OUT}/{tag}.txt','w').write('\n'.join(x for x in l.split('\n') if (p and '('+p[0].rjust(5)+')' in x) or re.search('amera|FATAL|ANR',x))[-15000:]); sh('logcat','-c')
def go(apk,tag):
    log('=====',tag,sh('install','-r',apk,t=180).strip()[-10:]); sh('logcat','-c')
    start(); 
    if 'StartActivity' in top(): tap('Baby camera'); time.sleep(3)
    look(tag+'_first'); shell('input keyevent 3'); time.sleep(5); start(); look(tag+'_back')
go('old.apk','v230'); shell('pm uninstall '+PK); go('app/build/outputs/apk/debug/app-debug.apk','v231')
log('--- alarm'); cam(True); shell('am force-stop '+PK); f=f'/data/data/{PK}/shared_prefs/{PK}_preferences.xml'
x=shell('cat '+f).replace('\r',''); open('/tmp/p.xml','w').write(x.replace('</map>','<string name="watch_url">http://10.0.2.2:8090</string><boolean name="watch_listen" value="true" /></map>'))
sh('push','/tmp/p.xml','/data/local/tmp/p.xml'); shell('cat /data/local/tmp/p.xml > '+f); start('WatchActivity'); time.sleep(6); shot('w'); log('listens',S.get('listens'),shell(f'dumpsys activity services {PK} | grep -E "ServiceRecord|isForeground"').strip())
shell('input keyevent 26'); time.sleep(2); cam(False); time.sleep(24); log('note',alarm(),'flinger',[l for l in shell('dumpsys media.audio_flinger').split('\n') if re.search(r'22050',l)][:3]); shell('input keyevent 26'); shell('input keyevent 82'); time.sleep(2); shot('w_alarm')
cam(True); time.sleep(9); shot('w_back'); log('note',alarm()); log('crashes',crash())
