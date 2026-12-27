"""Opt-in metadata checks against the same channels and AniLibria API used by the app."""
from pathlib import Path
import argparse
import os
import re
import subprocess
import tempfile
import time
import urllib.request
from urllib.parse import quote

ROOT = Path(__file__).resolve().parents[1]
CHANNELS = {
    'br': 'https://smotrim.ru/brand/22965',
    'brs': 'https://smotrim.ru/brand/22965/season-1',
    'brep': 'https://smotrim.ru/video/2299795',
    'war': 'https://smotrim.ru/brand/66486/season-1',
    'war1': 'https://smotrim.ru/video/2316290',
    'dr': 'https://smotrim.ru/brand/63178/season-1',
    'dr2': 'https://smotrim.ru/video/1863273',
    'ntv2': 'https://www.ntv.ru/serial/medvejiy_ugol',
    'ntvep': 'https://www.ntv.ru/serial/medvejiy_ugol/m96440/o714161',
    'ntv3': 'https://www.ntv.ru/serial/Pes',
    'gluhar': 'https://www.ntv.ru/serial/gluhar',
    'g1': 'https://www.ntv.ru/serial/gluhar/m14881/o451056',
    'g2': 'https://www.ntv.ru/serial/gluhar/issues/71940',
}

def rutube():
    # Saved catalog publications and public metadata only. No media or account cookies.
    ids = (
        '0157f87cf119717a8a16da5cbffecf53',
        '1aa033c97e2f77359c63411497a9478f',
        '2a32e9af4a8be0f8505d30fd3be52aeb',
        '2de7ed5fe56b209bc50c4b7499c41bbc',
        '39645a67b17ab33ca2378a9f5086a420',
        '409cc15520e7184dc9a4601c33d6dcc8',
        '4ec7339da93e138663cd16f9bb431e62',
        '57268632b1dc6bd191e40cb3862fc82a',
        '66de52b90e55c530e43c8c62bbd8a7aa',
        '7c67f17f2e8749d7c1bc0fe32ad133a3',
        '8826689d8ac37b03eefaa5cedcf7904a',
        'a4b9a44d98bb2bae9dcbddbc2f878c29',
        'b73a981783a20d3f2f3d68bacc550635',
        'c28f63c301afcf93063660bb686cef3d',
        'd0d1f4b68c12595c698909681b88e86c',
        'ea1e37b188aecb10945277da38544622',
        'ee5e91ee90377d6029163fce6d3574ea',
        'f2a3d365aa96e4d3324f9c4dca5a3008',
    )
    queries = ('Жмурки 2005 фильм','Во все тяжкие 1 сезон 1 серия',
               'Очень странные дела 1 сезон 1 серия','Ванпанчмен 1 сезон 1 серия',
               'Леон 1994 фильм','Интерстеллар 2014 фильм')
    samples = {f'{i}.json':f'https://rutube.ru/api/video/{i}/' for i in ids}
    for k,title in enumerate(queries):
        samples[f'q-{k}.json']='https://rutube.ru/api/search/video/?query='+quote(title)
    return samples

def releases():
    src = ROOT / 'app/src/main/java/app/kadr/Libria.java'
    source = src.read_text('utf-8')
    ids = set(re.findall(r'new Release\("[^"]+",\d+,\d+,\d+,(\d+),',source))
    if not ids:
        raise ValueError('Missing release mappings')
    return {f'{i}.json':f'https://anilibria.top/api/v1/anime/releases/{i}' for i in sorted(ids)}

def voices():
    """Explicit opt-in fetch of public metadata only. No player or video requests."""
    src = (ROOT / 'app/src/main/java/app/kadr/Anime.java').read_text('utf8')
    ids = set(re.findall(r'new Release\("[^"]+",\d+,\d+,\d+,\d+,\d+,(\d+),',src))
    if not ids or '0' in ids:
        raise ValueError('Check AnimeVost mappings')
    sources = {f'avp{i}.json':('https://api.animevost.org/v1/playlist',('id='+i).encode())
               for i in sorted(ids)}
    for release, studios in [(1707,[(22,22),(23,23),(17,17),(29,30),(185,198)]),
                             (12350,[(26,26),(8,64)])]:
        base = 'https://api.anixart.app/episode/'+str(release)
        sources[f't{release}.json']=base
        for studio,host in studios:
            sources[f's{release}_{studio}.json']=f'{base}/{studio}'
            sources[f'e{release}_{studio}_{host}.json']=f'{base}/{studio}/{host}'
    return sources

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--channels',action='store_true')
    parser.add_argument('--anime',action='store_true')
    parser.add_argument('--rutube',action='store_true')
    parser.add_argument('--voices',action='store_true')
    parser.add_argument('--first',action='store_true')
    args=parser.parse_args()
    if not (args.channels or args.anime or args.rutube or args.voices or args.first):
        parser.error('Choose --first, --voices, --channels, --anime and/or --rutube')
    if not os.environ.get('JSON_JAR'):
        parser.error('Set JSON_JAR to an absolute path')
    env=os.environ.copy()
    client=urllib.request.build_opener(NoRedirect)
    with tempfile.TemporaryDirectory() as work:
        sources={}
        if args.first:
            for key, base, slug in [('c0','mosgaz-delo-10-metronom-retro-detektiv','mosgaz-delo-10-metronom'),
                                    ('c8','uchastok-derevenskiy-detektiv','uchastok'),('c20','mosgaz','mosgaz')]:
                sources[key]='https://www.1tv.ru/movies/'+base
                sources[key+'ep']=sources[key]+'/'+slug+'-1-seriya'
            env['FIRST_SAMPLES']=work
        if args.voices:
            sources.update(voices())
            env['VOICE_SAMPLES']=work
        if args.rutube:
            sources.update(rutube())
            env['RT_SAMPLES']=work
        if args.channels:
            sources.update(CHANNELS)
            env['CHANNEL_SAMPLES']=work
        if args.anime:
            sources.update(releases())
            env['LIBRIA_SAMPLES']=work
        for filename,url in sources.items():
            url,body=url if isinstance(url,tuple) else (url,None)
            request=urllib.request.Request(url,data=body,headers={'Accept-Language':'ru-RU,ru;q=0.9'})
            if url.startswith('https://www.1tv.ru/movies/'):
                request.add_header('User-Agent','Kadr/8 Android')
                request.add_header('Accept','text/html,*/*')
            if url.startswith(('https://rutube.ru/','https://api.animevost.org/','https://api.anixart.app/')):
                request.add_header('User-Agent','Kadr/8 Android')
                request.add_header('Accept','application/json')
            with client.open(request,timeout=25) as response:
                data=response.read(2200001)
            if not data or len(data)>2200000:
                raise ValueError(f'Unexpected response for {filename}')
            (Path(work) / filename).write_bytes(data)
            time.sleep(0.65)
        subprocess.run(['bash','test/run.sh'],cwd=ROOT,env=env,check=True)

if __name__=='__main__':
    main()
