package app.kadr;

import android.app.DownloadManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class Downloads {
    static final class State {
        final long id, currentBytes, totalBytes;
        final int status;
        State(long id, int status, long currentBytes, long totalBytes) {
            this.id = id;
            this.status = status;
            this.currentBytes = currentBytes;
            this.totalBytes = totalBytes;
        }
        boolean ready() { return status == DownloadManager.STATUS_SUCCESSFUL; }
        boolean failed() { return status == DownloadManager.STATUS_FAILED; }
        int percent() { return totalBytes > 0 ? (int) Math.min(100, currentBytes * 100.0 / totalBytes) : -1; }
        String size(){
            return totalBytes>0?" · "+String.format(Locale.ROOT,"%.1f МБ",totalBytes/1048576d):"";
        }
        String caption() {
            if (ready()) return "Доступно офлайн"+size();
            if (failed()) return "Загрузка прервалась";
            if (status == DownloadManager.STATUS_PAUSED) return "Ожидание сети или Wi-Fi";
            return percent() >= 0 ? "Скачивается · " + percent() + "%" : "Скачивается…";
        }
    }

    private final Context context;
    private final DownloadManager manager;
    private final SharedPreferences prefs;
    Downloads(Context context) {
        this.context = context.getApplicationContext();
        manager = context.getSystemService(DownloadManager.class);
        prefs = Profiles.prefs(context,"kadr-downloads");
    }

    private String key(Library.Film film, Library.Episode episode) { return film.id + ":" + episode.id; }

    private String extension(Library.Episode episode) {
        Uri uri = Uri.parse(episode.url);
        String path = uri.getPath();
        if (!"https".equals(uri.getScheme()) || path == null) return "";
        if(episode.format.matches("mp4|webm|mkv|mov|ogv|m4v"))return "."+episode.format;
        path = path.toLowerCase(Locale.ROOT);
        for (String suffix : new String[]{".mp4", ".webm", ".m4v", ".mkv", ".mov", ".ogv"})
            if (path.endsWith(suffix)) return suffix;
        return "";
    }

    boolean canDownload(Library.Episode episode) { return !extension(episode).isEmpty(); }
    boolean builtIn(Library.Episode episode) { return episode.url.startsWith("asset:"); }

    static boolean rejectedMime(String mime){
        if(mime==null)return false;
        String type=mime.split(";",2)[0].trim().toLowerCase(Locale.ROOT);
        return type.startsWith("text/")||type.startsWith("image/")||type.contains("html")||
            type.contains("json")||type.contains("xml")||type.contains("mpegurl")||type.contains("android.package");
    }
    static State read(Cursor c,long id){
        int status=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
        if(status==DownloadManager.STATUS_SUCCESSFUL&&rejectedMime(c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE))))
            status=DownloadManager.STATUS_FAILED;
        return new State(id,status,c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)));
    }
    State state(Library.Film film, Library.Episode episode) {
        String key = key(film, episode);
        long id = prefs.getLong(key, -1);
        if (id == -1) return null;
        try (Cursor cursor = manager.query(new DownloadManager.Query().setFilterById(id))) {
            if (cursor != null && cursor.moveToFirst()) {
                return read(cursor,id);
            }
        } catch (RuntimeException unavailable) { return null; }
        prefs.edit().remove(key).apply();
        return null;
    }

    List<Library.Episode> entries(Library.Film film) {
        ArrayList<Library.Episode> result = new ArrayList<>();
        for (Library.Episode episode : film.episodes)
            if (builtIn(episode) || prefs.contains(key(film, episode))) result.add(episode);
        return result;
    }

    Uri localUri(Library.Film film, Library.Episode episode) {
        State state = state(film, episode);
        if (state == null || !state.ready()) return null;
        try {
            Uri managed = manager.getUriForDownloadedFile(state.id);
            if (managed != null) return managed;
        } catch (RuntimeException ignored) {}
        try (Cursor cursor = manager.query(new DownloadManager.Query().setFilterById(state.id))) {
            if (cursor == null || !cursor.moveToFirst()) return null;
            String local = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI));
            if (local == null) return null;
            Uri uri = Uri.parse(local);
            java.io.File directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (!"file".equals(uri.getScheme()) || uri.getPath() == null || directory == null) return null;
            java.io.File file = new java.io.File(uri.getPath()).getCanonicalFile();
            return directory.getCanonicalFile().equals(file.getParentFile()) && file.isFile() ? Uri.fromFile(file) : null;
        } catch (java.io.IOException | RuntimeException ignored) { return null; }
    }

    boolean wifi(){return prefs.getBoolean("wifi-only",true);}
    void wifi(boolean value){prefs.edit().putBoolean("wifi-only",value).apply();}
    synchronized boolean start(Library.Film film, Library.Episode episode) {
        String suffix = extension(episode);
        if (suffix.isEmpty()) throw new IllegalArgumentException("Unsupported video URL");
        State existing = state(film, episode);
        if (existing != null && !existing.failed()) return false;
        if (existing != null) remove(film, episode);
        String filename = java.util.UUID.randomUUID() + suffix;
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(episode.url))
            .setTitle(film.series ? film.title + " · " + episode.name : film.title)
            .setDescription("Загрузка в «Кадр»")
            .setAllowedOverRoaming(false)
            .setAllowedNetworkTypes(wifi()?DownloadManager.Request.NETWORK_WIFI:DownloadManager.Request.NETWORK_WIFI|DownloadManager.Request.NETWORK_MOBILE)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, filename);
        prefs.edit().putLong(key(film, episode), manager.enqueue(request)).apply();return true;
    }

    java.util.Map<Long,State> snapshot(){
        java.util.Map<Long,State> result=new java.util.HashMap<>();
        try(Cursor c=manager.query(new DownloadManager.Query())){
            if(c!=null)while(c.moveToNext()){
                long id=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID));
                result.put(id,read(c,id));
            }
        }catch(RuntimeException ignored){}
        return result;
    }
    State cached(java.util.Map<Long,State> records,Library.Film film,Library.Episode e){
        return records.get(prefs.getLong(key(film,e),-1L));
    }
    synchronized void remove(Library.Film film, Library.Episode episode) {
        String key = key(film, episode);
        long id = prefs.getLong(key, -1);
        try { if (id != -1) manager.remove(id); }
        catch (RuntimeException failure) { android.util.Log.w("Kadr", "Unable to remove download", failure); }
        prefs.edit().remove(key).apply();
    }
}
