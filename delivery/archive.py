"""Reproducible source archive. Work only with an isolated, clean source tree."""
from pathlib import Path
import sys,stat,zipfile
tree=Path(sys.argv[1])
with zipfile.ZipFile(sys.argv[2],"w") as out:
    for p in sorted(tree.rglob("*"),key=lambda path:path.relative_to(tree).as_posix()):
        name=p.relative_to(tree).as_posix()
        if name.split("/")[0]==".git" or p.is_dir():continue
        if p.is_symlink() or p.suffix.lower() in {".p12",".key",".crt",".pem",".apk",".jks",".env",".log",".idsig",".keystore",".class",".pyc"}:
            raise ValueError(name)
        entry=zipfile.ZipInfo(name,(2026,12,28,12,0,0))
        entry.create_system=3
        entry.external_attr=(stat.S_IFREG | (0o755 if p.stat().st_mode & 0o111 else 0o644))<<16
        out.writestr(entry,p.read_bytes())
