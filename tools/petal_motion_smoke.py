from pathlib import Path
import subprocess as sp,sys,time,re
out=Path('.gradle/pq-motion')
def adb(*args):
 return sp.check_output([sys.argv[1],'-s','emulator-5582',*args],timeout=100)
def sh(*args):return adb('shell',*args).decode().strip()
if sh('getprop','ro.kernel.qemu')!='1' or sh('pm','list','packages','petalquest'):
 raise SystemExit('Requires a fresh emulator-5582 with no existing Petal Quest installs')
if sys.argv[2] not in ['base','after']:raise SystemExit('Use base or after')
out.mkdir(parents=True,exist_ok=True)
if not sh('wm','size').endswith('1080x2400'):raise SystemExit('Unexpected display size')
for role,module,cls,flag in [('teen','app','com.example.petalquest','petal_design_preview'),('parent','parent','com.petalquest.parent','petal_visual_preview')]:
 pkg='petalquest.'+role+'.dev'
 for variant in ['trial','debug']:
  prefix=sys.argv[2]+role+variant
  path=f'{module}/build/outputs/apk/{variant}/{module}-{variant}.apk'
  if 'Success' not in adb('install','-r',path).decode():raise SystemExit('Install failed')
  def launch():
   result=sh('am','start','-W','-n',pkg+'/'+cls+'.MainActivity','--ez',flag,'true')
   print(prefix,re.findall(r'(?:LaunchState|TotalTime): .*',result),flush=True)
  sh('am','force-stop',pkg)
  launch()
  time.sleep(9)
  sh('input','keyevent','KEYCODE_HOME')
  time.sleep(1)
  launch()
  time.sleep(2)
  if variant=='debug':
   for i in range(2):
    (out/(prefix+str(i)+'.png')).write_bytes(adb('exec-out','screencap','-p'))
    if i==0:
     sh('dumpsys','gfxinfo',pkg,'reset')
     for x in ([320,960,760,960,100,760,320,100] if role=='teen' else [320,540,760,960,100,760,320,100]):
      sh('input','tap',str(x),'2200')
      time.sleep(1.25)
  stats=sh('dumpsys','gfxinfo',pkg,'framestats')
  (out/(prefix+'.txt')).write_text(stats)
  print(re.findall(r'(?:Total frames rendered|Janky frames|\d+th percentile): .*',stats)[:6],re.findall('TOTAL PSS: +[0-9]+',sh('dumpsys','meminfo',pkg))[:1],flush=True)
  sh('am','force-stop',pkg)
