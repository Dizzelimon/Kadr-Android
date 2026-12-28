#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
: "${JSON_JAR:?Set JSON_JAR to org.json json-20240303.jar}"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac -encoding UTF-8 --release 8 -Xlint:-options -cp "$JSON_JAR" -d "$out" app/src/main/java/app/kadr/{SourceCatalog,ServiceRegistry,PlaybackHealth,Segments,Anime,RutubeGate,FilmArchive,Channels,Libria,Studio,ProviderHub,StreamProbe,Program,PlayPlan,Rules,Ids,Guide,CaptionTranslation,Offline,ExtraIndex,VkVideo,CloudApi,CatalogPack,Feed,Profiles,Library,Playlists,AudioChoice,Streams,Finder,Trust,Backup,ArchiveFiles,Downloads}.java test/stubs/android/*/*.java test/{Catalog100,CheckPublishers,AlphaNine,AlphaEight,AlphaSeven,AnimeTest,RutubeTest,AlphaFour,LibriaTest,StudioTest,Eight,Smoke,Checks,SearchTest,LibraryTest,CloudTest,Seven,SevenOne,SevenTwo,SevenTwoOne,DownloadTest}.java
if [[ "${1:-}" == "--catalog100" ]]; then
    umask 077
    java -ea -Xmx360m -cp "$out:$JSON_JAR" app.kadr.Catalog100 >"$out/titles"
    java -ea -Xmx360m -cp "$out:$JSON_JAR" app.kadr.CheckPublishers "$out/titles" >"${2:-publishers.tsv}"
    python3 -B test/check100.py "$out/titles" >"${3:-checks.tsv}"
    exit
fi
for t in AlphaNine AlphaEight AlphaSeven AnimeTest RutubeTest AlphaFour LibriaTest StudioTest Eight SevenTwoOne SevenTwo SevenOne Seven Checks Smoke SearchTest LibraryTest CloudTest DownloadTest;do java -ea -Xmx220m -cp "$out:$JSON_JAR" app.kadr.$t;done
