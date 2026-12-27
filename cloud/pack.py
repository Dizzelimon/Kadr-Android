"""Build a versioned, data-only snapshot for Hosting and Drive. Never copy APK signing material."""
import hashlib,json,sys,zipfile,struct,os
from pathlib import Path

def pack(assets,output,version):
    output.mkdir(parents=True,exist_ok=True)
    primary=json.loads((assets/'catalog.json').read_bytes())
    counts=[len(primary)]
    for file in ['films.bin','shows.bin']:
        with (assets/file).open('rb') as f:
            counts.append(struct.unpack('>I',f.read(4))[0])
    assert len(set(r['id'] for r in primary))==counts[0]
    assert all(0<c<=120000 for c in counts)
    sources=['catalog.json','films.bin','shows.bin']+['plots/%d.bin'%i for i in range((counts[2]+255)//256)]
    target=output/('catalog-%d.zip'%version)
    with zipfile.ZipFile(target,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=8) as z:
        for name in sources:
            row=zipfile.ZipInfo(name,(2026,1,1,0,0,0))
            row.compress_type=zipfile.ZIP_DEFLATED
            z.writestr(row,(assets/name).read_bytes())
    with zipfile.ZipFile(target) as z:
        assert z.testzip() is None and len(z.namelist())==len(sources)
    assert target.stat().st_size<64*1024*1024
    m={'format':1,'version':version,'file':target.name,'size':target.stat().st_size,'sha256':hashlib.sha256(target.read_bytes()).hexdigest(),'cards':sum(counts),'counts':counts}
    (output/'manifest.json').write_text(json.dumps(m,indent=2)+'\n')
    print(json.dumps(m))
if __name__=='__main__':
    root=Path(__file__).resolve().parent
    pack(root.parent/'app/src/main/assets',root/'public',int(sys.argv[1]) if len(sys.argv)>1 else 700)
