"""Opt-in ADB lab, never grants permissions, installs, or sends images."""
import argparse,json,math,re,subprocess,time,statistics,shlex
from pathlib import Path
from xml.etree import ElementTree as ET

def percentiles(values):
    if not values:return None
    a=sorted(values)
    return dict(n=len(a),**{'p'+str(p):a[math.ceil(len(a)*p/100)-1] for p in [50,95,99]})
def summary(log,frames):
    nums=lambda tag:[int(z) for z in re.findall(r'\b'+tag+r'=(\d+)',log)]
    ts=nums('time')
    secs=(ts[-1]-ts[0])/1000 if len(ts)>1 else 0
    # Some camera HALs deliver negative timestamps or non-nanosecond intervals.
    # A monotonic log records delivery, independently of the sensor clock.
    def delivery(tag):
        return [round(float(t)*1e9) for t in re.findall(
            r"(?m)^\s*(\d+\.\d+)\s+[^\n]*?BidikPerf:\s+"+tag+r"=-?\d+",log)]
    updates=delivery("preview_ns")
    samples=delivery("analysis_ns")
    f=sorted(frames or set(updates or nums("preview_ns")))
    analysis=[(b-a)/1e6 for a,b in zip(samples,samples[1:]) if b>a]
    if not samples:analysis=[x/1e6 for x in nums("delta_ns") if x]
    durations=[(b-a)/1e6 for a,b in zip(f,f[1:]) if b>a]
    fps=1000/statistics.mean(durations) if durations else None
    # Estimate missing presentations against a 30 Hz target, not hardware dropped buffers.
    misses=sum(max(0,round(x*30/1000)-1) for x in durations) if durations else None
    return dict(preview_source="SurfaceFlinger" if frames else ("Texture update delivery" if updates else "PreviewView timestamps"),preview_fps=fps,presentation_ms=percentiles(durations),estimated_missed_30hz=misses,
        analysis_period_ms=percentiles(analysis),
        tracking_hz=(len(ts)-1)/secs if secs else None,track_ms=percentiles([x/1000 for x in nums('track_us')]),
        native_scan_ms=percentiles([x/1000 for x in nums('scan_us')]),model_lengths=nums('weights'),
        tap_to_choices_ms=percentiles(nums('tap_ms')),invalid=log.count('valid=false'),
        recovered=log.count('valid=true recovering=true'),jpeg=re.findall(r'jpeg=(\d+x\d+)',log))
def main():
    p=argparse.ArgumentParser()
    p.add_argument('--authorized',action='store_true',required=True)
    p.add_argument('--serial',required=True)
    p.add_argument('--out',type=Path,required=True)
    p.add_argument('--seconds',type=int,default=60)
    p.add_argument('--variant',choices=['qa','research'],default='research')
    p.add_argument('--capture',action='store_true',help='Save ONE camera JPEG to the phone')
    p.add_argument('--manual',action='store_true',help='Baseline preview only')
    p.add_argument('--chart',action='store_true',help='Save a local screenshot for chart measurement')
    a=p.parse_args()
    if a.seconds<10 or a.manual and a.capture:p.error('minimum 10s, no capture in baseline')
    pkg='dev.bidik.camera.'+a.variant
    def adb(*cmd):
        return subprocess.check_output(['adb','-s',a.serial,*cmd],timeout=35)
    def sh(*cmd):
        return adb('shell',shlex.join(cmd)).decode(errors='replace').strip()
    def prop(k):return sh('getprop',k)
    if ('X6833B' not in prop('ro.product.model') or prop('ro.build.version.sdk')!='34'
        or 'arm64-v8a' not in prop('ro.product.cpu.abilist') or prop('ro.kernel.qemu')=='1'):raise SystemExit('Wrong device')
    info=sh('dumpsys','package',pkg)
    if 'versionName=2.0.0' not in info or 'android.permission.CAMERA: granted=true' not in info:raise SystemExit('Install 2.0.0 with CAMERA granted first')
    a.out.mkdir(parents=True,exist_ok=False)
    def foreground():
        if not any('mCurrentFocus=' in s and pkg in s for s in sh('dumpsys','window','windows').splitlines()):raise RuntimeError('App not foreground')
    def tap(pattern,optional=False):
        foreground()
        data=adb('exec-out','uiautomator','dump','/dev/tty').decode()
        i=data.index('<?xml');j=data.index('</hierarchy>')+12
        for item in ET.fromstring(data[i:j]).iter('node'):
            if item.get('package')!=pkg or item.get('enabled')!='true':continue
            if not re.fullmatch(pattern,item.get('text') or item.get('content-desc') or ''):continue
            x,y,r,b=map(int,re.findall(r'\d+',item.get('bounds')))
            foreground();sh('input','tap',str((x+r)//2),str((y+b)//2));return
        if not optional:raise RuntimeError('Control missing '+pattern)
    def battery():
        return [s.strip() for s in sh('dumpsys','battery').splitlines() if re.search('powered|level:|temperature:|Charge counter|voltage:',s)]
    before=battery()
    sh('am','force-stop',pkg)
    start=float(sh('cat','/proc/uptime').split()[0])
    launch=sh('am','start','-W','-n',pkg+'/dev.bidik.camera.MainActivity')
    pid=sh('pidof','-s',pkg)
    if not pid.isdigit():raise RuntimeError('Startup failed')
    time.sleep(3);foreground()
    if not a.manual:
        tap('Find a frame|Cari komposisi');time.sleep(2)
    frames=set();readings=[];end=time.monotonic()+a.seconds
    layer=next((s for s in sh('dumpsys','SurfaceFlinger','--list').splitlines() if pkg in s and 'SurfaceView' in s and 'BLAST' in s),None)
    if not layer:layer=next((s for s in sh('dumpsys','SurfaceFlinger','--list').splitlines() if pkg in s and 'SurfaceView' in s),None)
    def logs():return adb('logcat','-d','--pid='+pid,'-v','monotonic','BidikPerf:I','*:S').decode()
    chunks=[]
    try:
        while time.monotonic()<end:
            foreground()
            if layer:
                for line in sh('dumpsys','SurfaceFlinger','--latency',layer).splitlines():
                    parts=line.split()
                    if len(parts)==3 and parts[1].isdigit() and start*1e9<int(parts[1])<2**62:frames.add(int(parts[1]))
            mem=sh('dumpsys','meminfo',pkg)
            cpu=sh('dumpsys','cpuinfo')
            thermal=sh('dumpsys','thermalservice')
            readings.append(dict(uptime=sh('cat','/proc/uptime').split()[0],
                pss_kb=re.findall(r'TOTAL PSS:\s*(\d+)',mem),cpu_percent=re.findall(r'([\d.]+)%\s+'+pid+'/',cpu),
                thermal=[s.strip() for s in thermal.splitlines() if 'Thermal Status' in s or 'ThermalStatus' in s]))
            chunks.extend(logs().splitlines())
            time.sleep(1)
        if a.chart:
            foreground();(a.out/'chart.png').write_bytes(adb('exec-out','screencap','-p'))
        if a.capture:tap('Take photo|Ambil foto');time.sleep(4)
        chunks.extend(logs().splitlines())
        log='\n'.join(dict.fromkeys(s for s in chunks if 'BidikPerf' in s))
        (a.out/'timings.txt').write_text(log)
        result=summary(log,frames)
        preview=re.search('preview=STREAMING uptime=(\\d+)',log)
        result.update(startup_ms=round(int(preview[1])-start*1000) if preview else None,
            launch=launch,samples=readings,battery_before=before,battery_after=battery(),present_ns=sorted(frames))
        (a.out/'device.json').write_text(json.dumps(result,indent=2))
    finally:sh('am','force-stop',pkg)
if __name__=='__main__':main()
