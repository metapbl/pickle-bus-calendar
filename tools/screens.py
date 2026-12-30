"""미니앱 화면을 가상 자료로 열어 재거나 사진으로 남긴다. Edge 또는 Chrome 이 있어야 한다.

    python tools/screens.py measure            # 글씨 대비, 누름 크기, 가로 밀림, 잘린 글씨
    python tools/screens.py shots <폴더> [화면…]   # 화면마다 라이트·다크 사진

화면 이름은 VIEWS 에 있다. 오늘은 늘 2026-12-30 이고 자료는 모두 지어낸 것이다.
"""
import html
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
BROWSERS = ["C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe",
            "C:/Program Files/Google/Chrome/Application/chrome.exe",
            "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome", "/usr/bin/google-chrome", "/usr/bin/chromium"]
VIEWS = ["cal", "leave", "stats", "search", "change", "aniv", "sheet", "time", "bucket", "anivadd", "year"]

SEED = r"""<script>(function(){
var a=location.hash.slice(1).split(","),R=Date,now=new R(2026,11,30,9,41).getTime();
window.Date=class extends R{constructor(){super(...(arguments.length?arguments:[now]))}static now(){return now}};
var L={theme:a[0],userName:"사용자",hireDate:"2020-07-01"};
var codes=["오전","오후","시프트","주휴일","단축휴일","연차휴가","유급휴일"],pat="AABBCCDABBCCEDAACCBBD",seq="",d=new R(2026,0,1),n=0;
var leave={"2026-08-14":1,"2026-10-02":1,"2026-12-24":1,"2027-02-11":1},memos={"2026-12-05":"도서관 책 반납","2026-12-12":"치과 예약",
"2026-12-18":"11:30 점심 약속","2026-12-24":"가족 저녁","2026-12-30":"11:30 점심 약속\n저녁 운동","2027-01-08":"자동차 점검"};
for(;d.getFullYear()<2027||d.getMonth()<3;d.setDate(d.getDate()+1),n++){
var s=d.getFullYear()+"-"+("0"+(d.getMonth()+1)).slice(-2)+"-"+("0"+d.getDate()).slice(-2);seq+=leave[s]?"F":pat[n%pat.length];var end=s}
L.restored_payload=JSON.stringify({payload:{workStart:"2026-01-01",workEnd:end,workDays:n,workCodes:codes,workSeq:seq,memos:memos,memoCount:6}});
L.anniv_a=JSON.stringify({id:"a",seq:1,name:"결혼기념일",cal:"solar",leap:false,month:12,day:30,years:[2026],frozen:{}});
L.anniv_b=JSON.stringify({id:"b",seq:2,name:"부모님 생신",cal:"lunar",leap:false,month:11,day:3,years:[2026],frozen:{}});
L["override_2027-01-02"]=JSON.stringify({work:"오후",holi:"",memo:"가족 모임"});
var K=Object.keys(L);Object.defineProperty(window,"localStorage",{value:{get length(){return K.length},key:function(i){return K[i]},
getItem:function(k){return k in L?L[k]:null},setItem:function(k,v){L[k]=String(v);K=Object.keys(L)},removeItem:function(k){delete L[k];K=Object.keys(L)}}});
})()</script>"""
DRIVE = r"""<script>addEventListener("load",function(){setTimeout(function(){
var v=location.hash.split(",")[1],q=function(s){return document.querySelector(s)},click=function(s){var e=q(s);if(e)e.click()};
var tab={leave:1,stats:1,search:1,change:1,aniv:"change"}[v];
if(tab)click('#seg button[data-v="'+(tab===1?v:tab)+'"]');
if(v=="search"){var i=q("#q");i.value="약속";i.dispatchEvent(new Event("input",{bubbles:true}))}
if(v=="aniv")click("#anvTog");
if(v=="year")click("#labY");
if(v=="sheet"||v=="time"||v=="bucket"||v=="anivadd"){click('.cell[data-date="2026-12-30"]');
setTimeout(function(){if(v=="time")click('[data-mtag="0"]');if(v=="bucket")click('[data-mtag="1"]');if(v=="anivadd")click("#shAnvAdd")},300)}
},700)})</script></body>"""
MEASURE = r"""<!doctype html><meta charset=utf-8><pre id=o></pre><script>
var J=__JOBS__,out=[],n=0;
function lum(c){return c.map(function(v){v/=255;return v<=.03928?v/12.92:Math.pow((v+.055)/1.055,2.4)}).reduce(function(a,v,i){return a+v*[.2126,.7152,.0722][i]},0)}
var cx=document.createElement("canvas").getContext("2d",{willReadFrequently:true});
function P(s){cx.clearRect(0,0,1,1);cx.fillStyle=s;cx.fillRect(0,0,1,1);var d=cx.getImageData(0,0,1,1).data;return[d[0],d[1],d[2],d[3]/255]}
function over(b,c){return b.map(function(x,i){return x+(c[i]-x)*c[3]})}
function bg(e,w){var L=[];while(e){var b=w.getComputedStyle(e,"::before"),s=w.getComputedStyle(e);
if(b.content!="none"&&b.position=="absolute"&&s.isolation=="isolate")L.push(P(b.backgroundColor));
var c=P(s.backgroundColor);if(c[3]>0)L.push(c);if(c[3]==1)break;e=e.parentElement}return L.reverse().reduce(over,[255,255,255])}
// 다른 요소에 가려진 부분을 뺀 실제 누름 크기. 화면 밖이거나 넘기는 목록 안이면 상자 크기를 쓴다
function hit(d,e,b,h){var a=h?b.left:b.top,z=h?b.right:b.bottom,m=h?b.top+b.height/2:b.left+b.width/2,c=0,p,t;
if(b.top<0||b.bottom>780||e.closest(".pickgrid"))return z-a;for(p=a+.5;p<z;p++){t=h?d.elementFromPoint(p,m):d.elementFromPoint(m,p);if(t&&e.contains(t))c++}return Math.min(z-a,c+.5)}
function go(){if(n>=J.length){document.getElementById("o").textContent=JSON.stringify(out);return}
var q=J[n++],f=document.createElement("iframe");f.style.cssText="border:0;width:"+q[2]+"px;height:780px";f.src="app.html#"+q[1]+","+q[0];
f.onload=function(){setTimeout(function(){var d=f.contentDocument,w=f.contentWindow,r={job:q.join(" "),low:{},small:{},clip:{},tiny:{},
side:d.documentElement.scrollWidth-w.innerWidth};
var top=d.querySelector(".anvm.on,.tpm.on,.pick.on")||d.querySelector(".sheet.on")||d.body;r.root=top.className||"body";
top.querySelectorAll("*").forEach(function(e){if(/SCRIPT|STYLE/.test(e.tagName)||e.closest(".cell.adj")||(top==d.body&&e.closest(".sheet"))||!e.getClientRects().length)return;
var s=w.getComputedStyle(e),b=e.getBoundingClientRect();if(s.visibility=="hidden"||s.opacity=="0"||b.width<2)return;
var own=[].some.call(e.childNodes,function(x){return x.nodeType==3&&x.data.trim()}),name=(e.id?"#"+e.id:"."+(e.getAttribute("class")||e.parentElement.getAttribute("class")+">"+e.tagName));
if(own&&!e.closest(":disabled")){var B=bg(e,w),c=over(B,P(s.color)),x=lum(c),y=lum(B),k=(Math.max(x,y)+.05)/(Math.min(x,y)+.05);
if(k<4.5)r.low[name+" "+k.toFixed(2)]=e.textContent.trim().slice(0,12);
if(parseFloat(s.fontSize)<10)r.small[name+" "+parseFloat(s.fontSize).toFixed(1)]=e.textContent.trim().slice(0,12);
if(s.overflowX!="visible"&&e.scrollWidth>e.clientWidth+1)r.clip[name]=e.textContent.trim().slice(0,14)}
if(/^(BUTTON|A|INPUT|SELECT)$/.test(e.tagName)){var hw=hit(d,e,b,1),hh=hit(d,e,b,0);if(hh<43.5||hw<43.5)r.tiny[name]=Math.round(hw)+"x"+Math.round(hh)}});
out.push(r);f.remove();go()},1900)};document.body.appendChild(f)}go()
</script>"""


def browser(*args):
    exe = next((b for b in BROWSERS if os.path.exists(b)), None)
    if not exe:
        sys.exit("Edge 나 Chrome 을 찾지 못했습니다.")
    prof = tempfile.mkdtemp()
    try:
        return subprocess.run([exe, "--headless=new", "--disable-gpu", "--no-first-run", "--hide-scrollbars",
                               "--user-data-dir=" + prof, "--allow-file-access-from-files", *args],
                              capture_output=True, encoding="utf-8", errors="replace").stdout
    finally:
        shutil.rmtree(prof, ignore_errors=True)


def build(folder):
    for name in ("data.js", "bus.png"):
        shutil.copy(os.path.join(ROOT, name), folder)
    with open(os.path.join(ROOT, "index.html"), encoding="utf-8") as f:
        page = f.read()
    tag = '<script src="data.js"></script>'
    page = page.replace(tag, SEED + tag, 1)
    page = DRIVE.join(page.rsplit("</body>", 1))
    write(folder, "app.html", page)


def write(folder, name, text):
    with open(os.path.join(folder, name), "w", encoding="utf-8") as f:
        f.write(text)
    return "file:///" + os.path.join(folder, name).replace("\\", "/")


def measure(folder):
    jobs = [[v, t, w] for v in VIEWS for t, w in (("light", 384), ("dark", 360))]
    url = write(folder, "measure.html", MEASURE.replace("__JOBS__", json.dumps(jobs)))
    dom = browser("--window-size=500,900", "--virtual-time-budget=%d" % (len(jobs) * 4000), "--dump-dom", url)
    text = html.unescape(re.search(r'<pre id="o">(.*?)</pre>', dom, re.S).group(1))
    if not text:
        sys.exit("화면을 재지 못했습니다.")
    bad = 0
    for r in json.loads(text):
        print("%s (%s)" % (r["job"], r["root"]))
        for key, label in (("low", "대비 4.5 미만"), ("tiny", "누름 44px 미만"), ("clip", "잘린 글씨"), ("small", "10px 미만")):
            if r[key]:
                print("  %s: %s" % (label, ", ".join("%s=%s" % kv for kv in r[key].items())))
        if r["side"] > 0:
            print("  가로 밀림: %dpx" % r["side"])
        bad += len(r["low"]) + len(r["tiny"]) + (r["side"] > 0)
    print("고칠 것 %d개" % bad)
    return 1 if bad else 0


def shots(folder, out, views):
    os.makedirs(out, exist_ok=True)
    for v in views or VIEWS:
        frames = "".join('<iframe src="app.html#%s,%s"></iframe>' % (t, v) for t in ("light", "dark"))
        url = write(folder, "shot.html", "<!doctype html><style>body{margin:0;padding:16px;background:#8a8f96;display:flex;gap:16px}"
                    "iframe{border:0;width:384px;height:780px}</style>" + frames)
        path = os.path.abspath(os.path.join(out, v + ".png"))
        browser("--force-device-scale-factor=2", "--window-size=816,812", "--virtual-time-budget=5000", "--screenshot=" + path, url)
        print(path)


if __name__ == "__main__":
    if len(sys.argv) < 2 or sys.argv[1] not in ("measure", "shots") or (sys.argv[1] == "shots" and len(sys.argv) < 3):
        sys.exit(__doc__)
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as tmp:
        build(tmp)
        sys.exit(measure(tmp) if sys.argv[1] == "measure" else shots(tmp, sys.argv[2], sys.argv[3:]))
