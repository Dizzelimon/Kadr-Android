"""Refresh a temporary eight-film sample and test the Java parsers. No video downloads."""
from concurrent.futures import ThreadPoolExecutor
import argparse
import json
import os
from pathlib import Path
import subprocess
import tempfile
import urllib.parse
import urllib.request
from urllib.error import HTTPError

ROOT = Path(__file__).resolve().parents[1]
IDS = ("mf-a7d767ed15", "mf-a4f4a71b90", "mf-b7cc12d5b3", "mf-9d6d6658c8",
       "mf-47798524e8", "mf-c22ff79a02", "mf-29e24a6a98", "mf-04adf71b3d")
OLD = "de108b940b59e5e9d361077328ca9201"
NEW = "495d066ddad79728924c601b6dadad9d"


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def request(url):
    client = urllib.request.build_opener(NoRedirect)
    try:
        return client.open(url, timeout=25)
    except HTTPError as exc:
        if exc.code in (301, 302, 307, 308, 403):
            return exc
        raise


def player_routes():
    for kind, kp in (("film", "32898"), ("series", "404900")):
        path = f"/{kind}/{kp}/"
        url = "https://www.kinopoisk.me" + path
        for expected in ("https://fbfind.online" + path, "https://fbfind.online/watch?id=" + kp):
            with request(url) as res:
                assert res.status in (301, 302, 307, 308)
                assert urllib.parse.urljoin(url, res.headers["Location"]) == expected
            url = expected
        with request(url) as res:
            assert res.status == 200 and b"Flicksbar" in res.read(100000)
        print(kind, kp, "Flicksbar page OK")


def run(folder, skip_rutube):
    films = json.loads((ROOT / "app/src/main/assets/catalog.json").read_text())
    pages = {f["id"]: f["source"] for f in films if f["id"] in IDS}
    jobs = {}
    for key in IDS:
        assert pages[key].startswith("https://www.mosfilm.ru/cinema/films/")
        jobs["mos.html" if key == IDS[0] else key + ".html"] = pages[key]
    if not skip_rutube:
        jobs[OLD + ".json"] = "https://rutube.ru/api/video/" + OLD + "/"
        jobs["fresh.json"] = "https://rutube.ru/api/video/" + NEW + "/"

    def fetch(item):
        name, url = item
        with request(url) as res:
            if name.endswith(".json") and res.headers.get_content_type() != "application/json":
                print("SKIP metadata", name, res.status, res.headers.get_content_type())
                return
            assert res.status == 200 or (name == OLD + ".json" and res.status == 403)
            data = res.read(1000001)
            assert len(data) <= 1000000
            (folder / name).write_bytes(data)

    with ThreadPoolExecutor(max_workers=3) as pool:
        list(pool.map(fetch, jobs.items()))
    (folder / "moslist").write_text("".join(f"{key} {pages[key]}\n" for key in IDS[1:]))
    subprocess.run(["bash", "test/run.sh"], cwd=ROOT, check=True,
                   env=dict(os.environ, STUDIO_SAMPLES=str(folder)))


if __name__ == "__main__":
    args = argparse.ArgumentParser()
    args.add_argument("--skip-rutube", action="store_true")
    options = args.parse_args()
    player_routes()
    with tempfile.TemporaryDirectory() as work:
        run(Path(work), options.skip_rutube)
