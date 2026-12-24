import sys,re; 
src=open('emu/test.py').read(); src=src[:src.index("apk='app/build")]; exec(src)
def snap(): 
    sh('forward','tcp:18080','tcp:8080'); r=subprocess.run(['curl','-s','-m','6','-o','/dev/null','-w','%{http_code} %{size_download} %{time_total}','http://127.0.0.1:18080/snapshot.jpg'],capture_output=True,text=True).stdout; return r
def pid(): return re.findall(r'(?m)^\S+\s+(\d+).*'+PK,shell('ps'))
def look(tag):
    for k in range(2): log(tag,'snapshot',snap(),{k:v for k,v in status().items() if k in('version','live','sound')}); time.sleep(4)
    shot(tag); p=pid(); log('pid',p,shell('dumpsys media.camera | head -40')[:300].replace('\n',' | '))
    l=sh('logcat','-d'); open(f'{OUT}/{tag}.txt','w').write('\n'.join(x for x in l.split('\n') if (p and '('+p[0].rjust(5)+')' in x) or re.search('amera|FATAL|ANR',x))[-15000:]); sh('logcat','-c')
def go(apk,tag):
    log('=====',tag,sh('install','-r',apk,t=180).strip()[-10:]); sh('logcat','-c')
    start(); 
    if 'StartActivity' in top(): tap('Baby camera'); time.sleep(3)
    log(tag,'CRASHES',crash(),top()); shell('input keyevent 66'); look(tag+'_first'); shell('input keyevent 3'); time.sleep(5); start(); look(tag+'_back')
go('old.apk','v230'); shell('pm uninstall '+PK); go('new.apk','v231')
log('--- alarm'); cam(True); shell('am force-stop '+PK); f=f'/data/data/{PK}/shared_prefs/{PK}_preferences.xml'
x=shell('cat '+f).replace('\r',''); open('/tmp/p.xml','w').write(x.replace('</map>','<string name="watch_url">http://10.0.2.2:8090</string><boolean name="watch_listen" value="true" /></map>'))
sh('push','/tmp/p.xml','/data/local/tmp/p.xml'); shell('cat /data/local/tmp/p.xml > '+f); start('WatchActivity'); time.sleep(6); shot('w'); log('listens',S.get('listens'),shell(f'dumpsys activity services {PK} | grep -E "ServiceRecord|isForeground"').strip())
cam(False)
for n_ in range(5): time.sleep(5); log(n_,'note',alarm())
shot('w_alarm'); log([l for l in shell('dumpsys media.audio_flinger').split('\n') if '22050' in l][:3]); tap('Stop the alarm'); time.sleep(1); shot('w_stop'); log('note',alarm())
cam(True); time.sleep(9); shot('w_back'); log('note',alarm()); log('top cpu',shell('top -n 1 -m 5')); log('crashes',crash())
l=sh('logcat','-d'); p=pid(); open(f'{OUT}/end.txt','w').write('\n'.join(x for x in l.split('\n') if p and '('+p[0].rjust(5)+')' in x)[-15000:])
