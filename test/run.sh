#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
: "${JSON_JAR:?Set JSON_JAR to org.json json-20240303.jar}"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac -encoding UTF-8 --release 8 -Xlint:-options -cp "$JSON_JAR" -d "$out" app/src/main/java/app/kadr/{SourceCatalog,ServiceRegistry,PlaybackHealth,Segments,Anime,RutubeGate,FilmArchive,Channels,Libria,Studio,ProviderHub,StreamProbe,Program,PlayPlan,Rules,Ids,Guide,CaptionTranslation,Offline,ExtraIndex,VkVideo,CloudApi,CatalogPack,Feed,Profiles,Library,Playlists,AudioChoice,Streams,Finder,Trust,Backup,ArchiveFiles,Downloads}.java test/stubs/android/*/*.java test/{AlphaEight,AlphaSeven,AnimeTest,RutubeTest,AlphaFour,LibriaTest,StudioTest,Eight,Smoke,Checks,SearchTest,LibraryTest,CloudTest,Seven,SevenOne,SevenTwo,SevenTwoOne,DownloadTest}.java
for t in AlphaEight AlphaSeven AnimeTest RutubeTest AlphaFour LibriaTest StudioTest Eight SevenTwoOne SevenTwo SevenOne Seven Checks Smoke SearchTest LibraryTest CloudTest DownloadTest;do java -ea -Xmx220m -cp "$out:$JSON_JAR" app.kadr.$t;done
