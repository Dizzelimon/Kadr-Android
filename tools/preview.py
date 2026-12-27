"""Small 7.2 test APK, same catalogue and offline videos, no changes to source assets."""
from pathlib import Path
import shutil,subprocess,sys
src=Path('app/src/main/assets')
dst=Path(sys.argv[1])
shutil.copytree(src,dst,ignore=shutil.ignore_patterns('video'))
(dst/'video').mkdir()
for p in (src/'video').glob('*.mp4'):
    path=dst/'video'/p.name
    if p.name=='llama-drama.mp4':
        subprocess.run(['ffmpeg','-loglevel','error','-i',str(p),'-map','0:v:0','-map','0:a','-vf','scale=384:-2','-c:v','libx264','-preset','veryfast','-profile:v','baseline','-threads','3','-crf','22','-c:a','copy','-movflags','+faststart',str(path)],check=True)
    else:
        subprocess.run(['ffmpeg','-loglevel','error','-i',str(p),'-map','0:v:0','-map','0:a','-vf','scale=480:-2','-c:v','libx264','-preset','veryfast','-threads','3','-crf','26','-c:a','aac','-b:a','64k','-movflags','+faststart',str(path)],check=True)
