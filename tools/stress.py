"""Lab only. API 26 emulator, synthetic camera, 720×1280 portrait, debug viewfinder open."""
import subprocess,os,time,sys,io
from PIL import Image
assert os.environ["ANDROID_SERIAL"].startswith("emulator-")
def adb(*cmd):
    return subprocess.check_output(["adb",*cmd],timeout=30)
def shell(*cmd):
    return adb("shell",*cmd).decode().strip()
app="dev.bidik.camera.debug"
assert shell("getprop","ro.kernel.qemu")=="1"
assert shell("getprop","ro.build.version.sdk")=="26"
assert "720x1280" in shell("wm","size")
assert sys.argv[1]=="--synthetic-only"
def names():
    return set(shell("run-as",app,"ls","files/photos").splitlines())
def streaming():
    return [line for line in shell("logcat","-d","-s","BidikPerf:I").splitlines() if "preview=STREAMING" in line][-1:]
def stats():
    print([s.strip() for s in shell("dumpsys","meminfo",app).splitlines() if s.strip().startswith("TOTAL")][:2],flush=True)
initial=names()
previous=initial
stats()
for i in range(100):
    window=shell("dumpsys","window","windows")
    assert any("mCurrentFocus=" in line and app in line for line in window.splitlines())
    stream=streaming()
    started=time.monotonic()
    shell("input","tap","349","1100")
    while True:
        time.sleep(0.22)
        now=names()
        if now!=previous:break
        if time.monotonic()-started>12:raise RuntimeError("no output")
    assert len(now)==len(previous)+1
    filename,=now-previous
    data=adb("exec-out","run-as",app,"cat","files/photos/"+filename)
    image=Image.open(io.BytesIO(data))
    image.load()
    assert image.format=="JPEG" and min(image.size)>=480 and not image.getexif().get(34853)
    print(i+1,len(data),image.size,"EXIF orientation",image.getexif().get(274),"wall including adb",round(time.monotonic()-started,3),flush=True)
    previous=now
    # Each shutter opens the editor. Do not tap again until CameraX streams anew.
    time.sleep(.45)
    shell("input","keyevent","4")
    deadline=time.monotonic()+18
    while True:
        time.sleep(.18)
        fresh=streaming()
        if fresh and fresh!=stream:break
        if time.monotonic()>deadline:raise RuntimeError("camera did not return")
    if i in [24,49,74,99]:stats()
assert len(names()-initial)==100
print("PASS 100 unique files and decoded JPEGs")
