import subprocess,time,re,os,random,datetime,sys,xml.etree.ElementTree as ET
PKG="in.devgg.hisab"; OUT="out"; os.makedirs(OUT,exist_ok=True)
fails=[]
def sh(*a,t=90):
    try: return subprocess.run(["adb",*a],capture_output=True,text=True,timeout=t).stdout
    except subprocess.TimeoutExpired: return ""
def shell(c,t=90): return sh("shell",c,t=t)
def nodes():
    for _ in range(6):
        shell("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml >/dev/null 2>&1"); x=shell("cat /sdcard/u.xml")
        try: root=ET.fromstring(x[x.index("<?xml"):]) ; break
        except Exception: time.sleep(1)
    else: return []
    r=[]
    for n in root.iter("node"):
        b=list(map(int,re.findall(r"-?\d+",n.get("bounds","[0,0][0,0]"))))
        r.append((n.get("text") or "",n.get("content-desc") or "",b,n.get("class")))
    return r
def texts(): return [t or d for t,d,_,_ in nodes() if t or d]
def find(q,exact=False):
    for t,d,b,_ in nodes():
        for v in (t,d):
            if v and (v.lower()==q.lower() if exact else q.lower() in v.lower()) and b[3]>b[1]: return b
def tap(q,exact=False,scroll=0,must=True):
    for i in range(scroll+1):
        for _ in range(3):
            b=find(q,exact)
            if b: break
            time.sleep(1)
        if b:
            shell(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); time.sleep(1.6); return True
        if i<scroll: swipe()
    if must: print("NOT FOUND:",q,texts()[:40]); fails.append("tap "+q); shot("fail-"+re.sub(r"\W+","-",q)[:20])
    return False
def swipe(up=True): shell("input swipe 540 1700 540 700 400" if up else "input swipe 540 700 540 1700 400"); time.sleep(1)
def shot(n):
    with open(f"{OUT}/{n}.png","wb") as f: f.write(subprocess.run(["adb","exec-out","screencap","-p"],capture_output=True).stdout)
def expect(name,q,scroll=0):
    for i in range(scroll+1):
        for _ in range(4):
            if find(q): print("ok  ",name); return True
            time.sleep(1)
        if i<scroll: swipe()
    print("FAIL",name,"wanted",q,"saw",texts()[:45]); fails.append(name); shot("fail-"+re.sub(r"\W+","-",name)[:24]); return False
def type_(s): shell("input text '"+s.replace(" ","%s")+"'"); time.sleep(.8)
def back(): shell("input keyevent 4"); time.sleep(1.4)
def crashed():
    c=shell("logcat -d -b crash"); 
    if PKG in c or "hisab" in c: print("CRASH",c[-6000:]); fails.append("crash"); shell("logcat -b crash -c")
def start(extra=""): shell(f"am start -W -n {PKG}/dev.gourav.hisab.MainActivity {extra}"); time.sleep(2.5)

sh("root"); time.sleep(4); sh("wait-for-device")
shell("settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
# ---- messages ----
random.seed(4); now=int(time.time()*1000); DAY=86400000; msgs=[]; ref=[600000000000]
def sms(ago,body,sender="VM-HDFCBK",h=0): msgs.append((int(now-ago*DAY-h*3600000),sender,body))
def upi(ago,amt,to,h=0): ref[0]+=1; sms(ago,f"Sent Rs.{amt:.2f} From HDFC Bank A/C *1234 To {to} On 01/01/26 Ref {ref[0]} Not You? Call 18002586161/SMS BLOCK UPI to 7308080808",h=h)
shops=[("SWIGGY",280,620),("ZOMATO",240,700),("BLINKIT",180,900),("UBER INDIA",120,420),("CHAI STALL",20,60),("BIGBASKET",600,1900),("KOLKATA METRO",50,100),("AMAZON PAY",300,2400),("APOLLO PHARMACY",150,800),("RAHUL SHARMA",200,900)]
for n in range(0,98):
    for k in range(random.choice([0,1,1,2])):
        s,a,b=random.choice(shops); upi(n+0.02,random.randint(a,b),s,h=k)
for m in range(4):
    sms(3+30*m,f"Rs.649.00 spent on your SBI Credit Card ending 5678 at NETFLIX on 01/12/25. Trxn. not done by you? Report","VM-SBICRD")
    sms(26+30*m,f"Update! INR 85,000.00 deposited in HDFC Bank A/c XX1234 on 01-DEC-25 for SALARY ACME CORP.Avl bal INR 94,550.00.")
    upi(25+30*m,18000,"SUBIR DAS RENT")
upi(9,436,"SWIGGY"); 
sms(1,"123456 is your OTP for Rs.500.00 at AMAZON. Do not share it."); sms(1,"Rs.499 will be debited from your HDFC Bank A/c XX1234 on 15-12-25 for mandate."); sms(1,"lunch paid Rs.300 bhai, sent it","+919812345678")
real=len(msgs)-3
q=lambda s:"'"+s.replace("'","'\\''")+"'"
with open("ins.sh","w") as f:
    for d,s,b in msgs: f.write(f"content insert --uri content://sms/inbox --bind address:s:{q(s)} --bind body:s:{q(b.replace(':','.') if False else b)} --bind date:l:{d} --bind read:i:1\n")
sh("push","ins.sh","/data/local/tmp/ins.sh"); shell("appops set com.android.shell WRITE_SMS allow; cmd appops set com.android.shell WRITE_SMS allow"); r=subprocess.run(["adb","shell","sh /data/local/tmp/ins.sh"],capture_output=True,text=True,timeout=900); print("insert output",r.stdout[:600],r.stderr[:600])
n=shell("content query --uri content://sms/inbox --projection _id | grep -c Row").strip(); print("messages on phone:",n,"real payments:",real)
# ---- first run ----
print(sh("install","-r","hisab.apk",t=200)); shell("logcat -b crash -c")
start(); expect("welcome","How do you want to start"); shot("01-welcome"); crashed()
tap("Read my bank messages"); tap("Allow",exact=True,must=False)
expect("review opens","Check before saving"); expect("all payments found",f"Add {real} transactions"); shot("02-review")
tap(f"Add {real}"); time.sleep(2); tap("Allow",exact=True,must=False); expect("home","Synced today"); time.sleep(11); shot("03-home"); crashed()
tap("Set a monthly limit"); type_("") ; b=find("Limit in"); shell(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}") if b else None; time.sleep(1); type_("45000"); back(); shot("04-budget"); tap("Save budget"); expect("days maths","a day for the next"); shot("05-home-limit")
swipe(); shot("06-home-lower"); swipe(False)
tap("Transactions",exact=True); expect("list","Today") ; shot("07-transactions")
tap("Insights",exact=True); expect("insights","Where it went",scroll=2); swipe(False); swipe(False); shot("08-insights"); swipe(); shot("09-insights-2"); expect("regular costs","Regular costs",scroll=5); swipe(); shot("10-insights-3"); expect("netflix found","Netflix",scroll=2)
tap("Plan",exact=True); shot("11-plan"); tap("Home",exact=True)
# second sync adds nothing
tap("Sync",exact=True); shot("12-sync"); tap("Read new messages"); expect("nothing twice","Up to date"); back()
# ---- a transaction by hand ----
start("--es open add"); time.sleep(1); type_("250"); b=find("Paid to"); shell(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}") if b else None; time.sleep(1); type_("Arsalan"); back(); shot("13-add"); tap("Save",exact=True); start("--es open transactions"); expect("added by hand","Arsalan"); crashed()
# ---- files ----
def share(path,mime):
    name=os.path.basename(path); sh("push",path,"/sdcard/Download/"+name); print(shell(f"content call --uri content://media --method scan_file --arg /sdcard/Download/{name}; content call --uri content://media --method scan_volume --arg external_primary")); time.sleep(2)
    r=shell(f"content query --uri content://media/external/file --projection _id:_display_name"); m=[l for l in r.splitlines() if name in l]; i=re.search(r"_id=(\d+)",m[-1]).group(1) if m else "0"
    print("file id",i); shell("logcat -c"); print(shell(f"am start -W -a android.intent.action.SEND -t {mime} --eu android.intent.extra.STREAM content://media/external/file/{i} --grant-read-uri-permission -n {PKG}/dev.gourav.hisab.MainActivity")); time.sleep(4); print("\n".join(l for l in shell("logcat -d").splitlines() if "ermission" in l or "hisab" in l)[:2500])
share("ci/statement.xls","application/vnd.ms-excel"); expect("xls: two new, one already here","2 new, 1 probably here already"); shot("14-xls-review"); tap("Add 2 transactions"); time.sleep(2); crashed()
share("ci/locked.pdf","application/pdf"); expect("pdf asks for password","This statement is locked"); shot("15-pdf-locked"); 
def pw(v):
    b=next((b for t,d,b,c in nodes() if c and "EditText" in c),None)
    if b: shell(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); time.sleep(.7)
    type_(v); tap("Open",exact=True); time.sleep(3)
pw("wrong"); expect("wrong password said so","didn't open it"); shell("input keyevent KEYCODE_MOVE_END"); shell("input keyevent "+" ".join(["67"]*8)); pw("gour1234")
expect("pdf read","Add 3 transactions"); expect("pdf names","Zomato"); shot("16-pdf-review"); tap("Add 3 transactions"); time.sleep(2); crashed()
# ---- settings, themes ----
start("--es open home"); swipe(False); swipe(False); tap("Settings",exact=True); shot("17-settings")
for item,marker in [("Look","Pure black"),("Home screen","Day by day"),("Money and dates","Month starts"),("Accounts","HDFC Bank"),("Categories","Groceries"),("Rules","No rules"),("Syncing and reminders","Remind me"),("Alerts","Daily limit"),("Privacy","Lock Hisab"),("Backup and export","Restore")]:
    if tap(item,exact=True,scroll=2): expect("settings: "+item,marker,scroll=1); shot("18-"+re.sub(r"\W+","-",item).lower()); back(); crashed()
tap("Look",exact=True,scroll=1); tap("Dark",exact=True); shot("19-dark-look"); tap("Cha"); back(); back(); time.sleep(1); shot("20-dark-home"); tap("Insights",exact=True); shot("21-dark-insights")
# edit a transaction
tap("Transactions",exact=True); tap("Arsalan"); shot("22-edit"); tap("Shopping",exact=True); expect("offers to remember","Always use this"); back(); 
# ---- reminder after days without a sync ----
shell("cmd notification post x x x >/dev/null"); shell("pm grant "+PKG+" android.permission.POST_NOTIFICATIONS"); shell("input keyevent 3")
shell("settings put global auto_time 0"); t=int(time.time())+4*86400; shell(f"date @{t}"); shell("am broadcast -a android.intent.action.TIME_SET >/dev/null"); 
sh("shell","content insert --uri content://sms/inbox --bind address:s:VM-HDFCBK --bind body:s:'Sent Rs.75.00 From HDFC Bank A/C *1234 To TEA JUNCTION On 01/01/26 Ref 699999999999' --bind date:l:%d --bind read:i:1"%(t*1000-3600000))
time.sleep(2); print(shell("date"))
jobs=shell("dumpsys jobscheduler "+PKG); ids=sorted(set(re.findall(r"JOB [^\n]*?/(\d+)[: ]",jobs))); print(jobs[:1500] if not ids else ""); print("jobs",ids)
for i in ids: print(shell(f"cmd jobscheduler run -f {PKG} {i}"))
time.sleep(8); nt=shell("dumpsys notification --noredact"); m=re.findall(r"android\.(?:title|text)=String \((.*?)\)\n",nt); print("notifications:",m)
if not any("Not synced for" in x for x in m): fails.append("sync reminder"); 
else: print("ok   sync reminder")
if any("1 new transaction is waiting" in x for x in m): print("ok   counts waiting messages")
else: fails.append("waiting count")
shell("cmd statusbar expand-notifications"); time.sleep(2); shot("23-reminder"); shell("cmd statusbar collapse"); start("--es open home"); shot("24-late-home"); crashed()
print("PERMISSIONS",[l.strip() for l in shell("dumpsys package "+PKG).splitlines() if "android.permission" in l][:14])
print("FAILS",fails); sys.exit(1 if fails else 0)
