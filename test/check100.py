"""Read the built-in routes exported by Catalog100. Verify video decoding without exporting media."""
from pathlib import Path
import tempfile,subprocess,re,time,sys,argparse,urllib.request as req, urllib.parse as u
def fetch(url,start,count):
    r=req.Request(url,headers={'Range':f'bytes={start}-{start+count-1}','User-Agent':'Kadr/8 Android playback check'})
    with req.urlopen(r,timeout=22) as res:
        h=re.fullmatch(r'bytes (\d+)-(\d+)/(\d+)',res.headers.get('Content-Range',''))
        if not h or res.status!=206 or int(h[1])!=start or not res.url.startswith('https://'):raise ValueError('bad range')
        return int(h[3]),res.read(count)
def check(row,larger=False):
    group,key,title,pair,kind,url=row.split('\t')
    if kind!='direct':return row.rsplit('\t',1)[0]+'\tnot-tested'
    try:
        if u.urlparse(url).hostname not in ('upload.wikimedia.org','video.animetop.info'):raise ValueError('unexpected host')
        size,head=fetch(url,0,2500000 if larger else 1100000)
        if not 1000000<size<4000000000:raise ValueError('unexpected size')
        with tempfile.TemporaryDirectory() as d:
            clip=Path(d)/'media'
            with clip.open('wb') as out:
                out.write(head)
                if head[4:8]==b'ftyp' and b'moov' not in head:
                    start=max(0,size-(9500000 if larger else 3200000))
                    out.seek(start)
                    out.write(fetch(url,start,size-start)[1])
            run=subprocess.run(['ffmpeg','-nostdin','-v','error','-protocol_whitelist','file','-threads','2','-i',str(clip),
                '-map','0:V:0','-an','-frames:v','3','-f','framemd5','-'],capture_output=True,timeout=15)
            status='decoded' if sum(x.startswith(b'0,') for x in run.stdout.splitlines())>=3 else 'unconfirmed'
    except Exception as e:status='HTTP '+str(e.code) if hasattr(e,'code') else type(e).__name__
    return row.rsplit('\t',1)[0]+'\t'+status
if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('titles',type=Path)
    parser.add_argument('--retry',type=Path,help='Retry failed direct links from the previous TSV after any Retry-After period.')
    args=parser.parse_args()
    rows=args.titles.read_text(encoding='utf-8').splitlines()
    assert len(rows)==100 and len({r.split('\t')[1] for r in rows})==100
    previous=args.retry.read_text(encoding='utf-8').splitlines() if args.retry else ['']*len(rows)
    assert len(previous)==len(rows)
    limited=set()
    last={}
    for row,prior in zip(rows,previous):
        prefix,url=row.rsplit('\t',1)
        if prior and prior.rsplit('\t',1)[0]!=prefix:
            raise ValueError('Title set changed. Run again without --retry.')
        host=u.urlparse(url).hostname
        if not url or prior.endswith('\tdecoded'):
            print(prior or prefix+'\tnot-tested',flush=True)
            continue
        if host in limited:
            print(prior or prefix+'\tdeferred',flush=True)
            continue
        interval=10 if host=='upload.wikimedia.org' else 4.5
        if host in last:time.sleep(max(0,interval-(time.monotonic()-last[host])))
        result=check(row,bool(prior))
        last[host]=time.monotonic()
        if result.endswith('\tHTTP 429'):
            limited.add(host)
            print('Rate limit, stopped requests to '+host,file=sys.stderr)
        print(result,flush=True)
