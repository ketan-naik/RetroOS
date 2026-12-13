"""Run only on a fresh disposable emulator. No real social apps/accounts.
Synthetic fixtures mimic only package IDs to exercise built-in rules.
Do not distribute fixtures; no user data, no actual login, no network."""
from pathlib import Path
import os, subprocess, tempfile, time, zipfile, re, xml.etree.ElementTree as ET

root=Path(__file__).resolve().parent.parent
out=root/'qa/emulator-evidence'
out.mkdir(parents=True,exist_ok=True)
report=out/'results.txt'
def log(s):
    print(s,flush=True)
    with report.open('a') as f:f.write(s+'\n')
def run(*args,check=True):
    r=subprocess.run([str(x) for x in args],capture_output=True,text=True,check=False)
    if check and r.returncode:
        log('COMMAND FAILED | '+str(args[0])+' | '+r.stdout+' | '+r.stderr)
        r.check_returncode()
    return r
def adb(*args,check=True):
    r=run('adb',*args,check=check)
    return r.stdout+r.stderr
def shell(*args):
    return adb('shell',*args)
def snapshot(name):
    with (out/(name+'.png')).open('wb') as f:
        subprocess.run(['adb','exec-out','screencap','-p'],stdout=f,check=True)
def current():
    s=shell('dumpsys','activity','activities')
    lines=[l for l in s.splitlines() if 'topResumedActivity' in l or 'mResumedActivity' in l]
    return '\n'.join(lines)
def wait_top(pkg,timeout=15):
    end=time.monotonic()+timeout
    stable_since=None
    while time.monotonic()<end:
        if re.search(r'\b'+re.escape(pkg)+r'/',current()):
            if stable_since is None:stable_since=time.monotonic()
            if time.monotonic()-stable_since>=1.2:return
        else:stable_since=None
        time.sleep(.4)
    raise AssertionError('Expected foreground '+pkg+'; observed '+current())
def launch(pkg,cls='.FixtureActivity'):
    result=shell('am','start','-W','-n',pkg+'/'+cls)
    assert 'Error:' not in result,result
def dump():
    last=''
    for _ in range(8):
        # /sdcard's emulated-storage mount may be unavailable immediately after
        # reboot. Use a unique shell-owned path so stale XML can never pass.
        remote='/data/local/tmp/retroqa-'+str(time.monotonic_ns())+'.xml'
        result=run('adb','shell','uiautomator','dump',remote,check=False)
        last=result.stdout+result.stderr
        try:
            if result.returncode!=0:continue
            content=run('adb','shell','cat',remote,check=False)
            if content.returncode!=0:
                last=content.stdout+content.stderr
                continue
            tree=ET.fromstring(content.stdout)
            assert tree.tag=='hierarchy','Unexpected UI XML root'
            (out/'last-ui.xml').write_text(content.stdout)
            return tree
        except (ET.ParseError,AssertionError) as e:
            last+=' | '+repr(e)
        finally:
            adb('shell','rm','-f',remote,check=False)
            time.sleep(.5)
    raise AssertionError('UIAutomator could not read current screen: '+last)
def normalize(value):
    return ' '.join((value or '').split()).casefold()
def find_text(name):
    expected=normalize(name)
    return next((n for n in dump().iter('node') if normalize(n.get('text'))==expected),None)
def wait_text(name,timeout=25):
    end=time.monotonic()+timeout
    last=[]
    while time.monotonic()<end:
        tree=dump()
        last=[(n.get('package'),n.get('text')) for n in tree.iter('node') if n.get('text')]
        node=next((n for n in tree.iter('node') if normalize(n.get('text'))==normalize(name)),None)
        if node is not None:return node
        time.sleep(.5)
    raise AssertionError('Expected visible text '+repr(name)+'; last screen: '+repr(last))
def dialog_button(resource_id):
    return next((n for n in dump().iter('node') if n.get('resource-id')=='android:id/'+resource_id),None)
def tap_node(node,long=False):
    a,b,c,d=map(int,re.findall(r'\d+',node.get('bounds')))
    x,y=str((a+c)//2),str((b+d)//2)
    if long:shell('input','swipe',x,y,x,y,'800')
    else:shell('input','tap',x,y)
    time.sleep(.45)
def tap_dialog(resource_id,expected):
    node=dialog_button(resource_id)
    assert node is not None,'Missing dialog button '+resource_id
    assert (node.get('text') or '').strip().casefold()==expected.casefold(),node.attrib
    assert node.get('enabled')=='true',node.attrib
    tap_node(node)
def tap(name,long=False):
    node=find_text(name)
    if node is None:
        shell('input','swipe','500','1600','500','550','300')
        node=find_text(name)
    assert node is not None,'Missing UI element: '+name
    tap_node(node,long)
def check(name,fn):
    fn()
    log('PASS | '+name)
def build_fixture(tmp,pkg,label,fixture_key):
    folder=tmp/pkg; folder.mkdir()
    sdk=Path(os.environ.get('ANDROID_HOME') or os.environ['ANDROID_SDK_ROOT'])
    tools=sdk/'build-tools/35.0.0'; jar=sdk/'platforms/android-35/android.jar'
    manifest=folder/'AndroidManifest.xml'
    manifest.write_text(f'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{pkg}"><uses-sdk android:minSdkVersion="28" android:targetSdkVersion="35"/><application android:label="{label}" android:theme="@android:style/Theme.Material.NoActionBar" android:allowBackup="false"><activity android:name=".FixtureActivity" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>')
    source=folder/'FixtureActivity.java'
    source.write_text(f'package {pkg}; public class FixtureActivity extends android.app.Activity {{ @Override public void onCreate(android.os.Bundle b) {{ super.onCreate(b); android.widget.TextView t=new android.widget.TextView(this); t.setText("SYNTHETIC QA FIXTURE: {label}"); t.setTextSize(24); setContentView(t); }} }}')
    classes=folder/'classes'; classes.mkdir()
    dex=folder/'dex'; dex.mkdir()
    run('javac','-source','8','-target','8','-classpath',jar,'-d',classes,source)
    run(tools/'d8','--lib',jar,'--min-api','28','--output',dex,*classes.rglob('*.class'))
    unsigned=folder/'unsigned.apk'; aligned=folder/'aligned.apk'; signed=folder/'fixture.apk'
    run(tools/'aapt','package','-f','-M',manifest,'-I',jar,'-F',unsigned)
    with zipfile.ZipFile(unsigned,'a') as z:z.write(dex/'classes.dex','classes.dex')
    run(tools/'zipalign','-f','4',unsigned,aligned)
    run(tools/'apksigner','sign','--ks',fixture_key,'--ks-key-alias','fixture','--ks-pass','pass:fixture-only','--key-pass','pass:fixture-only','--out',signed,aligned)
    return signed
core='com.retroos.launcher'
guard='com.retroos.guard'
ig='com.instagram.android'
wa='com.whatsapp'
def main():
    assert shell('getprop','ro.kernel.qemu').strip()=='1' or shell('getprop','ro.boot.qemu').strip()=='1','Refusing non-emulator device'
    shell('wm','size','1080x2200')
    shell('wm','density','320')
    shell('input','keyevent','KEYCODE_WAKEUP')
    shell('wm','dismiss-keyguard')
    shell('input','keyevent','82')
    shell('settings','put','system','screen_off_timeout','1800000')
    with tempfile.TemporaryDirectory() as d:
        tmp=Path(d)
        fixture_key=tmp/'fixture-only.p12'
        run('keytool','-genkeypair','-keystore',fixture_key,'-storetype','PKCS12','-storepass','fixture-only','-keypass','fixture-only','-alias','fixture','-keyalg','RSA','-keysize','2048','-validity','2','-dname','CN=Disposable RetroOS QA Fixture','-noprompt')
        instagram=build_fixture(tmp,ig,'QA Instagram',fixture_key)
        whatsapp=build_fixture(tmp,wa,'QA WhatsApp',fixture_key)
        for apk in [root/'app/build/outputs/apk/debug/app-debug.apk',root/'guard/build/outputs/apk/debug/guard-debug.apk',instagram,whatsapp]:
            assert 'Success' in adb('install',str(apk))
        log('PASS | Installed both actual APKs and two local synthetic fixtures')
        result=shell('cmd','package','set-home-activity',core+'/.MainActivity')
        assert 'Success' in result,result
        launch(core,'.MainActivity');wait_top(core)
        shell('input','keyevent','KEYCODE_HOME')
        wait_top(core)
        wait_text('Phone')
        wait_text('⌃  All apps')
        assert sum(normalize(n.get('text'))==normalize('+ Add app') for n in dump().iter('node'))==4
        assert find_text('Strict commitment active') is None
        snapshot('01-home')
        log('PASS | Real Android home activity and strict home screen')
        tap('+ Add app')
        tap('QA Instagram')
        assert find_text('QA Instagram') is not None
        tap('QA Instagram',long=True)
        tap('Replace app')
        tap('QA WhatsApp')
        assert find_text('QA WhatsApp') is not None
        snapshot('02-replaced-shortcut')
        tap('Settings');tap('HOME CUSTOMIZATION')
        tap('Layout: Minimal Grid');tap('Minimal Text')
        tap('PREVIEW HOME');wait_text('QA WhatsApp');snapshot('02a-minimal-text')
        tap('Settings');tap('HOME CUSTOMIZATION')
        tap('Layout: Minimal Text');tap('Retro Classic')
        tap('PREVIEW HOME');wait_text('05  QA WhatsApp');snapshot('02b-retro-classic')
        tap('Settings');tap('HOME CUSTOMIZATION')
        tap('Layout: Retro Classic');tap('Minimal Grid')
        tap('Font: Medium');tap('Large')
        tap('Show detox statistics: OFF')
        tap('PREVIEW HOME');wait_text('QA WhatsApp');wait_text('Strict commitment active')
        log('PASS | Three home layouts, font size, opt-in statistics and slot persistence')
        tap('QA WhatsApp',long=True);tap('Rename shortcut')
        field=next((n for n in dump().iter('node') if n.get('class')=='android.widget.EditText'),None)
        assert field is not None,'Rename input not visible'
        assert field.get('text')=='QA WhatsApp',field.attrib
        # The dialog explicitly requests focus and selects the existing name.
        # Avoid injecting Ctrl+A: Android's hardware shortcuts can dismiss the dialog.
        assert field.get('focused')=='true',field.attrib
        shell('input','text','Messaging')
        field=next((n for n in dump().iter('node') if n.get('class')=='android.widget.EditText'),None)
        assert field is not None and field.get('text')=='Messaging',field.attrib if field is not None else 'No edit field'
        tap_dialog('button1','Save');wait_text('Messaging')
        tap('Messaging',long=True);tap('Move to another slot');tap('Slot 2');wait_text('Messaging')
        tap('Messaging',long=True);tap('Rename shortcut')
        tap_dialog('button3','Use app name');wait_text('QA WhatsApp')
        log('PASS | Shortcut rename and reorder retain package identity')
        shell('input','swipe','540','1500','540','1000','250')
        wait_text('Search apps'); assert find_text('⌃  All apps') is None
        shell('input','keyevent','4');wait_text('⌃  All apps')
        log('PASS | Swipe up opens app drawer; back returns home')
        log('PASS | Custom slot immediately replaceable through real UI')
        tap('QA WhatsApp')
        wait_top(wa)
        shell('input','keyevent','3');wait_top(core)
        log('PASS | WhatsApp fixture launches without a delay')
        tap('QA WhatsApp',long=True);tap('Replace app');tap('QA Instagram')
        tap('QA Instagram')
        wait_text('Open QA Instagram intentionally?')
        snapshot('03-session-dialog')
        tap_dialog('button2','Return home')
        wait_top(core)
        assert find_text('Open QA Instagram intentionally?') is None
        log('PASS | Restricted app presents real intentional-access dialog; cancel stays home')
        denied=adb('shell','content','call','--uri','content://com.retroos.launcher.guard','--method','observe','--arg',ig,check=False)
        assert 'denial' in denied.lower() or 'securityexception' in denied.lower() or 'permission' in denied.lower(),denied
        log('PASS | Untrusted shell caller denied access to Guard bridge')
        # This grants the service only on the disposable emulator, never on a user phone.
        shell('settings','put','secure','enabled_accessibility_services',guard+'/.GuardService')
        shell('settings','put','secure','accessibility_enabled','1')
        time.sleep(4)
        launch(ig);wait_top(core)
        snapshot('04-unauthorized-redirect')
        log('PASS | Guard redirects unauthorized direct social-app launch')
        tap('QA Instagram');tap('1 min · reserve full time')
        # Wait for the first 15-second progressive delay.
        time.sleep(16)
        tap_dialog('button1','Open');wait_top(ig)
        snapshot('05-authorized-session')
        log('PASS | Authorized session launches after progressive waiting period')
        shell('input','keyevent','3');wait_top(core)
        assert any('Cooldown:' in (n.get('text') or '') for n in dump().iter('node'))
        log('PASS | Returning home starts shared cooldown')
        launch(ig);wait_top(core)
        log('PASS | Guard redirects direct reopen during cooldown')
        assert 'Success' in adb('uninstall',ig)
        assert 'Success' in adb('install',str(instagram))
        launch(ig);wait_top(core)
        log('PASS | Guard retains restriction after fixture uninstall/reinstall')
        launch(wa);wait_top(wa)
        log('PASS | Guard leaves WhatsApp fixture unrestricted')
        shell('am','start','-a','android.settings.SETTINGS');wait_top('com.android.settings')
        log('PASS | Android settings remains accessible with Guard enabled')
        shell('input','keyevent','KEYCODE_HOME');wait_top(core);wait_text('⌃  All apps')
        # Verify home-to-Guard notification gesture on a real emulator, not a mock.
        # Use the centered clock area rather than hard-coded content/scroll coordinates.
        clock=next((n for n in dump().iter('node') if n.get('content-desc')=='Clock and alarms'),None)
        assert clock is not None,'Clock gesture start not visible'
        a,b,c,d=map(int,re.findall(r'\d+',clock.get('bounds')))
        x,y=(a+c)//2,(b+d)//2
        shell('input','swipe',str(x),str(y),str(x),str(y+500),'300')
        end=time.monotonic()+10
        shade=False
        while time.monotonic()<end:
            tree=dump()
            shade=any(n.get('package')=='com.android.systemui' and any(x in (n.get('resource-id') or '') for x in ('notification_stack_scroller','quick_qs_panel','qs_panel','notification_panel')) for n in tree.iter('node'))
            if shade:break
            time.sleep(.5)
        if not shade:
            log('SHADE WINDOWS | '+shell('dumpsys','window','windows')[-10000:])
        assert shade,'Notification shade did not open after home swipe'
        snapshot('07-notification-gesture')
        shell('input','keyevent','KEYCODE_BACK')
        shell('input','keyevent','KEYCODE_HOME');wait_top(core)
        log('PASS | Guard-assisted swipe down opens Android notification shade')
        tap('Settings');tap('HOME CUSTOMIZATION');tap('Double-tap lock: OFF');tap('PREVIEW HOME')
        blank=next((n for n in dump().iter('node') if n.get('content-desc')=='Home customization area'),None)
        assert blank is not None,'No blank home gesture area'
        a,b,c,d=map(int,re.findall(r'\d+',blank.get('bounds')))
        x,y=(a+c)//2,(b+d)//2
        # cmd input executes in the system input service rather than launching
        # two Java input clients. Explicit gap respects GestureDetector's minimum
        # inter-tap interval while remaining inside the double-tap timeout.
        assert b<d and a<c,blank.attrib
        log('DOUBLE TAP TARGET | '+str(blank.attrib))
        shell(f'cmd input tap {x} {y}; sleep 0.08; cmd input tap {x} {y}')
        end=time.monotonic()+10
        locked=False
        while time.monotonic()<end:
            power=shell('dumpsys','power')
            if re.search(r'mWakefulness=(Asleep|Dozing)',power) or 'mInteractive=false' in power:
                locked=True;break
            time.sleep(.5)
        if not locked:
            log('LOCK POWER | '+shell('dumpsys','power')[-12000:])
            log('LOCK WINDOW | '+shell('dumpsys','window','windows')[-10000:])
        assert locked,'Opt-in double-tap lock did not turn screen off'
        log('PASS | Opt-in double-tap home gesture locks the emulator screen')
        shell('input','keyevent','KEYCODE_WAKEUP');shell('wm','dismiss-keyguard')
        shell('input','keyevent','KEYCODE_HOME');wait_top(core)
        shell('settings','delete','secure','enabled_accessibility_services')
        shell('settings','put','secure','accessibility_enabled','0')
        time.sleep(2)
        launch(ig);wait_top(ig)
        log('PASS | Owner can disable Guard and restore ordinary app launch')
        shell('input','keyevent','3');wait_top(core)
        snapshot('06-final-home')
        log('COMPLETE | Android emulator acceptance scenarios passed')
        # Stress cases are deliberately gated by successful completion of every acceptance case.
        advanced(instagram)

def advanced(instagram):
    log('BEGIN | Advanced security scenarios (acceptance gate passed)')
    # Fresh commitment for expiry case, exclusively on this disposable QA emulator.
    # This is test setup, not a supported user bypass or a production feature.
    assert shell('getprop','ro.kernel.qemu').strip()=='1' or shell('getprop','ro.boot.qemu').strip()=='1'
    shell('settings','delete','secure','enabled_accessibility_services')
    shell('settings','put','secure','accessibility_enabled','0')
    assert 'Success' in shell('pm','clear',core)
    assert 'Success' in shell('cmd','package','set-home-activity',core+'/.MainActivity')
    launch(core,'.MainActivity');wait_top(core);wait_text('Phone')
    tap('+ Add app');tap('QA Instagram')
    tap('Settings');tap('HOME CUSTOMIZATION');tap('Show detox statistics: OFF');tap('PREVIEW HOME')
    wait_text('Strict commitment active')
    shell('settings','put','secure','enabled_accessibility_services',guard+'/.GuardService')
    shell('settings','put','secure','accessibility_enabled','1')
    time.sleep(4)
    tap('QA Instagram');tap('1 min · reserve full time')
    time.sleep(16)
    tap_dialog('button1','Open');wait_top(ig)
    # Do not send any input or leave the fixture. Guard must end the session itself.
    wait_top(core,timeout=85)
    wait_text('Strict commitment active')
    assert any('Cooldown:' in (n.get('text') or '') for n in dump().iter('node'))
    snapshot('08-expired-session')
    log('PASS | Advanced: real one-minute session expiry returns home without user input')
    launch(ig);wait_top(core)
    log('PASS | Advanced: direct reopening blocked after session expiry')
    # Visual changes must not erase the active ledger.
    tap('Settings');tap('HOME CUSTOMIZATION');tap('Layout: Minimal Grid');tap('Minimal Text');tap('PREVIEW HOME')
    assert any('Cooldown:' in (n.get('text') or '') for n in dump().iter('node'))
    launch(ig);wait_top(core)
    log('PASS | Advanced: layout switch preserves active cooldown')
    tap('Settings');tap('STRICT COMMITMENT');tap_dialog('button1','Request disable')
    tap('STRICT COMMITMENT')
    assert any('hours remain' in (n.get('text') or '') for n in dump().iter('node'))
    tap_dialog('button2','Close');shell('input','keyevent','KEYCODE_HOME');wait_top(core)
    launch(ig);wait_top(core)
    log('PASS | Advanced: request to disable does not immediately relax restrictions')
    # Real reboot: don't clear or rewrite the ledger. Android must restart Guard itself.
    adb('reboot')
    adb('wait-for-device')
    end=time.monotonic()+150
    while time.monotonic()<end:
        if adb('shell','getprop','sys.boot_completed',check=False).strip()=='1':break
        time.sleep(2)
    else:raise AssertionError('Emulator did not complete reboot')
    shell('input','keyevent','KEYCODE_WAKEUP');shell('wm','dismiss-keyguard')
    shell('input','keyevent','82');shell('input','keyevent','KEYCODE_HOME')
    wait_top(core,timeout=30);wait_text('Strict commitment active')
    assert any('Cooldown:' in (n.get('text') or '') for n in dump().iter('node'))
    assert 'com.retroos.guard/.GuardService' in shell('settings','get','secure','enabled_accessibility_services')
    time.sleep(5)
    launch(ig);wait_top(core,timeout=25)
    snapshot('09-reboot-cooldown')
    log('PASS | Advanced: cooldown persists through reboot and Guard blocks direct reopening')
    # Verify an ordinary alternate launcher remains usable without allowing the
    # restricted fixture to stay in the foreground. Restore the original home.
    candidates=shell('cmd','package','query-activities','--brief','-a','android.intent.action.MAIN','-c','android.intent.category.HOME')
    alternatives=[line.strip() for line in candidates.splitlines() if re.fullmatch(r'[\w.]+/[\w.$]+',line.strip()) and not line.strip().startswith(core+'/')]
    assert alternatives,'No alternate home launcher available on emulator'
    alternate=alternatives[0]
    alternate_pkg=alternate.split('/')[0]
    try:
        assert 'Success' in shell('cmd','package','set-home-activity',alternate)
        shell('input','keyevent','KEYCODE_HOME');wait_top(alternate_pkg,timeout=30)
        launch(ig);wait_top(alternate_pkg,timeout=25)
        log('PASS | Advanced: Guard blocks restricted fixture with another default launcher')
    finally:
        assert 'Success' in shell('cmd','package','set-home-activity',core+'/.MainActivity')
        shell('input','keyevent','KEYCODE_HOME');wait_top(core,timeout=30)
    # Time-zone change must be applied and verified; restore in finally.
    original_zone=shell('getprop','persist.sys.timezone').strip()
    assert original_zone,'Cannot establish original emulator time zone'
    new_zone='Pacific/Honolulu' if original_zone!='Pacific/Honolulu' else 'Asia/Tokyo'
    auto_zone=shell('settings','get','global','auto_time_zone').strip()
    try:
        shell('settings','put','global','auto_time_zone','0')
        shell('cmd','alarm','set-timezone',new_zone)
        end=time.monotonic()+10
        while time.monotonic()<end:
            if shell('getprop','persist.sys.timezone').strip()==new_zone:break
            time.sleep(.5)
        else:raise AssertionError('Emulator time zone did not change')
        shell('input','keyevent','KEYCODE_HOME');wait_top(core)
        assert any('Cooldown:' in (n.get('text') or '') for n in dump().iter('node'))
        launch(ig);wait_top(core)
        log('PASS | Advanced: actual time zone change preserves cooldown')
    finally:
        shell('cmd','alarm','set-timezone',original_zone)
        if auto_zone=='null':shell('settings','delete','global','auto_time_zone')
        else:shell('settings','put','global','auto_time_zone',auto_zone)
    # Wall-clock jumps on the disposable emulator. Monotonic time must still govern
    # the cooldown; never use device time to drive the test's own timeout.
    original_seconds=int(shell('date','+%s').strip())
    start=time.monotonic()
    auto_time=shell('settings','get','global','auto_time').strip()
    def set_wall(seconds):
        result=shell('cmd','alarm','set-time',str(seconds*1000))
        observed=int(shell('date','+%s').strip())
        assert abs(observed-seconds)<10,(result,observed,seconds)
    try:
        shell('settings','put','global','auto_time','0')
        for offset,label in [(2*86400,'forward'),(-86400,'backward')]:
            set_wall(original_seconds+int(time.monotonic()-start)+offset)
            shell('input','keyevent','KEYCODE_HOME');wait_top(core)
            wait_text('Strict commitment active')
            assert any('Cooldown:' in (n.get('text') or '') for n in dump().iter('node'))
            launch(ig);wait_top(core)
            log('PASS | Advanced: verified wall-clock jump '+label+' preserves commitment and cooldown')
    finally:
        set_wall(original_seconds+int(time.monotonic()-start))
        if auto_time=='null':shell('settings','delete','global','auto_time')
        else:shell('settings','put','global','auto_time',auto_time)
    # Simulate unexpected process termination, not the owner intentionally disabling
    # accessibility. run-as is available only for these debug APKs, on this emulator.
    # Android retains ownership of service restart; do not re-enable it in the test.
    old_pid=shell('pidof',guard).strip()
    assert re.fullmatch(r'\d+',old_pid),old_pid
    shell('run-as',guard,'kill','-9',old_pid)
    end=time.monotonic()+90
    new_pid=''
    while time.monotonic()<end:
        new_pid=adb('shell','pidof',guard,check=False).strip()
        if re.fullmatch(r'\d+',new_pid) and new_pid!=old_pid:break
        time.sleep(1)
    else:raise AssertionError('Android did not restart Guard process after unexpected termination')
    assert guard+'/.GuardService' in shell('settings','get','secure','enabled_accessibility_services')
    time.sleep(5)
    launch(ig);wait_top(core,timeout=25)
    launch(wa);wait_top(wa)
    shell('input','keyevent','KEYCODE_HOME');wait_top(core)
    log('PASS | Advanced: Guard process automatically recovers and preserves essential app access')
    # The debug-only measurement captures local QA evidence, not app telemetry.
    # Record observations; do not impose hardware-independent performance thresholds.
    for pkg in [core,guard]:
        mem=shell('dumpsys','meminfo',pkg)
        frames=shell('dumpsys','gfxinfo',pkg)
        (out/(pkg+'-memory.txt')).write_text(mem)
        (out/(pkg+'-frames.txt')).write_text(frames)
        for line in (mem+'\n'+frames).splitlines():
            if any(term in line for term in ('TOTAL PSS:','TOTAL RSS:','Total frames rendered:','Janky frames:','50th percentile:','95th percentile:','99th percentile:')):
                log('METRIC | '+pkg+' | '+line.strip())
    cpu=shell('dumpsys','cpuinfo')
    battery=shell('dumpsys','battery')
    (out/'cpu-snapshot.txt').write_text(cpu)
    (out/'battery-snapshot.txt').write_text(battery)
    for line in cpu.splitlines():
        if core in line or guard in line:log('METRIC | CPU snapshot | '+line.strip())
    for line in battery.splitlines():
        if any(key in line for key in ('level:','temperature:','status:','AC powered:','USB powered:')):log('METRIC | Emulator battery state | '+line.strip())
    log('EVIDENCE | Captured emulator memory, frame, CPU and battery diagnostics')
    log('COMPLETE | Advanced security scenarios passed')

try:
    report.write_text('')
    main()
except Exception as e:
    log('FAIL | '+repr(e))
    try:
        snapshot('failure')
        tree=dump()
        (out/'failure-ui.xml').write_text(ET.tostring(tree,encoding='unicode'))
        log('VISIBLE UI | '+repr([(n.get('package'),n.get('resource-id'),n.get('text')) for n in tree.iter('node') if n.get('text')]))
    except Exception as diagnostic:
        log('DIAGNOSTIC ERROR | '+repr(diagnostic))
    try:
        log('FOREGROUND | '+current())
        log('CRASH BUFFER | '+adb('logcat','-d','-b','crash')[-6000:])
    except Exception:pass
    raise
finally:
    try:
        (out/'activity.txt').write_text(shell('dumpsys','activity','activities'))
        (out/'crash-log.txt').write_text(adb('logcat','-d','-b','crash'))
    except Exception:pass
