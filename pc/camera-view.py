#!/usr/bin/env python3
# Camera Stream - Viewer (baby monitor) for PC: Windows, Linux, Mac.
# One file, Python standard library only. GPL-3.0.
# Written together with Claude (Anthropic) for Dirk Lubeerth Dijkman.
#
# It finds Camera Stream phones on your Wi-Fi (SSDP), shows the live picture,
# and - unlike a plain browser tab - lets you LISTEN, TALK back, get a CRY ALERT
# and a camera-gone ALARM, and play a LULLABY. It serves a small page on
# 127.0.0.1 (a secure origin, so the browser allows the microphone) and proxies
# the camera's own endpoints, so there is nothing to install on the phone and no
# cloud. Talk/alarm/lullaby use the camera endpoints documented in
# app/.../MjpegSocket.java (/stream, /audio.wav, /status, POST /talk, POST /lullaby).

import http.server, socketserver, socket, ssl, sys, os, threading, time, json, secrets, subprocess, urllib.request, urllib.parse, re, webbrowser

VERSION = '1.5'
PORT = 8820
TOKEN = secrets.token_hex(8)
SONGS = ["Brahms' Lullaby", "Slaap kindje slaap", "Twinkle, twinkle, little star",
         "Frere Jacques (Vader Jacob)", "Silent night", "The moon has risen",
         "Sleep, my little prince", "The little sandman", "Eia popeia", "Ik ga slapen, ik ben moe"]

# ---- only talk to private / Tailscale addresses (no SSRF to the internet) ----
def ok_host(host):
    h = host.split(':')[0]
    m = re.match(r'^(\d+)\.(\d+)\.(\d+)\.(\d+)$', h)
    if not m:
        return False
    a, b, c, d = [int(x) for x in m.groups()]
    if a == 10 or a == 127:
        return True
    if a == 192 and b == 168:
        return True
    if a == 172 and 16 <= b <= 31:
        return True
    if a == 100 and 64 <= b <= 127:   # Tailscale CGNAT 100.64.0.0/10
        return True
    if a == 169 and b == 254:         # link-local
        return True
    return False

def host_with_port(host):
    return host if ':' in host else host + ':8080'

# ---- SSDP: find Camera Stream phones ----
SSDP_ST = 'urn:arkconcepts-com:service:camera-mjpeg:1'
def ssdp_find(timeout=2.5):
    found = {}
    msg = ('M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n'
           'MAN: "ssdp:discover"\r\nMX: 1\r\nST: %s\r\n\r\n' % SSDP_ST).encode()
    socks = []
    addrs = set(['0.0.0.0'])
    try:
        for info in socket.getaddrinfo(socket.gethostname(), None):
            if info[0] == socket.AF_INET:
                addrs.add(info[4][0])
    except Exception:
        pass
    for addr in addrs:
        try:
            s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
            s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            s.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_TTL, 2)
            try:
                s.bind((addr, 0))
            except Exception:
                pass
            s.settimeout(0.4)
            s.sendto(msg, ('239.255.255.250', 1900))
            s.sendto(msg.replace(SSDP_ST.encode(), b'ssdp:all'), ('239.255.255.250', 1900))
            socks.append(s)
        except Exception:
            pass
    end = time.time() + timeout
    while time.time() < end:
        for s in socks:
            try:
                data, src = s.recvfrom(2048)
            except Exception:
                continue
            text = data.decode('utf-8', 'replace')
            m = re.search(r'X-Stream-Location:\s*http://([^/\s]+)/stream', text, re.I)
            if m:
                hp = m.group(1)
                found[hp] = {'host': hp}
    for s in socks:
        try:
            s.close()
        except Exception:
            pass
    out = []
    for hp in found:
        name = ''
        try:
            with urllib.request.urlopen('http://%s/status' % host_with_port(hp), timeout=1.5) as r:
                j = json.loads(r.read().decode('utf-8', 'replace'))
                name = j.get('camera') or j.get('name') or ''
        except Exception:
            pass
        out.append({'host': hp, 'name': name})
    out.sort(key=lambda x: x['host'])
    return out

PAGE = r"""<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Camera Stream - Viewer</title>
<style>
:root{--bg:#0f141c;--card:#182230;--ink:#e8eef7;--mut:#93a4bd;--line:#2a384d;--green:#3ddc84;--red:#ff6b6b;--amber:#f5a524}
*{box-sizing:border-box;font-family:system-ui,Segoe UI,Roboto,Arial,sans-serif}
body{margin:0;background:var(--bg);color:var(--ink)}
header{display:flex;align-items:center;gap:12px;padding:12px 16px;border-bottom:1px solid var(--line)}
header b{font-size:19px}header .v{color:var(--mut);font-size:12px}
.wrap{display:flex;gap:16px;padding:16px;flex-wrap:wrap;align-items:flex-start}
.side{flex:1 1 230px;min-width:220px;max-width:320px}
.main{flex:3 1 460px;min-width:300px}
.card{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:12px;margin-bottom:12px}
button{font:inherit;cursor:pointer;border:1px solid var(--line);background:#223047;color:var(--ink);border-radius:10px;padding:9px 13px}
button:hover{border-color:var(--mut)}
button.g{background:var(--green);color:#07210f;border-color:var(--green);font-weight:700}
button.r{background:var(--red);color:#2a0b0b;border-color:var(--red);font-weight:700}
button.wide{width:100%}
input,select{font:inherit;background:#0e1520;color:var(--ink);border:1px solid var(--line);border-radius:9px;padding:8px}
.camitem{display:flex;align-items:center;gap:8px;width:100%;text-align:left;margin:5px 0}
.camitem.on{border-color:var(--green)}
.dot{width:9px;height:9px;border-radius:50%;background:var(--mut);flex:none}
.dot.live{background:var(--green)}
#pic{width:100%;border-radius:12px;background:#000;display:block;aspect-ratio:4/3;object-fit:contain}
.row{display:flex;gap:8px;flex-wrap:wrap;align-items:center;margin-top:10px}
.meter{height:12px;border-radius:7px;background:#0e1520;overflow:hidden;flex:1;min-width:90px}
.meter>i{display:block;height:100%;width:0;background:var(--green);transition:width .15s}
.hint{color:var(--mut);font-size:13px}
.lbl{color:var(--mut);font-size:12px;text-transform:uppercase;letter-spacing:.3px;margin:0 0 6px}
.big{font-size:17px;font-weight:700}
.warn{color:var(--amber);font-weight:600}
.pw{position:relative}
#fltBtn{position:absolute;right:10px;bottom:10px;z-index:2;width:42px;height:42px;padding:0;border-radius:50%;font-size:19px;line-height:1;background:rgba(15,20,28,.68);border-color:rgba(255,255,255,.22)}
#fltBtn:hover{background:rgba(15,20,28,.9);border-color:var(--amber)}
.ph{aspect-ratio:4/3;display:flex;align-items:center;justify-content:center;background:#000;border-radius:12px;color:var(--mut);cursor:pointer;text-align:center;padding:20px}
.alarm{animation:fl .6s steps(1) infinite}@keyframes fl{50%{background:#5a1111}}
/* in-page dropdowns: native select popups froze clicks in Linux Chrome --app windows */
.dd{position:relative;display:inline-block}
.dd>button{display:flex;align-items:center;gap:8px;background:#0e1520;border-radius:9px;padding:8px 10px;white-space:nowrap}
.dd>button::after{content:"\25BE";color:var(--mut)}
.dd-l{position:absolute;z-index:50;left:0;top:calc(100% + 4px);min-width:100%;max-height:280px;overflow:auto;background:var(--card);border:1px solid var(--line);border-radius:10px;box-shadow:0 8px 24px rgba(0,0,0,.5);padding:4px}
.dd-l div{padding:8px 12px;border-radius:7px;cursor:pointer;white-space:nowrap}
.dd-l div:hover{background:#223047}.dd-l div.on{color:var(--green);font-weight:700}
</style></head><body>
<header><b>&#x1F4F7; Camera Stream</b><span class="v">Viewer __V__</span><span style="flex:1"></span>
<button onclick="find()" id="findBtn">&#x1F50D; Find cameras</button></header>
<div class="wrap">
  <div class="side">
    <div class="card">
      <p class="lbl">Cameras</p>
      <div id="list"><p class="hint">Tap &#x201C;Find cameras&#x201D; or add an address below.</p></div>
      <div class="row" style="margin-top:10px">
        <input id="addr" placeholder="10.10.100.118" style="flex:1;min-width:120px">
        <button onclick="addManual()">Add</button>
      </div>
    </div>
  </div>
  <div class="main">
    <div class="card" id="view" style="display:none">
      <div style="display:flex;align-items:center;gap:10px"><span class="big" id="camName">Camera</span><span class="dot" id="camDot"></span><span class="hint" id="camVia"></span></div>
      <div class="pw"><img id="pic" alt="live"><button id="fltBtn" onclick="floatPic()" title="Float: the live picture in a small window that stays on top">&#x29C9;</button></div>
      <div class="row">
        <button id="lsn" onclick="toggleListen()">&#x1F50A; Listen</button>
        <div class="meter"><i id="lvl"></i></div>
      </div>
      <div class="row">
        <button id="talk">&#x1F3A4; Hold to talk</button>
        <span class="hint" id="talkHint"></span>
      </div>
      <div class="row">
        <span class="hint">&#x1F6CF; Cry alert</span>
        <select id="cry"><option value="0">Off</option><option value="40">Low (40)</option><option value="55">Medium (55)</option><option value="70">High (70)</option></select>
        <button id="alarmBtn" onclick="toggleGone()">&#x1F6A8; Camera-gone alarm: off</button>
      </div>
      <div class="card" style="margin:10px 0 0;background:#0e1520">
        <p class="lbl">&#x1F3B5; Lullaby (plays on the camera phone)</p>
        <div class="row">
          <select id="song"><option value="-1">&#x1F3B2; All songs</option>__SONGS__</select>
          <select id="min"><option value="15">15 min</option><option value="30" selected>30 min</option><option value="60">60 min</option></select>
        </div>
        <div class="row">
          <span class="hint">Volume</span><input type="range" id="loud" min="1" max="100" value="60" style="flex:1">
          <select id="snd"><option value="0">Soft organ</option><option value="1">Music box</option><option value="2">Flute</option><option value="3">Humming</option><option value="4">Harp</option><option value="5">Soft strings</option></select>
        </div>
        <div class="row">
          <button class="g" onclick="lullaby(false)">&#x25B6; Play</button>
          <button class="r" onclick="lullaby(true)">&#x23F9; Stop</button>
          <span class="hint" id="lullState"></span>
        </div>
      </div>
      <div class="row"><button onclick="snap()">&#x1F4F8; Snapshot</button><span class="hint" id="statusLine"></span></div>
    </div>
    <div class="card" id="empty"><p class="hint">Pick a camera on the left to watch and listen.</p></div>
  </div>
</div>
<script>
var T="__T__", cam=null, saved=[];
function enc(s){return encodeURIComponent(s)}
function api(p){return p+(p.indexOf('?')<0?'?':'&')+'t='+T}
try{saved=JSON.parse(localStorage.getItem('cv_saved')||'[]')}catch(e){saved=[]}
function remember(h,n){if(!saved.some(function(x){return x.host===h}))saved.push({host:h,name:n||''});try{localStorage.setItem('cv_saved',JSON.stringify(saved))}catch(e){}}
function drawList(found){
  var all={}, order=[];
  saved.forEach(function(x){all[x.host]={host:x.host,name:x.name,saved:true};order.push(x.host)});
  (found||[]).forEach(function(x){if(!all[x.host]){all[x.host]={host:x.host,name:x.name};order.push(x.host)}else if(x.name)all[x.host].name=x.name;all[x.host].live=true});
  var L=document.getElementById('list');
  if(!order.length){L.innerHTML='<p class="hint">None yet. Tap Find, or add an address.</p>';return}
  L.innerHTML=order.map(function(h){var c=all[h];return '<button class="camitem'+(h===cam?' on':'')+'" onclick="pick(\''+h+'\')"><span class="dot'+(c.live?' live':'')+'"></span><span style="flex:1">'+(c.name||h)+'<br><span class="hint">'+h+'</span></span></button>'}).join('');
}
function find(){var b=document.getElementById('findBtn');b.textContent='Searching...';fetch(api('/api/find')).then(function(r){return r.json()}).then(function(j){drawList(j);b.textContent='\uD83D\uDD0D Find cameras'}).catch(function(){b.textContent='\uD83D\uDD0D Find cameras'})}
function addManual(){var a=document.getElementById('addr').value.trim();if(!a)return;remember(a,'');document.getElementById('addr').value='';drawList();pick(a)}
function pick(h){cam=h;remember(h,'');document.getElementById('empty').style.display='none';document.getElementById('view').style.display='';PIC.src=api('/api/stream?cam='+enc(h))+'&r='+Date.now();document.getElementById('camName').textContent=h;fltName();drawList();stopListen();goneReset();startStatus()}

/* ---- status poll: Wi-Fi/via, sound level, cry alert, camera-gone alarm ---- */
var statusTimer=null, levels=[], cryMiss=0, goneAt=0, goneOn=false, crying=false, lastSound=true;
function startStatus(){if(statusTimer)clearInterval(statusTimer);levels=[];poll();statusTimer=setInterval(poll,1000)}
function poll(){if(!cam)return;fetch(api('/api/status?cam='+enc(cam)),{cache:'no-store'}).then(function(r){return r.json()}).then(function(j){
  goneAt=Date.now();
  document.getElementById('camDot').className='dot'+(j.live?' live':'');
  var via=j.via?(' \u00B7 '+j.via):'';var wn=(j.wifi&&j.wifi.name)?(' \u00B7 \uD83D\uDCF6 '+j.wifi.name):'';
  document.getElementById('camVia').textContent=(j.camera||'')+via+wn;
  if(j.camera){document.getElementById('camName').textContent=j.camera;fltName()}
  var lv=+j.level||0;document.getElementById('lvl').style.width=Math.min(100,lv)+'%';
  document.getElementById('lvl').style.background=lv>=70?'#ff6b6b':lv>=40?'#f5a524':'#3ddc84';fltLvl(lv,document.getElementById('lvl').style.background);
  lastSound=!!j.sound;
  var tk=document.getElementById('talk');tk.disabled=!j.talk;fltTalk();document.getElementById('talkHint').textContent=j.talk?(j.talking?'someone is talking':''):'talk is off on the camera';
  var ll=j.lullaby||{};document.getElementById('lullState').textContent=ll.on?('playing: '+(ll.song||'')+' \u00B7 '+Math.ceil((ll.left||0)/60)+' min left'+(ll.mute?' (phone muted!)':'')):'';
  document.getElementById('statusLine').textContent=(j.listeners!=null?(j.listeners+' listening'):'')+(j.clients!=null?(' \u00B7 '+j.clients+' watching'):'');
  /* cry alert: 4 of the last 8 seconds at or above the level */
  var th=+document.getElementById('cry').value||0;
  levels.push(lv);if(levels.length>8)levels.shift();
  if(th>0){
    if(!j.sound){cryAlarm(true,'Sound is OFF on the camera - cry alert cannot hear');return}
    var loud=levels.filter(function(x){return x>=th}).length;
    if(loud>=4){cryAlarm(true,'\uD83D\uDD14 Loud! (cry alert)')}
    else if(levels.filter(function(x){return x>=th}).length===0){cryAlarm(false,'')}
  } else cryAlarm(false,'');
}).catch(function(){
  if(goneAt && Date.now()-goneAt>15000 && (goneOn||+document.getElementById('cry').value>0)) goneAlarm();
});}

/* ---- alarm sounds (Web Audio beeps) ---- */
var AC=window.AudioContext||window.webkitAudioContext, actx=null, beeping=false, beepTimer=null;
function ac(){if(!actx)actx=new AC();if(actx.resume)actx.resume();return actx}
function beep(freqs){var c=ac(),t=c.currentTime;freqs.forEach(function(f,i){var o=c.createOscillator(),g=c.createGain();o.frequency.value=f;o.connect(g);g.connect(c.destination);g.gain.setValueAtTime(0.0001,t+i*0.22);g.gain.exponentialRampToValueAtTime(0.5,t+i*0.22+0.02);g.gain.exponentialRampToValueAtTime(0.0001,t+i*0.22+0.2);o.start(t+i*0.22);o.stop(t+i*0.22+0.22)})}
function startBeep(freqs){if(beeping)return;beeping=true;beep(freqs);beepTimer=setInterval(function(){beep(freqs)},1400)}
function stopBeep(){beeping=false;if(beepTimer)clearInterval(beepTimer);beepTimer=null}
function banner(on,txt){var v=document.getElementById('view');if(on){v.classList.add('alarm');document.getElementById('statusLine').innerHTML='<span class="warn">'+txt+'</span>'}else{v.classList.remove('alarm')}fltAlarm(on)}
function cryAlarm(on,txt){if(on){if(!crying){crying=true;startBeep([784,988,1175]);banner(true,txt)}}else{if(crying){crying=false;stopBeep();banner(false,'')}}}
function goneReset(){goneOn=false;goneAt=Date.now()}
function toggleGone(){goneOn=!goneOn;document.getElementById('alarmBtn').textContent='\uD83D\uDEA8 Camera-gone alarm: '+(goneOn?'on':'off');if(!goneOn&&!crying)stopBeep()}
function goneAlarm(){if(!crying){startBeep([1047,1047]);banner(true,'\uD83D\uDEA8 Camera is gone (no answer for 15 s)')}}

/* ---- Listen: Web Audio from the camera's endless WAV (via our proxy) ---- */
var on=false,ctx=null,rd=null,nt=0;
function showL(){var b=document.getElementById('lsn');b.textContent=on?'\u23F9 Stop listening':'\uD83D\uDD0A Listen';b.className=on?'r':'';fltSync()}
function stopListen(){on=false;try{if(rd)rd.cancel()}catch(e){}rd=null;try{if(ctx)ctx.close()}catch(e){}ctx=null;showL()}
function toggleListen(){if(on)stopListen();else startListen()}
function startListen(){if(!cam)return;on=true;showL();ctx=new AC();if(ctx.resume)ctx.resume();nt=0;
  fetch(api('/api/audio?cam='+enc(cam))+'&x='+Date.now(),{cache:'no-store'}).then(function(r){rd=r.body.getReader();var h=new Uint8Array(0),rate=16000,left=null,hd=true;
  function pump(){return rd.read().then(function(x){if(!on)return;if(x.done){setTimeout(function(){if(on){stopListen();startListen()}},1500);return}
    var d=x.value;if(hd){var t=new Uint8Array(h.length+d.length);t.set(h);t.set(d,h.length);h=t;if(h.length<44)return pump();rate=h[24]|h[25]<<8|h[26]<<16|h[27]<<24;d=h.subarray(44);hd=false}
    if(left){var u=new Uint8Array(left.length+d.length);u.set(left);u.set(d,left.length);d=u;left=null}
    if(d.length&1){left=new Uint8Array(d.subarray(d.length-1));d=d.subarray(0,d.length-1)}
    var n=d.length>>1,now=ctx.currentTime;if(n&&nt<=now+1){var buf=ctx.createBuffer(1,n,rate),f=buf.getChannelData(0),v=new DataView(d.buffer,d.byteOffset,d.length);for(var i=0;i<n;i++)f[i]=v.getInt16(2*i,true)/32768;if(nt<now+0.05)nt=now+0.25;var sn=ctx.createBufferSource();sn.buffer=buf;sn.connect(ctx.destination);sn.start(nt);nt+=buf.duration}
    return pump()})}
  return pump()}).catch(function(){if(on)setTimeout(function(){if(on){stopListen();startListen()}},1500)})}

/* ---- Talk back: mic -> 16 kHz Int16 -> streamed POST to the camera /talk ---- */
var talking=false,tStream=null,tAC=null,tCtrl=null,tSP=null;
function talkStop(){talking=false;try{if(tCtrl)tCtrl.close()}catch(e){}tCtrl=null;try{if(tSP)tSP.disconnect()}catch(e){}try{if(tStream)tStream.getTracks().forEach(function(t){t.stop()})}catch(e){}try{if(tAC)tAC.close()}catch(e){}tAC=null;document.getElementById('talk').classList.remove('r');fltTalk()}
function talkStart(){if(talking||!cam)return;navigator.mediaDevices.getUserMedia({audio:{channelCount:1,echoCancellation:true,noiseSuppression:true}}).then(function(st){
  talking=true;tStream=st;document.getElementById('talk').classList.add('r');fltTalk();
  tAC=new AC();var src=tAC.createMediaStreamSource(st);tSP=tAC.createScriptProcessor(2048,1,1);
  var inRate=tAC.sampleRate,outRate=16000,ratio=inRate/outRate;
  var body=new ReadableStream({start:function(c){tCtrl=c}});
  tSP.onaudioprocess=function(e){if(!talking||!tCtrl)return;var f=e.inputBuffer.getChannelData(0),n=Math.floor(f.length/ratio),o=new Int16Array(n);for(var i=0;i<n;i++){var s=f[Math.floor(i*ratio)];s=s<-1?-1:s>1?1:s;o[i]=s<0?s*32768:s*32767}try{tCtrl.enqueue(new Uint8Array(o.buffer))}catch(_){}};
  var g=tAC.createGain();g.gain.value=0;src.connect(tSP);tSP.connect(g);g.connect(tAC.destination);
  fetch(api('/api/talk?cam='+enc(cam)),{method:'POST',headers:{'X-Rate':'16000'},body:body,duplex:'half'}).then(function(r){if(!r.ok)r.text().then(function(t){document.getElementById('talkHint').textContent=t||'talk refused'})}).catch(function(){});
}).catch(function(){document.getElementById('talkHint').textContent='no microphone / permission denied'})}
(function(){var b=document.getElementById('talk');
  b.addEventListener('mousedown',talkStart);b.addEventListener('mouseup',talkStop);b.addEventListener('mouseleave',talkStop);
  b.addEventListener('touchstart',function(e){e.preventDefault();talkStart()});b.addEventListener('touchend',function(e){e.preventDefault();talkStop()});
})();

/* ---- Lullaby ---- */
function lullaby(stop){if(!cam)return;var q=stop?'stop=1':('song='+document.getElementById('song').value+'&min='+document.getElementById('min').value+'&loud='+document.getElementById('loud').value+'&sound='+document.getElementById('snd').value);
  fetch(api('/api/lullaby?cam='+enc(cam))+'&'+q,{method:'POST'}).then(function(r){if(!r.ok)r.text().then(function(t){document.getElementById('lullState').textContent=t})}).catch(function(){})}
document.getElementById('loud').addEventListener('change',function(){if(!cam)return;fetch(api('/api/lullaby?cam='+enc(cam))+'&loud='+this.value,{method:'POST'}).catch(function(){})});

function snap(){if(cam)window.open(api('/api/snapshot?cam='+enc(cam)),'_blank')}

/* ---- Float: the live picture in its own small always-on-top window (Document Picture-in-Picture, Chrome/Edge 116+;
   else a video Picture-in-Picture drawn from the picture). The <img> itself moves there and comes back. ---- */
var PIC=document.getElementById('pic'), fw=null, fv=null, ftm=null;
var FCSS='*{box-sizing:border-box;font-family:system-ui,Segoe UI,Roboto,Arial,sans-serif}'+
 'body{margin:0;background:#000;color:#e8eef7;height:100vh;overflow:hidden}'+
 '#fp,#fp img{position:fixed;inset:0;width:100%;height:100%;object-fit:contain;display:block}'+
 '#ft,#fb{position:fixed;left:0;right:0;display:flex;align-items:center;gap:8px;padding:6px 8px;background:rgba(15,20,28,.72);opacity:0;transition:opacity .2s;z-index:2}'+
 '#ft{top:0;font-size:13px}#fb{bottom:6px}body:hover #ft,body:hover #fb{opacity:1}'+
 'button{font:inherit;font-size:15px;cursor:pointer;border:1px solid #2a384d;background:#223047;color:#e8eef7;border-radius:9px;padding:5px 10px}'+
 'button.r{background:#ff6b6b;color:#2a0b0b;border-color:#ff6b6b}button:disabled{opacity:.4;cursor:default}'+
 '#flb{position:fixed;left:0;right:0;bottom:0;height:5px;background:rgba(14,21,32,.8);z-index:3}#fl{display:block;height:100%;width:0;background:#3ddc84;transition:width .15s}'+
 'body.alarm::after{content:"";position:fixed;inset:0;border:7px solid #ff6b6b;z-index:4;pointer-events:none;animation:fa .6s steps(1) infinite}@keyframes fa{50%{border-color:transparent}}';
function fltBtn(){var b=document.getElementById('fltBtn');if(!b)return;var f=fw||fv;b.textContent=f?'\u2922':'\u29C9';b.title=f?'Back in the viewer':'Float: the live picture in a small window that stays on top'}
function fltName(){if(!fw)return;var t=document.getElementById('camName').textContent;fw.document.getElementById('fn').textContent=t;fw.document.title=t}
function fltLvl(lv,c){if(!fw)return;var i=fw.document.getElementById('fl');i.style.width=Math.min(100,lv)+'%';i.style.background=c}
function fltSync(){if(!fw)return;var b=fw.document.getElementById('fs');b.textContent=on?'\u23F9 Stop':'\uD83D\uDD0A Listen';b.className=on?'r':''}
function fltTalk(){if(!fw)return;var k=fw.document.getElementById('fk'),t=document.getElementById('talk');k.disabled=t.disabled;k.className=talking?'r':'';k.title=t.disabled?'Talk is off on the camera':'Hold to talk'}
function fltAlarm(x){if(fw)fw.document.body.classList.toggle('alarm',!!x)}
function fltHome(){var p=document.getElementById('picPh');if(p){p.parentNode.insertBefore(PIC,p);p.remove()}}
function fltBack(){if(fw){var w=fw;fw=null;fltHome();try{w.close()}catch(e){}}fltVidStop();fltBtn()}
function floatPic(){
  if(fw||fv){fltBack();return}
  if(!cam)return;
  if(!window.documentPictureInPicture){fltVid();return}
  documentPictureInPicture.requestWindow({width:480,height:390}).then(function(w){
    fw=w;var d=w.document;
    var st=d.createElement('style');st.textContent=FCSS;d.head.appendChild(st);
    d.body.innerHTML='<div id="fp"></div><div id="ft"><span id="fn"></span><span style="flex:1"></span><button id="fx" title="Back in the viewer">\u2922</button></div>'+
      '<div id="fb"><button id="fs"></button><button id="fk" title="Hold to talk">\uD83C\uDFA4 Hold to talk</button><span style="flex:1"></span></div><div id="flb"><i id="fl"></i></div>';
    var ph=document.createElement('div');ph.id='picPh';ph.className='ph';ph.textContent='\u29C9 The picture floats in its own window. Click here to bring it back.';ph.onclick=fltBack;
    PIC.parentNode.insertBefore(ph,PIC);d.getElementById('fp').appendChild(PIC);
    d.getElementById('fs').onclick=toggleListen;
    var k=d.getElementById('fk');
    k.addEventListener('mousedown',talkStart);k.addEventListener('mouseup',talkStop);k.addEventListener('mouseleave',talkStop);
    k.addEventListener('touchstart',function(e){e.preventDefault();talkStart()});k.addEventListener('touchend',function(e){e.preventDefault();talkStop()});
    fltTalk();d.getElementById('fx').onclick=fltBack;
    fltName();fltSync();fltAlarm(document.getElementById('view').classList.contains('alarm'));fltBtn();
    w.addEventListener('pagehide',function(){if(fw===w){fw=null;fltHome();fltBtn()}});
  }).catch(function(){fltVid()});
}
function fltVid(){
  var v=document.createElement('video');
  if(!v.requestPictureInPicture||!document.pictureInPictureEnabled){document.getElementById('statusLine').textContent='Float needs Chrome or Edge';return}
  var c=document.createElement('canvas');c.width=640;c.height=480;var g=c.getContext('2d');
  function draw(){try{if(PIC.naturalWidth){if(c.width!==PIC.naturalWidth){c.width=PIC.naturalWidth;c.height=PIC.naturalHeight}g.drawImage(PIC,0,0,c.width,c.height)}}catch(e){}}
  draw();ftm=setInterval(draw,100);v.muted=true;v.srcObject=c.captureStream(10);fv=v;
  v.addEventListener('leavepictureinpicture',function(){fltVidStop();fltBtn()});
  v.play().then(function(){return v.requestPictureInPicture()}).then(fltBtn).catch(function(){fltVidStop();fltBtn()});
}
function fltVidStop(){if(ftm)clearInterval(ftm);ftm=null;if(fv){var v=fv;fv=null;try{if(document.pictureInPictureElement===v)document.exitPictureInPicture()}catch(e){}}}

/* ---- in-page dropdowns (the hidden selects keep .value, so the rest of the code is unchanged) ---- */
var ddOpen=null;
function ddClose(){if(ddOpen){ddOpen.remove();ddOpen=null}}
function ddText(sel){var o=sel.options[sel.selectedIndex];return o?o.text:''}
function ddMake(sel){
  var w=document.createElement('span');w.className='dd';var b=document.createElement('button');b.type='button';
  b.textContent=ddText(sel);sel.parentNode.insertBefore(w,sel);w.appendChild(b);w.appendChild(sel);sel.style.display='none';
  sel.addEventListener('change',function(){b.textContent=ddText(sel)});
  b.addEventListener('click',function(e){e.stopPropagation();var was=ddOpen&&ddOpen.parentNode===w;ddClose();if(was)return;
    var l=document.createElement('div');l.className='dd-l';
    Array.prototype.forEach.call(sel.options,function(o){var d=document.createElement('div');d.textContent=o.text;if(o.selected)d.className='on';
      d.addEventListener('click',function(ev){ev.stopPropagation();sel.value=o.value;sel.dispatchEvent(new Event('change'));ddClose()});l.appendChild(d)});
    w.appendChild(l);ddOpen=l;var on=l.querySelector('.on');if(on)on.scrollIntoView({block:'nearest'})});
}
document.addEventListener('click',ddClose);
document.addEventListener('keydown',function(e){if(e.key==='Escape')ddClose()});
Array.prototype.forEach.call(document.querySelectorAll('select'),ddMake);

drawList();find();
</script></body></html>"""

def page():
    rows = ''.join('<option value="%d">%s</option>' % (i, n) for i, n in enumerate(SONGS))
    return PAGE.replace('__V__', VERSION).replace('__T__', TOKEN).replace('__SONGS__', rows).replace('__SONGS__', rows)


class H(http.server.BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, *a):
        pass

    def _tok(self, qs):
        return qs.get('t', [''])[0] == TOKEN

    def _cam(self, qs):
        c = qs.get('cam', [''])[0]
        c = host_with_port(c)
        return c if ok_host(c) else None

    def do_GET(self):
        u = urllib.parse.urlparse(self.path)
        qs = urllib.parse.parse_qs(u.query)
        if u.path == '/':
            b = page().encode('utf-8')
            self.send_response(200)
            self.send_header('Content-Type', 'text/html; charset=utf-8')
            self.send_header('Content-Length', str(len(b)))
            self.send_header('Connection', 'close')
            self.end_headers()
            self.wfile.write(b)
            return
        if not u.path.startswith('/api/') or not self._tok(qs):
            self.send_error(403)
            return
        if u.path == '/api/find':
            b = json.dumps(ssdp_find()).encode()
            self.send_response(200)
            self.send_header('Content-Type', 'application/json')
            self.send_header('Content-Length', str(len(b)))
            self.send_header('Connection', 'close')
            self.end_headers()
            self.wfile.write(b)
            return
        cam = self._cam(qs)
        if not cam:
            self.send_error(400)
            return
        if u.path == '/api/status':
            self._proxy_small('http://%s/status' % cam, 'application/json')
        elif u.path == '/api/snapshot':
            self._proxy_small('http://%s/snapshot.jpg' % cam, 'image/jpeg', dl='snapshot.jpg')
        elif u.path == '/api/stream':
            self._proxy_stream('http://%s/stream' % cam)
        elif u.path == '/api/audio':
            self._proxy_stream('http://%s/audio.wav' % cam)
        else:
            self.send_error(404)

    def do_POST(self):
        u = urllib.parse.urlparse(self.path)
        qs = urllib.parse.parse_qs(u.query)
        if not self._tok(qs):
            self.send_error(403)
            return
        cam = self._cam(qs)
        if not cam:
            self.send_error(400)
            return
        if u.path == '/api/talk':
            self._talk(cam)
        elif u.path == '/api/lullaby':
            q = '&'.join('%s=%s' % (k, qs[k][0]) for k in qs if k not in ('t', 'cam'))
            self._post_small('http://%s/lullaby?%s' % (cam, q))
        else:
            self.send_error(404)

    # ---- small proxies ----
    def _proxy_small(self, url, ctype, dl=None):
        try:
            with urllib.request.urlopen(url, timeout=4) as r:
                data = r.read()
            self.send_response(200)
            self.send_header('Content-Type', ctype)
            if dl:
                self.send_header('Content-Disposition', 'attachment; filename="%s"' % dl)
            self.send_header('Content-Length', str(len(data)))
            self.send_header('Cache-Control', 'no-store')
            self.send_header('Connection', 'close')
            self.end_headers()
            self.wfile.write(data)
        except Exception as e:
            self.send_error(502, str(e))

    def _post_small(self, url):
        try:
            length = int(self.headers.get('Content-Length', '0') or '0')
            body = self.rfile.read(length) if length else b''
            req = urllib.request.Request(url, data=body, method='POST')
            try:
                with urllib.request.urlopen(req, timeout=6) as r:
                    data = r.read()
                    code = r.status
            except urllib.error.HTTPError as he:
                data = he.read()
                code = he.code
            self.send_response(code)
            self.send_header('Content-Type', 'application/json' if code == 200 else 'text/plain; charset=utf-8')
            self.send_header('Content-Length', str(len(data)))
            self.send_header('Connection', 'close')
            self.end_headers()
            self.wfile.write(data)
        except Exception as e:
            self.send_error(502, str(e))

    def _proxy_stream(self, url):
        try:
            r = urllib.request.urlopen(url, timeout=6)
        except Exception as e:
            self.send_error(502, str(e))
            return
        ct = r.headers.get('Content-Type', 'application/octet-stream')
        self.send_response(200)
        self.send_header('Content-Type', ct)
        self.send_header('Cache-Control', 'no-store')
        self.send_header('Connection', 'close')
        self.end_headers()
        try:
            while True:
                chunk = r.read(4096)
                if not chunk:
                    break
                self.wfile.write(chunk)
        except Exception:
            pass
        finally:
            try:
                r.close()
            except Exception:
                pass

    # ---- talk: read the browser's chunked PCM and stream it to the camera /talk ----
    def _talk(self, cam):
        rate = self.headers.get('X-Rate', '16000')
        host, _, port = cam.partition(':')
        port = int(port or 8080)
        cs = None
        try:
            cs = socket.create_connection((host, port), timeout=6)
            cs.sendall(('POST /talk HTTP/1.0\r\nHost: %s\r\nX-Rate: %s\r\nConnection: close\r\n\r\n' % (cam, rate)).encode())
            chunked = 'chunked' in (self.headers.get('Transfer-Encoding', '') or '').lower()
            if chunked:
                self._pump_chunked(cs)
            else:
                length = int(self.headers.get('Content-Length', '0') or '0')
                remaining = length
                while remaining > 0:
                    b = self.rfile.read(min(4096, remaining))
                    if not b:
                        break
                    cs.sendall(b)
                    remaining -= len(b)
            try:
                cs.shutdown(socket.SHUT_WR)
            except Exception:
                pass
            # read the camera's reply (200 or 409 + reason)
            resp = b''
            cs.settimeout(6)
            try:
                while len(resp) < 4096:
                    d = cs.recv(1024)
                    if not d:
                        break
                    resp += d
            except Exception:
                pass
            code = 200
            reason = b''
            if resp.startswith(b'HTTP/'):
                try:
                    code = int(resp.split(b' ', 2)[1])
                except Exception:
                    pass
                i = resp.find(b'\r\n\r\n')
                if i >= 0:
                    reason = resp[i + 4:]
            self.send_response(code if code in (200, 409) else 502)
            self.send_header('Content-Type', 'text/plain; charset=utf-8')
            self.send_header('Content-Length', str(len(reason)))
            self.send_header('Connection', 'close')
            self.end_headers()
            self.wfile.write(reason)
        except Exception as e:
            try:
                self.send_error(502, str(e))
            except Exception:
                pass
        finally:
            if cs:
                try:
                    cs.close()
                except Exception:
                    pass

    def _pump_chunked(self, cs):
        rf = self.rfile
        while True:
            line = rf.readline(64)
            if not line:
                break
            line = line.strip()
            if not line:
                continue
            try:
                n = int(line.split(b';')[0], 16)
            except Exception:
                break
            if n == 0:
                break
            got = 0
            while got < n:
                b = rf.read(min(4096, n - got))
                if not b:
                    return
                cs.sendall(b)
                got += len(b)
            rf.read(2)  # trailing CRLF


class Server(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True


def open_browser(url):
    for cmd in (['google-chrome'], ['chromium'], ['chromium-browser'], ['microsoft-edge'], ['brave-browser']):
        try:
            subprocess.Popen(cmd + ['--app=' + url], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
            return
        except Exception:
            continue
    if sys.platform == 'darwin':
        try:
            subprocess.Popen(['open', '-a', 'Google Chrome', '--args', '--app=' + url], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            return
        except Exception:
            pass
    if os.name == 'nt':
        for base in [os.environ.get('PROGRAMFILES', ''), os.environ.get('PROGRAMFILES(X86)', ''), os.environ.get('LOCALAPPDATA', '')]:
            for exe in ['Google\\Chrome\\Application\\chrome.exe', 'Microsoft\\Edge\\Application\\msedge.exe']:
                p = os.path.join(base, exe) if base else ''
                if p and os.path.exists(p):
                    try:
                        subprocess.Popen([p, '--app=' + url])
                        return
                    except Exception:
                        pass
    try:
        webbrowser.open(url)
    except Exception:
        pass


def main():
    args = sys.argv[1:]
    if '--help' in args or '-h' in args or '--version' in args:
        print('Camera Stream - Viewer %s' % VERSION)
        print('Usage: python3 camera-view.py [--port N] [--no-open]')
        print('Finds Camera Stream phones on your Wi-Fi and opens a baby-monitor viewer in your browser.')
        return
    port = PORT
    no_open = '--no-open' in args
    for i, a in enumerate(args):
        if a == '--port' and i + 1 < len(args):
            try:
                port = int(args[i + 1])
            except Exception:
                pass
    url = 'http://127.0.0.1:%d/' % port
    srv = Server(('127.0.0.1', port), H)
    print('\n  Camera Stream - Viewer %s' % VERSION)
    print('  Open:  %s' % url)
    print('  (Windows/Linux/Mac - needs Chrome, Edge or Chromium for Listen/Talk.)')
    print('  Ctrl+C to stop.\n')
    if not no_open:
        threading.Thread(target=lambda: (time.sleep(0.6), open_browser(url)), daemon=True).start()
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        print('\n  stopped.')


if __name__ == '__main__':
    main()
