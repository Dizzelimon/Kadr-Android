package app.kadr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import static app.kadr.Ui.*;

public final class MainActivity extends Activity {
    private static final int SEARCH_PAGE = 2, PAGE_SIZE = 24;
    private static final String[] NAV = {"Главная", "Каталог", "Поиск", "Библиотека"};
    private static final String[] ICONS = {"home", "catalog", "search", "saved"};
    private Library library;
    private Downloads downloads;
    private final android.os.Handler downloadHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final List<Runnable> downloadViews = new ArrayList<>();
    private java.util.Map<Long,Downloads.State> downloadStats=java.util.Collections.emptyMap();
    private final Runnable refreshDownloads = new Runnable() {
        @Override public void run() {
            if(downloadViews.isEmpty()||downloadWorker.isShutdown())return;
            downloadWorker.execute(()->{
                java.util.Map<Long,Downloads.State> states=downloads.snapshot();
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    downloadStats=states;
                    for(Runnable refresh:downloadViews)refresh.run();
                });
            });
            downloadHandler.postDelayed(this,2500);
        }
    };
    private LinearLayout root, body;
    private FrameLayout container;
    private ScrollView scroll;
    private int page, mediaType, myTab=12;
    private int resultPage, searchGeneration;
    private boolean classics, russian, online;
    private int personalPage;
    private final android.os.Handler searchHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService catalogSearch = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService webSearch=java.util.concurrent.Executors.newSingleThreadExecutor();
    private java.util.concurrent.Future<?> webTask;
    private Runnable pendingWeb;
    private Runnable queuedSearch;
    private java.util.concurrent.Future<?> searchTask;
    private Covers covers;
    private String genre = "", query = "", detail;
    private boolean playable, returningFromPlayer;
    private final java.util.Map<String, Integer> scrollPositions = new java.util.HashMap<>();
    private String currentScreen;
    private View nav;
    private boolean ready;
    private final java.util.concurrent.ExecutorService catalogStartup = java.util.concurrent.Executors.newSingleThreadExecutor();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        downloads = new Downloads(this);
        covers=new Covers(this);
        downloadWorker.execute(()->{
            java.util.Map<Long,Downloads.State> items=downloads.snapshot();runOnUiThread(()->downloadStats=items);
        });
        if (state != null) {
            page = state.getInt("page");
            mediaType = state.getInt("type");
            myTab = state.getInt("my");
            genre = state.getString("genre", "");
            query = state.getString("query", "");
            detail = state.getString("detail");
            playable = state.getBoolean("playable");
            classics = state.getBoolean("classic");canSave=state.getBoolean("canSave");
            russian = state.getBoolean("ru"); online = state.getBoolean("online");
            resultPage = state.getInt("resultPage");
        }
        TextView loading = text(this, "Кадр", 40, PAPER, "sans-serif-black");
        loading.setLetterSpacing(-.06f);
        loading.setGravity(Gravity.CENTER);
        loading.setBackgroundColor(BG);
        LinearLayout splash=column(this);splash.setGravity(Gravity.CENTER);splash.setBackgroundColor(BG);
        splash.addView(loading);
        TextView note=text(this,"Открываю каталог…",15,MUTED,"sans-serif");
        note.setGravity(Gravity.CENTER);margin(splash,note,12,-2);
        setContentView(splash);
        catalogStartup.execute(() -> {
            Library loaded = new Library(getApplicationContext());
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                library = loaded;
                if(state==null){
                    page=loaded.prefs.getInt("start",0);
                    String show=getIntent().getStringExtra("show");
                    if(show!=null&&show.matches("[a-zA-Z0-9_-]{1,80}")&&library.find(show)!=null)detail=show;
                    Updates.schedule(this);
                }
                ready = true;
                if(state==null&&loaded.network()&&(loaded.mask()&8)!=0&&loaded.prefs.getBoolean("show-vk",true)&&!loaded.prefs.getBoolean("vk-tried",false)){
                    loaded.prefs.edit().putBoolean("vk-tried",true).apply();
                    updatingVk=true;
                    vkWorker.execute(()->{
                        Updates.vk(loaded);
                        runOnUiThread(()->{
                            updatingVk=false;
                            if(!isDestroyed()&&!isFinishing()&&library==loaded){
                                library=new Library(this);if(page==0&&detail==null)render();
                            }
                        });
                    });
                }
                new Cloud(this).auto(false,()->runOnUiThread(this::refreshCloud));
                render();
                if(state==null && Intent.ACTION_SEND.equals(getIntent().getAction())){
                    String shared=getIntent().getStringExtra(Intent.EXTRA_TEXT);
                    if(shared!=null && shared.length()<=32000){
                        java.util.regex.Matcher url=java.util.regex.Pattern.compile("https://[^\\s<>]+").matcher(shared);
                        StringBuilder links=new StringBuilder();
                        while(url.find())links.append(url.group()).append('\n');
                        if(Rules.RAW.matcher(links.toString().trim()).matches())V7.shared(this,library,links.toString().trim());
                        else if(links.length()>0)readPlaylist(null,links.toString(),false);
                        else toast("В сообщении нет HTTPS-ссылок");
                    }
                }
            });
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("page", page);
        state.putInt("type", mediaType);
        state.putInt("my", myTab);
        state.putString("genre", genre);
        state.putString("query", query);
        state.putString("detail", detail);
        state.putBoolean("playable", playable);
        state.putBoolean("classic", classics);state.putBoolean("canSave",canSave);
        state.putBoolean("ru", russian); state.putBoolean("online", online);
        state.putInt("resultPage", resultPage);
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (returningFromPlayer) {
            returningFromPlayer = false;
            if(library!=null)library.syncPersonal();
            render();
        }
        downloadHandler.removeCallbacks(refreshDownloads);
        if (!downloadViews.isEmpty()) downloadHandler.post(refreshDownloads);
    }

    @Override protected void onPause() {
        super.onPause();
        downloadHandler.removeCallbacks(refreshDownloads);
    }

    private int d(int n) { return dp(this, n); }
    private void margin(LinearLayout column, View view, int top, int height) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, height < 0 ? height : d(height));
        p.topMargin = d(top);
        column.addView(view, p);
    }

    private void render() {
        if (!ready) return;
        if (scroll != null && currentScreen != null) scrollPositions.put(currentScreen, scroll.getScrollY());
        String key = screenKey();
        currentScreen = key;
        cancelSearch();
        downloadHandler.removeCallbacks(refreshDownloads);
        downloadViews.clear();
        nav = null;
        root = column(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff10131a,0xff030304,0xff000000}));
        root.setFocusableInTouchMode(true);
        setContentView(root);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                boolean keyboard = insets.isVisible(WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
                if (nav != null) nav.setVisibility(keyboard ? View.GONE : View.VISIBLE);
                if (body != null) body.setPadding(d(18), d(9), d(18), d(nav != null && !keyboard ? 92 : 24));
            } else {
                view.setPadding(0, 0, 0, 0);
            }
            return insets;
        });
        root.requestApplyInsets();
        renderScreen();
        int previous = scrollPositions.getOrDefault(key, 0);
        if (previous > 0) {
            ScrollView current = scroll;
            current.post(() -> { if (current == scroll) current.scrollTo(0, previous); });
        }
        if (!downloadViews.isEmpty()) downloadHandler.post(refreshDownloads);
    }

    private String screenKey() {
        return detail != null ? detail : page + ":" + mediaType + ":" + genre + ":" + playable
            + ":" + russian + ":" + online + ":" + canSave + ":" + classics + ":" + resultPage + ":" + myTab;
    }

    private void cancelSearch() {
        searchGeneration++;
        if(webTask!=null)webTask.cancel(true);
        if(pendingWeb!=null)searchHandler.removeCallbacks(pendingWeb);
        if (queuedSearch != null) searchHandler.removeCallbacks(queuedSearch);
        if (searchTask != null) searchTask.cancel(true);
    }

    private void renderScreen() {
        Library.Film film = detail == null ? null : library.find(detail);
        if (film == null) detail = null;
        addHeader(film);
        container = new FrameLayout(this);
        root.addView(container, new LinearLayout.LayoutParams(-1, 0, 1));
        scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        container.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        body = column(this);
        body.setPadding(d(18), d(9), d(18), d(film == null ? 92 : 24));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        if (film != null) {
            showDetails(film);
        } else {
            if (page == 0) showHome();
            if (page == 1) showCatalog(false);
            if (page == SEARCH_PAGE) showCatalog(true);
            if (page == 3) showMine();
            addNavigation();
        }
    }

    private void addHeader(Library.Film film) {
        LinearLayout bar = row(this);
        bar.setPadding(d(18), 0, d(18), 0);
        root.addView(bar, new LinearLayout.LayoutParams(-1, d(67)));
        if (film != null) {
            addHeaderIcon(bar, "back", "Назад", v -> { detail = null; render(); });
            TextView label = text(this, film.series ? "Сериал" : "О фильме", 17, PAPER, "sans-serif-medium");
            label.setPadding(d(13), 0, 0, 0);
            bar.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            addHeaderIcon(bar, "saved", library.saved(film) ? "Убрать из списка" : "Добавить в список", v -> {
                library.toggleSaved(film);
                toast(library.saved(film) ? "Добавлено в избранное" : "Убрано из избранного");
                render();
            });
            return;
        }
        Ui.Icon logo = new Ui.Icon(this, "logo", ACCENT);
        logo.setBackground(glass(this, 15));
        bar.addView(logo, new LinearLayout.LayoutParams(d(42), d(42)));
        TextView name = text(this, "Кадр", 32, PAPER, "sans-serif-black");
        name.setLetterSpacing(-.065f);
        name.setPadding(d(10), 0, 0, d(5));
        bar.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        addHeaderIcon(bar,"tune","Настройки",v->settings());
        bar.addView(new View(this),new LinearLayout.LayoutParams(d(9),1));
        addHeaderIcon(bar, "open", "Открыть видео", v -> importMenu());
    }

    private void addHeaderIcon(LinearLayout bar, String icon, String description, View.OnClickListener click) {
        Ui.Icon view = new Ui.Icon(this, icon, ACCENT);
        interactive(view, PANEL, 14);
        view.setContentDescription(description);
        view.setOnClickListener(click);
        view.setFocusable(true);
        bar.addView(view, new LinearLayout.LayoutParams(d(46), d(46)));
    }

    private void addNavigation() {
        LinearLayout dock = row(this);
        dock.setPadding(d(5), d(4), d(5), d(4));
        dock.setBackground(glass(this, 28));
        dock.setElevation(d(6));
        nav = dock;
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, d(58), Gravity.BOTTOM);
        p.setMargins(d(14), 0, d(14), d(10));
        container.addView(dock, p);
        for (int i = 0; i < NAV.length; i++) {
            int index = i;
            LinearLayout cell = column(this);
            cell.setGravity(Gravity.CENTER);
            cell.setContentDescription(NAV[i]);
            cell.setSelected(i == page);
            cell.setFocusable(true);
            interactive(cell, Color.TRANSPARENT, 14);
            cell.setOnClickListener(v -> {
                if (page == index) { scroll.smoothScrollTo(0, 0); return; }
                hideKeyboard();
                page = index;
                resetCatalog();
                render();
            });
            Ui.Icon icon = new Ui.Icon(this, ICONS[i], i == page ? ACCENT : MUTED);
            if (i == page) icon.setBackground(bg(0x38b1c9ff, 14, this));
            cell.addView(icon, new LinearLayout.LayoutParams(d(44), d(42)));
            cell.setTooltipText(NAV[i]);
            dock.addView(cell, new LinearLayout.LayoutParams(0, -1, 1));
        }
    }

    private void showHome() {
        List<Library.Film> rec = library.recommend(null);
        List<Library.Film> ongoing = library.prefs.getBoolean("show-history",true)?library.history(true):new ArrayList<>();
        TextView find=button(this,"⌕   Найти фильм, сериал или актёра",MUTED,PANEL,v->{page=SEARCH_PAGE;resetCatalog();query="";render();});
        find.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        margin(body,find,0,49);
        margin(body,text(this,library.network()?"Каталог  ·  "+library.sources():"Поиск по каталогу устройства",12,MUTED,"sans-serif"),8,-2);
        List<Library.Film> authors=new ArrayList<>();
        for(Library.Film x:library.playable())if(x.director.contains("Алексей Балабанов")&&library.rating(x)>=0)authors.add(x);
        LinearLayout shortcuts=row(this);
        margin(body,shortcuts,12,44);
        shortcuts.addView(button(this,"Удиви меня",PAPER,PANEL,v->{if(!rec.isEmpty())details(rec.get(new java.util.Random().nextInt(rec.size())));}),new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-1,1);right.leftMargin=d(9);
        shortcuts.addView(button(this,"↓  Для поездки",ACCENT,PANEL,v->{page=1;resetCatalog();canSave=true;render();}),right);
        List<Library.Film> plans=new ArrayList<>();
        for(Library.Film f:library.mine())if(library.status(f)==1)plans.add(f);
        Library.Film feature=!rec.isEmpty()?rec.get(0):library.find("kp-41519");
        if ((feature == null || library.rating(feature) < 0) && !rec.isEmpty()) feature = rec.get(0);
        if (!ongoing.isEmpty()) section(body, "Продолжить просмотр", ongoing, false);
        if (feature != null) addHero(feature, ongoing.isEmpty() ? 337 : 291);
        List<Library.Film> rus = new ArrayList<>(), mos = new ArrayList<>(), shows = new ArrayList<>();
        for (Library.Film f : library.playable()) {
            if ((!f.ru && f.parts.isEmpty()) || library.rating(f)<0) continue;
            if(f.ru && !f.episodes.isEmpty()) rus.add(f);
            if(f.ru && !f.parts.isEmpty() && Streams.embedded(f)) (f.series ? shows : mos).add(f);
        }
        rus.remove(feature);
        if(library.feed!=null&&!library.feed.featured.isEmpty())section(body,library.feed.headline,library.editorial(),false);
        section(body,"Для тебя",rec,false);
        if(library.prefs.getBoolean("show-vk",true)){
            List<Library.Film> videos=new ArrayList<>();
            for(Library.Film film:library.playable())if(film.genres.contains("VK Видео")&&library.rating(film)>=0)videos.add(film);
            section(body,"VK Видео",videos,false);
            LinearLayout row=row(this);margin(body,row,10,-2);
            row.addView(button(this,"Все  ·  "+videos.size(),PAPER,PANEL,v->{resetCatalog();genre="VK Видео";page=1;render();}),new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1.65f);lp.leftMargin=d(9);
            row.addView(button(this,"Обновить подборку",ACCENT,PANEL,v->updateVk((TextView)v)),lp);
            margin(body,text(this,"Твои ссылки и открытая лента topfilm2020",12,MUTED,"sans-serif"),8,-2);
        }
        List<Library.Film> studio=new ArrayList<>(),available=new ArrayList<>();
        for(Library.Film f:library.playable()){
            if(f.id.startsWith("studio-")&&library.rating(f)>=0)studio.add(f);
            if(f.id.startsWith("archive7-")&&library.rating(f)>=0)available.add(f);
        }
        section(body,"Из киностудий",studio,false);
        section(body,"Можно скачать",available,false);
        List<Library.Film> fresh=new ArrayList<>();
        for(int i=library.films.size()-1;i>=0&&fresh.size()<24;i--){
            Library.Film f=library.films.get(i);if(f.personal)continue;
            if(!f.genres.contains("Новинки"))break;
            fresh.add(f);
        }
        if(!fresh.isEmpty())section(body,"Новое в каталоге",fresh,false);
        if(!plans.isEmpty())section(body,"Из твоих планов",plans,false);
        if(!ongoing.isEmpty()){
            Library.Film recent=ongoing.get(0);
            section(body,"После «"+recent.title+"»",library.recommend(recent,true),false);
        }
        List<Library.Film> anime=new ArrayList<>();
        for(Library.Film f:library.films)if(f.genres.contains("Аниме")&&library.rating(f)>=0&&(!library.prefs.getBoolean("hide-watched",true)||library.status(f)!=3)){
            anime.add(f);if(anime.size()==12)break;
        }
        section(body,"Аниме",anime,true);
        section(body,"Кино Балабанова",authors,false);
        section(body,"Сериалы на русском",shows,true);
        section(body,"Фильмы на русском",mos,true);
        section(body, "С русским звуком в файле", rus, false);

        LinearLayout picks=column(this);margin(body,picks,0,-2);
        suggest(picks,null);
        List<Library.Film> series = new ArrayList<>();
        List<Library.Film> shortFilms = new ArrayList<>();
        for (Library.Film film : rec) {

            if (film.minutes > 0 && film.minutes < 15 && !film.series && !film.episodes.isEmpty()) shortFilms.add(film);
        }
        for(Library.Film f:library.playable())if(f.series&&!f.episodes.isEmpty())series.add(f);
        if (!series.isEmpty()) section(body, "Сериалы для загрузки", series, false);
        List<Library.Film> cinema = new ArrayList<>();
        List<Library.Film> television = new ArrayList<>();
        for (Library.Film film : library.classics()) {
            if (film.series) {if(television.size()<12)television.add(film);}
            else if(cinema.size()<12)cinema.add(film);
            if(cinema.size()>=12&&television.size()>=12)break;
        }
        section(body, "Легендарные сериалы", television, true);
        section(body, "Классика кино", cinema, true);
        if (!shortFilms.isEmpty()) section(body, "На короткий вечер", shortFilms, false);
        if (rec.isEmpty()) empty(body, "Здесь появится кино", "Открой видео с устройства или добавь прямую ссылку.", this::importMenu);
    }

    private final java.util.concurrent.ExecutorService vkWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private boolean updatingVk;
    private void updateVk(TextView button){
        if(updatingVk){toast("Уже проверяем подборку");return;}
        updatingVk=true;button.setEnabled(false);button.setText("Проверяем VK…");
        vkWorker.execute(()->{
            String note=Updates.vk(library);
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                updatingVk=false;library=new Library(this);render();toast(note);
            });
        });
    }
    private void addHero(Library.Film film, int height) {
        FrameLayout hero = art(film, 30);
        margin(body, hero, 15, height);
        View overlay = new View(this);
        overlay.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x00101011, 0x16101011, 0xdd070707, 0xff050505}));
        hero.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        hero.setOnClickListener(v -> details(film));
        LinearLayout badgeRow = row(this);
        TextView badge = text(this, film.dub ? "  RU   /   Две дорожки   ·   Офлайн  " : "  Выбор для тебя  ", 12, PAPER, "sans-serif-medium");
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(glass(this, 14));
        badgeRow.addView(badge, new LinearLayout.LayoutParams(-2, d(30)));
        FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        badgeParams.setMargins(d(16), d(15), 0, 0);
        hero.addView(badgeRow, badgeParams);
        LinearLayout content = column(this);
        FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        bottom.setMargins(d(17), 0, d(17), d(17));
        hero.addView(content, bottom);
        TextView title = text(this, film.title, 37, PAPER, "sans-serif-black");
        title.setLetterSpacing(-.035f);
        title.setMaxLines(2);
        content.addView(title);
        margin(content, text(this, metadata(film), 13, 0xffded9e2, "sans-serif-medium"), 7, -2);
        LinearLayout actions = row(this);
        margin(content, actions, 15, -2);
        TextView play = button(this, "▶   "+WatchUi.label(this,library,film,PlayPlan.initial(this,library,film)), INK, ACCENT,
            v -> WatchUi.launch(this,film,PlayPlan.initial(this,library,film),null));
        actions.addView(play, new LinearLayout.LayoutParams(0, d(47), 1));
        TextView more = button(this, "Подробнее", PAPER, PANEL, v -> details(film));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, d(47));
        p.leftMargin = d(9);
        actions.addView(more, p);
    }

    private FrameLayout art(Library.Film film,int radius){return covers.view(film,radius,false);}

    @Override protected void onDestroy() {
        cancelSearch();
        webSearch.shutdownNow();
        catalogSearch.shutdownNow();
        catalogStartup.shutdownNow();vkWorker.shutdownNow();
        downloadHandler.removeCallbacksAndMessages(null);
        downloadWorker.shutdown();
        covers.close();
        super.onDestroy();
    }

    private String rating(Library.Film film) {
        if (film.criticsPercent > 0) return film.criticsPercent + "% · RT";
        return "★ " + String.format(java.util.Locale.ROOT, "%.1f", film.publicRating).replace('.', ',');
    }

    private String metadata(Library.Film film) {
        List<String> parts = new ArrayList<>();
        if (film.year > 0) parts.add(String.valueOf(film.year));
        if (film.series && !film.episodes.isEmpty()) parts.add(film.episodes.size() + " эп.");
        else if(film.series){
            int count=Guide.count(this,film);
            if(count>1)parts.add(count+" эп.");
        }else if(film.parts.size()>1)parts.add(film.parts.size()+" ч.");
        if (film.publicRating > 0 || film.criticsPercent > 0) parts.add(rating(film));
        if (!film.series && film.minutes > 0) parts.add(film.minutes + " мин");
        if (!film.genres.isEmpty()) parts.add(film.genres.get(0));
        if (film.ru) parts.add(film.dub ? "RU · синтез" : "RU");
        if (film.personal) parts.add(film.episodes.isEmpty()&&!Streams.embedded(film)?"Закладка":"Моё видео");
        return String.join("  ·  ", parts);
    }

    private void section(LinearLayout into, String title, List<Library.Film> films, boolean catalogLink) {
        if (films.isEmpty()) return;
        LinearLayout heading = row(this);
        TextView label = text(this, title, 24, PAPER, "sans-serif-black");
        label.setLetterSpacing(-.035f);
        heading.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        if (catalogLink) {
            TextView all = button(this, "Все  ›", ACCENT, PANEL, v -> {
                resetCatalog();
                page = 1;
                russian = title.equals("Фильмы на русском") || title.equals("Сериалы на русском");
                online = title.equals("Фильмы на русском") || title.equals("Сериалы на русском");
                playable = title.equals("В плеере") || title.equals("С русским звуком в файле");
                classics = !playable && !online;
                mediaType = title.equals("Легендарные сериалы") ? 2 : title.equals("Классика кино") ? 1 : 0;
                if(online) mediaType=title.equals("Фильмы на русском")?1:2;
                if(title.equals("Аниме"))genre="Аниме";
                render();
            });
            heading.addView(all);
        }
        margin(into, heading, 20, -2);
        HorizontalScrollView rail = new HorizontalScrollView(this);
        rail.setHorizontalScrollBarEnabled(false);
        margin(into, rail, 11, -2);
        LinearLayout cards = row(this);
        cards.setGravity(Gravity.TOP);
        rail.addView(cards);
        for (Library.Film film : films.subList(0, Math.min(12, films.size()))) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(d(134), -2);
            p.rightMargin = d(11);
            cards.addView(card(film, 197), p);
        }
    }

    private View card(Library.Film film, int height) {
        LinearLayout card = column(this);
        card.setFocusable(true);
        card.setContentDescription(film.title);
        card.setOnClickListener(v -> details(film));
        FrameLayout frame = art(film, 15);
        frame.setOnClickListener(v -> details(film));
        margin(card, frame, 0, height);
        if(!film.personal||!film.episodes.isEmpty()||Streams.embedded(film)){
            String kind=film.episodes.isEmpty()&&!Streams.embedded(film)?"Поиск":"▶";
            boolean stored=!film.episodes.isEmpty()&&downloads.entries(film).stream().anyMatch(e->{
                Downloads.State state=downloads.cached(downloadStats,film,e);
                return downloads.builtIn(e)||state!=null&&state.ready();
            });
            TextView marker=text(this, (stored?"Офлайн":kind) + (film.ru && kind.equals("▶") ? "  RU" : ""),11,film.ru ? INK : PAPER,"sans-serif-medium");
            marker.setPadding(d(8),d(5),d(8),d(5));
            marker.setBackground(bg(film.ru?ACCENT:0xc0111111,10,this));
            FrameLayout.LayoutParams slot=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.START);
            slot.setMargins(d(8),d(8),0,0); frame.addView(marker,slot);
        }
        if (film.series || film.minutes > 0 || film.criticsPercent > 0 || film.publicRating>0) {
            TextView badge = text(this, film.publicRating > 0 || film.criticsPercent > 0 ? rating(film) : film.series ? "Сериал" : film.minutes + " мин", 10, PAPER, "sans-serif-medium");
            badge.setPadding(d(7), d(5), d(7), d(5));
            badge.setBackground(glass(this, 9));
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            p.setMargins(d(7), 0, 0, d(7));
            frame.addView(badge, p);
        }
        if (!film.episodes.isEmpty()) {
            Library.Episode episode = film.episodes.get(library.resume(film));
            int position = library.position(film, episode);
            int duration = library.duration(film, episode);
            if (position > 0 && duration > 0) {
                ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                progress.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
                progress.setMax(duration);
                progress.setProgress(position);
                frame.addView(progress, new FrameLayout.LayoutParams(-1, d(5), Gravity.BOTTOM));
            }
        }
        TextView name = text(this, film.title, 15, PAPER, "sans-serif-medium");
        name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        margin(card, name, 8, -2);
        if(film.episodes.isEmpty()&&library.status(film)>0){
            android.content.SharedPreferences web=Profiles.web(this);
            String key=film.id+"."+lastPart(film)+"."+web.getInt("season:"+film.id,0)+"."+web.getInt("episode:"+film.id,0);
            int pos=web.getInt("time:"+key,0),len=web.getInt("length:"+key,0);
            if(pos>0&&len>0){
                ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
                progress.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
                progress.setMax(len);progress.setProgress(pos);
                frame.addView(progress,new FrameLayout.LayoutParams(-1,d(5),Gravity.BOTTOM));
            }
        }
        String line = film.year == 0 ? (film.personal ? "Моё видео" : film.producer) : film.year + (film.genres.isEmpty() ? "" : "  ·  " + film.genres.get(0));
        int state=library.status(film);
        if(state>0||library.stars(film)>0)line=(state>0?Library.LABELS[state]:"")+(library.stars(film)>0?"   ★ "+library.stars(film):"");
        margin(card, text(this, line, 11, MUTED, "sans-serif"), 5, -2);
        return card;
    }

    private void title(String value) {
        TextView heading = text(this, value, 34, PAPER, "sans-serif-black");
        heading.setLetterSpacing(-.04f);
        margin(body, heading, 4, -2);
    }

    private void showCatalog(boolean searching) {
        title(searching ? "Поиск" : "Каталог");
        if (!searching) margin(body, text(this, String.format(java.util.Locale.forLanguageTag("ru"),"%,d карточек   ·   ▶  Есть источник",library.films.size()), 14, MUTED, "sans-serif"), 6, -2);
        EditText field = null;
        if (searching) {
            field = new EditText(this);
            field.setSingleLine();
            field.setTextColor(PAPER);
            field.setHintTextColor(MUTED);
            field.setTextSize(16);
            field.setPadding(d(16), 0, d(12), 0);
            field.setBackground(glass(this, 18));
            field.setHint("Название, актёр или ссылка Кинопоиска");
            field.setText(query);
            field.setSelection(field.length());
            field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
            field.setOnEditorActionListener((v,id,event) -> { hideKeyboard(); return true; });
            margin(body, field, 15, 51);
        }
        if(searching){
            String pref=library.preferred();
            String mode=library.network()?(pref.equals("vk")?"Сначала VK Видео":pref.equals("yt")?"Сначала YouTube":pref.equals("rt")?"Сначала RUTUBE":pref.equals("ia")?"Сначала архив":"Все источники"):"Только каталог";
            margin(body,button(this,mode+"   ·   Настроить",ACCENT,PANEL,v->searchOptions()),9,43);
            if(library.network())margin(body,text(this,"Поиск в сети · "+library.sources()+". Фильтры ниже действуют на каталог.",12,MUTED,"sans-serif"),7,-2);
        }
        HorizontalScrollView filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        margin(body, filterScroll, 15, -2);
        LinearLayout filters = row(this);
        filterScroll.addView(filters);
        LinearLayout grid = column(this);
        addChip(filters, "На русском", russian, () -> { resultPage = 0; russian=!russian; render(); });
        addChip(filters,"Аниме",genre.equals("Аниме"),()->{genre=genre.equals("Аниме")?"":"Аниме";resultPage=0;render();});
        addChip(filters,"Можно скачать",canSave,()->{resultPage=0;canSave=!canSave;online=false;render();});
        addChip(filters, "В плеере", playable, () -> { resultPage = 0; online=false; playable = !playable; render(); });
        addChip(filters, "Площадки", online, () -> { resultPage = 0; playable=false; canSave=false;online=!online; render(); });
        addChip(filters, "Классика", classics, () -> { resultPage = 0; classics = !classics; render(); });
        addChip(filters, "Всё", mediaType == 0, () -> { resultPage = 0; mediaType = 0; render(); });
        addChip(filters, "Фильмы", mediaType == 1, () -> { resultPage = 0; mediaType = 1; render(); });
        addChip(filters, "Сериалы", mediaType == 2, () -> { resultPage = 0; mediaType = 2; render(); });
        HorizontalScrollView genreScroll = new HorizontalScrollView(this);
        genreScroll.setHorizontalScrollBarEnabled(false);
        margin(body, genreScroll, 9, -2);
        LinearLayout genreRow = row(this);
        genreScroll.addView(genreRow);
        addChip(genreRow, "Все жанры", genre.isEmpty(), () -> { resultPage = 0; genre = ""; render(); });
        for (String tag : library.genres()) {
            addChip(genreRow, tag, genre.equals(tag), () -> { resultPage = 0; genre = tag.equals(genre) ? "" : tag; render(); });
        }
        if (!genre.isEmpty()) genreScroll.post(() -> {
            for (int i = 0; i < genreRow.getChildCount(); i++) {
                TextView chip = (TextView) genreRow.getChildAt(i);
                if (genre.contentEquals(chip.getText())) genreScroll.scrollTo(chip.getLeft(), 0);
            }
        });
        margin(body, grid, 18, -2);
        results(grid, searching);
        if (field != null) field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = s.toString();grid.removeAllViews();
                resultPage = 0;
                cancelSearch();
                queuedSearch = () -> results(grid, true);
                searchHandler.postDelayed(queuedSearch, 190);
            }
            public void afterTextChanged(Editable e) {}
        });
    }

    private void addChip(LinearLayout row, String label, boolean active, Runnable action) {
        TextView chip = button(this, label, active ? INK : MUTED, active ? ACCENT : PANEL, v -> action.run());
        chip.setSelected(active);
        chip.setMinHeight(0);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, d(37));
        p.rightMargin = d(7);
        row.addView(chip, p);
    }

    private void resetCatalog() {
        genre = "";
        mediaType = 0;
        resultPage = 0;
        playable = false;
        classics = russian = online = canSave = false;
    }

    private void results(LinearLayout grid, boolean searching) {
        cancelSearch();
        final int generation = searchGeneration, type = mediaType, requestedPage = resultPage;
        final String category = genre;
        final boolean downloadable=canSave, video = playable, marked = classics, ru=russian, platforms=online;
        final String term=searching?query:"";
        if(searching && Rules.RAW.matcher(term.trim()).matches()){
            grid.removeAllViews();
            margin(grid,button(this,"▶   Открыть по ссылке Кинопоиска",INK,ACCENT,v->{hideKeyboard();V7.shared(this,library,term.trim());}),0,54);
            return;
        }
        final Library.Search search = new Library.Search(term);
        final boolean extended=searching&&!downloadable&&!video&&!ru&&!platforms&&library.prefs.getBoolean("discover",true);
        final List<Library.Film> source = new ArrayList<>(library.films);
        if (grid.getChildCount() == 0) margin(grid, text(this, "Загрузка каталога…", 14, MUTED, "sans-serif"), 5, -2);
        searchTask = catalogSearch.submit(() -> {
            List<List<Library.Film>> ranks = new ArrayList<>();
            for (int i = 0; i < 5; i++) ranks.add(new ArrayList<>());
            for (Library.Film film : source) {
                if (Thread.currentThread().isInterrupted()) return;
                if(downloadable&&!Offline.attached(film)&&(film.episodes.isEmpty()||film.episodes.stream().noneMatch(downloads::canDownload)))continue;
                if(ru && !film.ru || platforms && !Streams.embedded(film)) continue;
                if (type == 1 && film.series || type == 2 && !film.series) continue;
                if (video && film.episodes.isEmpty() && !Streams.embedded(film) || marked && !film.classic) continue;
                if (!category.isEmpty() && !film.genres.contains(category)) continue;
                int rank = search.rank(film);
                if (rank >= 0) ranks.get(rank).add(film);
            }
            if(extended&&!Thread.currentThread().isInterrupted())ExtraIndex.extend(getApplicationContext(),term,ranks,type,category,marked);
            List<Library.Film> found = new ArrayList<>();
            for (List<Library.Film> rank : ranks) found.addAll(rank);
            runOnUiThread(() -> {
                if (generation != searchGeneration || isDestroyed()) return;
                showResultPage(grid, found, requestedPage, searching);
                int savedPosition = scrollPositions.getOrDefault(currentScreen, 0);
                if (savedPosition > 0 && !(getCurrentFocus() instanceof EditText)) {
                    ScrollView active = scroll;
                    active.post(() -> { if (active == scroll) active.scrollTo(0, savedPosition); });
                }
            });
        });
    }

    private void showResultPage(LinearLayout grid, List<Library.Film> matches, int requestedPage, boolean searching) {
        grid.removeAllViews();
        if(searching && query.trim().length()>=2 && library.network()&&!canSave){
            LinearLayout slot=column(this);margin(grid,slot,0,-2);
            Library.Film exactMatch=null;
            if(!matches.isEmpty()&&!matches.get(0).series&&new Library.Search(query).rank(matches.get(0))==0)exactMatch=matches.get(0);
            searchVideo(slot,query,exactMatch,searchGeneration);
            margin(grid,text(this,"В каталоге  ·  "+matches.size(),16,PAPER,"sans-serif-medium"),15,37);
        }
        if (matches.isEmpty()) {
            empty(grid, "В каталоге совпадений нет", "Измени запрос или сбрось фильтры.", () -> {
                resetCatalog(); query = ""; render();
            });
            return;
        }
        int pages = (matches.size() + PAGE_SIZE - 1) / PAGE_SIZE;
        int current = Math.max(0, Math.min(requestedPage, pages - 1));
        int start = current * PAGE_SIZE, end = Math.min(start + PAGE_SIZE, matches.size());
        grid(grid, matches.subList(start, end));
        if (pages <= 1) return;
        LinearLayout controls = row(this);
        margin(grid, controls, 17, 48);
        if (current > 0) controls.addView(button(this, "‹ Назад", ACCENT, PANEL, v ->
            changePage(grid, matches, current - 1, searching)));
        TextView counter = text(this, (current + 1) + " / " + pages, 13, MUTED, "sans-serif-medium");
        counter.setGravity(Gravity.CENTER);
        controls.addView(counter, new LinearLayout.LayoutParams(0, -1, 1));
        if (current + 1 < pages) controls.addView(button(this, "Далее ›", ACCENT, PANEL, v ->
            changePage(grid, matches, current + 1, searching)));
    }

    private void changePage(LinearLayout grid, List<Library.Film> items, int index, boolean searching) {
        cancelSearch();resultPage = index;
        currentScreen = screenKey();
        showResultPage(grid, items, index, searching);
        scroll.scrollTo(0, 0);
    }

    private void grid(LinearLayout into, List<Library.Film> films) {
        int custom=library.prefs.getInt("grid",0);
        int count = custom==2||custom==3?custom:getResources().getConfiguration().screenWidthDp >= 625 ? 3 : 2;
        for (int start = 0; start < films.size(); start += count) {
            LinearLayout line = row(this);
            line.setGravity(Gravity.TOP);
            margin(into, line, start == 0 ? 0 : 18, -2);
            for (int offset = 0; offset < count; offset++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
                if (offset != 0) p.leftMargin = d(11);
                line.addView(start + offset < films.size() ? card(films.get(start + offset), Math.min(345, (getResources().getConfiguration().screenWidthDp-50)*3/(2*count))) : new View(this), p);
            }
        }
    }

    private String collection="";
    private boolean canSave;
    private void openCloud(String id){
        startActivityForResult(new Intent(this,CloudActivity.class).putExtra("edit",id),607);
    }
    private void refreshCloud(){
        if(isDestroyed()||isFinishing()||catalogStartup.isShutdown())return;
        catalogStartup.execute(()->{
            Library updated=new Library(getApplicationContext());
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                library=updated;
                if(detail!=null&&library.find(detail)==null)detail=null;
                if(page!=SEARCH_PAGE)render();
            });
        });
    }
    @Override protected void onStop(){
        super.onStop();
        if(ready&&!isChangingConfigurations())new Cloud(this).auto(true,null);
    }
    private void showMine() {
        title("Библиотека");
        List<Library.Film> mine=library.mine();
        int[] counts=new int[Library.LABELS.length];
        int favorites=0,rated=0;
        java.util.Set<String> shelves=new java.util.TreeSet<>();
        for(Library.Film f:mine){
            counts[library.status(f)]++;
            if(library.saved(f))favorites++;
            if(library.stars(f)>0)rated++;
            if(!library.shelf(f).isEmpty())shelves.add(library.shelf(f));
        }
        long min=library.watchTime()/60;
        LinearLayout info=column(this);info.setBackground(glass(this,22));info.setPadding(d(16),d(16),d(16),d(12));
        margin(body,info,12,-2);
        info.addView(text(this,counts[3]+"  просмотрено    ·    "+counts[1]+"  в планах",16,PAPER,"sans-serif-medium"));
        margin(info,text(this,min/60+" ч "+min%60+" мин просмотра    ·    Оценок "+rated,13,MUTED,"sans-serif"),8,-2);
        LinearLayout quick=row(this);margin(info,quick,13,43);
        quick.addView(button(this,"↓   Загрузки",INK,ACCENT,v->openShelf(3)),new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout.LayoutParams end=new LinearLayout.LayoutParams(0,-1,1);end.leftMargin=d(8);
        quick.addView(button(this,"Настройки",PAPER,PANEL,v->settings()),end);
        Cloud cloud=new Cloud(this);
        margin(info,button(this,cloud.active()?cloud.admin()?"Облако  ·  Кадр Admin   ›":"Облако  ·  Мой профиль   ›":"Кадр Облако   ›",ACCENT,PANEL,v->openCloud("")),9,47);
        String[] names={"Избранное","История","Мои видео","Загрузки","В планах","Смотрю","Просмотрено","На паузе","Брошено","Пересматриваю","Коллекции","Оценки","Все","Календарь"};
        int[] order={12,5,4,6,0,10,3,13,7,8,9,11,1,2};
        HorizontalScrollView tabsScroll=new HorizontalScrollView(this);tabsScroll.setHorizontalScrollBarEnabled(false);
        margin(body,tabsScroll,16,-2);LinearLayout tabs=row(this);tabsScroll.addView(tabs);
        for(int tab:order){
            String suffix=tab>=4&&tab<=9?"  "+counts[tab-3]:tab==0?"  "+favorites:"";
            addChip(tabs,names[tab]+suffix,tab==myTab,()->openShelf(tab));
            if(tab==myTab){
                View active=tabs.getChildAt(tabs.getChildCount()-1);
                tabsScroll.post(()->tabsScroll.scrollTo(Math.max(0,active.getLeft()-d(16)),0));
            }
        }
        if(myTab==3){showDownloads();return;}
        if(myTab==13){calendar(mine);return;}
        List<Library.Film> films=new ArrayList<>();
        if(myTab==10&&!shelves.isEmpty()){
            if(!shelves.contains(collection))collection=shelves.iterator().next();
            margin(body,button(this,collection+"   ▾",ACCENT,PANEL,v->{
                String[] values=shelves.toArray(new String[0]);
                new AlertDialog.Builder(this).setTitle("Мои коллекции").setItems(values,(d,n)->{collection=values[n];openShelf(10);}).show();
            }),13,45);
        }
        if(myTab==1)films.addAll(library.history(false));
        else for(Library.Film film:mine){
            boolean saved=library.saved(film);
            int status=library.status(film);
            boolean custom=!library.shelf(film).isEmpty();
            if(myTab==0&&saved||myTab==2&&film.personal||myTab>=4&&myTab<=9&&status==myTab-3||
                myTab==10&&custom&&collection.equals(library.shelf(film))||myTab==11&&library.stars(film)>0||
                myTab==12&&(saved||custom||status>0||library.stars(film)>0||film.personal))films.add(film);
        }
        if(myTab==11)films.sort((x,y)->Integer.compare(library.stars(y),library.stars(x)));
        if(myTab==2)margin(body,button(this,"＋   Добавить видео",INK,ACCENT,v->importMenu()),14,45);
        LinearLayout cards=column(this);margin(body,cards,16,-2);
        if(films.isEmpty()){
            String note=myTab==10?"В карточке нажми «Коллекция» и придумай название.":myTab==1?"Здесь появятся запущенные фильмы и серии.":"Открой фильм или сериал и нажми «В библиотеку». Можно выбрать статус, поставить оценку и собрать свою коллекцию.";
            empty(cards,"Пока пусто",note,()->{page=1;resetCatalog();render();});
        }else{
            int last=(films.size()-1)/PAGE_SIZE,selected=Math.min(personalPage,last);
            grid(cards,films.subList(selected*PAGE_SIZE,Math.min(films.size(),(selected+1)*PAGE_SIZE)));
            if(last>0){
                LinearLayout pages=row(this);
                if(selected>0)pages.addView(button(this,"‹ Назад",ACCENT,PANEL,v->{personalPage=selected-1;scroll.scrollTo(0,0);render();}));
                TextView n=text(this,(selected+1)+" / "+(last+1),14,MUTED,"sans-serif");
                n.setGravity(Gravity.CENTER);
                pages.addView(n,new LinearLayout.LayoutParams(0,-2,1));
                if(selected<last)pages.addView(button(this,"Далее ›",ACCENT,PANEL,v->{personalPage=selected+1;scroll.scrollTo(0,0);render();}));
                margin(cards,pages,16,48);
            }
        }
    }
    private void openShelf(int index){detail=null;page=3;myTab=index;personalPage=0;render();}
    private void shelfButtons(Library.Film film){
        int state=library.status(film);
        margin(body,button(this,(state==0?"＋   В библиотеку":"✓   "+Library.LABELS[state])+"   ▾",PAPER,PANEL,v->{
            new AlertDialog.Builder(this).setTitle("Статус просмотра").setSingleChoiceItems(Library.LABELS,state,(dlg,n)->{
                library.status(film,n);dlg.dismiss();render();
            }).show();
        }),9,47);
        LinearLayout tools=row(this);margin(body,tools,8,44);
        int score=library.stars(film);
        tools.addView(button(this,score==0?"☆   Оценить":"★   "+score+" / 10",ACCENT,PANEL,v->{
            String[] options=new String[11];options[0]="Снять оценку";
            for(int k=1;k<=10;k++)options[k]="★   "+k;
            new AlertDialog.Builder(this).setTitle("Моя оценка").setSingleChoiceItems(options,score,(dlg,n)->{library.stars(film,n);dlg.dismiss();render();}).show();
        }),new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-1,1);right.leftMargin=d(8);
        String name=library.shelf(film);
        TextView choose=button(this,name.isEmpty()?"Коллекция":name,ACCENT,PANEL,v->{
            java.util.TreeSet<String> existing=new java.util.TreeSet<>();
            for(Library.Film f:library.mine())if(!library.shelf(f).isEmpty())existing.add(library.shelf(f));
            List<String> rows=new ArrayList<>(existing);rows.add("＋   Новая коллекция");rows.add("Убрать из коллекции");
            new AlertDialog.Builder(this).setTitle("Коллекция").setItems(rows.toArray(new String[0]),(dlg,n)->{
                if(n==existing.size()){
                    EditText field=new EditText(this);field.setSingleLine();field.setHint("Например, с друзьями");
                    field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(45)});
                    new AlertDialog.Builder(this).setTitle("Новая коллекция").setView(field).setNegativeButton("Отмена",null)
                        .setPositiveButton("Сохранить",(x,y)->{String value=field.getText().toString().trim();if(!value.isEmpty()){library.shelf(film,value);render();}}).show();
                }else{library.shelf(film,n<existing.size()?rows.get(n):"");render();}
            }).show();
        });choose.setSingleLine();choose.setEllipsize(android.text.TextUtils.TruncateAt.END);tools.addView(choose,right);
    }
    private void calendar(List<Library.Film> mine){
        int total=0;for(Library.Film f:mine)if(Updates.tracked(library,f))total++;
        if(total==0){empty(body,"Календарь серий","Добавь в библиотеку сериал из TVmaze. Здесь появятся даты эфира.",()->{page=1;resetCatalog();mediaType=2;render();});return;}
        LinearLayout slot=column(this);margin(body,slot,13,-2);
        margin(slot,text(this,"Сверяем даты с TVmaze…",13,MUTED,"sans-serif"),9,-2);
        int version=searchGeneration;
        catalogStartup.execute(()->{
            List<Updates.Air> dates=Updates.calendar(this,new Library(getApplicationContext()),false);
            runOnUiThread(()->{
                if(isDestroyed()||version!=searchGeneration)return;
                slot.removeAllViews();
                margin(slot,text(this,dates.isEmpty()?"Нет дат в кэше. Возможно, ещё нет расписания или отсутствует связь.":"TVmaze  ·  Даты эфира, включая прошлую неделю. Доступность видео зависит от источника.",13,MUTED,"sans-serif"),8,-2);
                int max=80;
                for(Updates.Air a:dates){
                    if(max--==0)break;
                    margin(slot,text(this,a.date+"   ·   "+a.label(),13,ACCENT,"sans-serif-medium"),16,-2);
                    margin(slot,button(this,a.film.title,PAPER,PANEL,v->details(a.film)),6,47);
                }
            });
        });
    }
    private void refreshCatalog(){
        toast("Проверяем новые сериалы TVmaze");
        catalogStartup.execute(()->{
            try{
                int added=Updates.refresh(library);Library updated=new Library(getApplicationContext());
                runOnUiThread(()->{if(!isDestroyed()){library=updated;render();toast(added==0?"Новых карточек пока нет":"Новых сериалов · "+added);}});
            }catch(Exception e){runOnUiThread(()->toast("Не удалось обновить каталог"));}
        });
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==98&&(results.length==0||results[0]!=0)){
            library.prefs.edit().putBoolean("notify",false).apply();Updates.schedule(this);toast("Уведомления отключены");
        }
    }
    private void settings(){openSettings(0);}
    private void openSettings(int tab){startActivityForResult(new Intent(this,SettingsActivity.class).putExtra("tab",tab),708);}
    private void dataOptions(){
        new AlertDialog.Builder(this).setTitle("Данные приложения").setItems(new String[]{"Сохранить библиотеку в JSON","Восстановить из JSON","Обновить каталог сериалов","Вернуть скрытые источники","О приложении и данных"},(dlg,n)->{
            if(n==4){
                new AlertDialog.Builder(this).setTitle("Кадр 8.0.0 · Alpha 10").setMessage("«Кадр» воспроизводит файлы и открытые видеопотоки в Media3. Для видео площадок используются встроенные плееры RUTUBE, YouTube и VK. Идентификаторы и часть русских названий получены из Wikidata (CC0).\n\nДанные и расписание сериалов получены от TVmaze по лицензии CC BY-SA 4.0. В карточках есть ссылки на оригиналы.\n\nЛичный индекс IMDb. Information courtesy of IMDb (https://www.imdb.com). Used with permission. Только для личного некоммерческого использования.\n\nДля подбора видео приложение отправляет запросы на выбранные площадки — VK Видео, YouTube, RUTUBE и Internet Archive. Отправку можно отключить в настройках источников. При входе в профиль списки, оценки и прогресс синхронизируются с Firebase. Гостевые данные хранятся на устройстве.\n\nПлеер файлов использует AndroidX Media3, Kotlin и Guava. Тексты лицензий входят в пакет приложения.")
                    .setPositiveButton("Закрыть",null).setNegativeButton("TVmaze",(d,k)->openExternal("https://www.tvmaze.com/api"))
                    .setNeutralButton("CC BY-SA",(d,k)->openExternal("https://creativecommons.org/licenses/by-sa/4.0/")).show();
                return;
            }
            if(n==3){library.restoreSources();toast("Источники восстановлены");return;}
            if(n==2){refreshCatalog();return;}
            String msg="Копия включает статусы, коллекции, оценки и прогресс. Видео и ссылки в неё не входят."+(n==1?" Для совпавших записей будут применены значения из файла.":"");
            new AlertDialog.Builder(this).setMessage(msg).setNegativeButton("Отмена",null).setPositiveButton("Выбрать файл",(q,k)->{
                Intent i=new Intent(n==0?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(n==0?"application/json":"*/*");
                if(n==0)i.putExtra(Intent.EXTRA_TITLE,"Kadr-library.json");startActivityForResult(i,81+n);
            }).show();
        }).show();
    }
    private void transfer(Uri uri,boolean backup){
        catalogStartup.execute(()->{
            try{
                android.content.SharedPreferences web=Profiles.web(this);
                if(backup)try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                    out.write(Backup.write(library,web).getBytes("UTF-8"));
                }else try(InputStream in=getContentResolver().openInputStream(uri)){
                    Backup.restore(new String(Library.readLimited(in,8*1024*1024),"UTF-8"),library,web);
                }
                runOnUiThread(()->{if(!isDestroyed()){toast(backup?"Копия сохранена":"Библиотека восстановлена");render();}});
            }catch(Exception err){runOnUiThread(()->toast("Не удалось обработать файл")); }
        });
    }
    private void empty(LinearLayout into, String heading, String note, Runnable callback) {
        LinearLayout box = column(this);
        box.setPadding(d(17), d(16), d(17), d(16));
        box.setBackground(glass(this, 19));
        margin(into, box, 0, -2);
        box.addView(text(this, heading, 18, PAPER, "sans-serif-medium"));
        TextView text = text(this, note, 14, MUTED, "sans-serif");
        text.setLineSpacing(d(3), 1f);
        margin(box, text, 7, -2);
        String label = heading.contains("Добавь") ? "Открыть видео" : heading.contains("нашлось") ? "Сбросить фильтры" : "Открыть каталог";
        margin(box, button(this, label, ACCENT, 0xff292b37, v -> callback.run()), 13, 43);
    }

    private void details(Library.Film film) {
        hideKeyboard();
        ExtraIndex.remember(library,film);
        detail = film.id;
        render();
    }

    private void showDetails(Library.Film film) {
        int coverHeight=Math.min(330,Math.max(130,getResources().getConfiguration().screenHeightDp*34/100));
        margin(body, covers.view(film,22,true),0,coverHeight);
        TextView name = text(this,film.title,29,PAPER,"sans-serif-bold");
        name.setLetterSpacing(-.025f);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        margin(body,name,14,-2);
        TextView info=text(this,metadata(film),13,MUTED,"sans-serif-medium");
        info.setSingleLine();info.setEllipsize(android.text.TextUtils.TruncateAt.END);margin(body,info,8,-2);
        int code=PlayPlan.initial(this,library,film);
        Runnable download=()->{
            if(!film.episodes.isEmpty()){
                if(film.series)downloadSeries(film);
                else if(downloads.canDownload(film.episodes.get(0)))enqueue(film,film.episodes);
                else attach(film);
            }else offline(film,Offline.Target.get(film,Math.max(0,PlayPlan.partOf(film,code/10000,code%10000)),code/10000,code%10000));
        };
        WatchUi.card(this,library,film,body,download);
        if(film.genres.contains("VK Видео")&&film.producer.isEmpty()){
            margin(body,button(this,"Указать название",PAPER,PANEL,v->renameVk(film)),8,45);
        }
        if(!film.personal&&new Cloud(this).admin())margin(body,button(this,"Редактировать в Кадр Admin",ACCENT,PANEL,v->openCloud(film.id)),9,47);
        if(!film.original.isEmpty()&&!film.original.equals(film.title))
            margin(body,text(this,film.original,14,MUTED,"sans-serif"),20,-2);
        String summary=film.synopsis(this);
        if(!summary.isEmpty()&&!summary.equals(film.title)){
            TextView synopsis=text(this,summary,15,PAPER,"sans-serif");
            synopsis.setLineSpacing(d(3),1);synopsis.setMaxLines(3);
            synopsis.setEllipsize(android.text.TextUtils.TruncateAt.END);
            synopsis.setOnClickListener(v->synopsis.setMaxLines(synopsis.getMaxLines()==3?Integer.MAX_VALUE:3));
            margin(body,synopsis,13,-2);
        }
        shelfButtons(film);
        if(!film.director.isEmpty()||!film.cast.isEmpty()){
            margin(body,text(this,"Создатели",17,PAPER,"sans-serif-medium"),16,-2);
            HorizontalScrollView people=new HorizontalScrollView(this);people.setHorizontalScrollBarEnabled(false);
            LinearLayout buttons=row(this);people.addView(buttons);margin(body,people,9,-2);
            for(String who:(film.director+", "+film.cast).split(", ")){
                if(who.trim().isEmpty())continue;
                addChip(buttons,(film.director.contains(who)?"Реж.  ":"")+who,false,()->{detail=null;resetCatalog();page=SEARCH_PAGE;query=who;render();});
            }
        }
        if (!film.personal) {
            LinearLayout choices = row(this);
            margin(body, choices, 15, -2);
            int vote = library.rating(film);
            addChip(choices, "Нравится", vote == 1, () -> { library.rate(film, vote == 1 ? 0 : 1); render(); });
            addChip(choices, "Меньше такого", vote == -1, () -> { library.rate(film, vote == -1 ? 0 : -1); render(); });
            if (!film.scoreSource.isEmpty() && !film.scoreSource.equals(film.source())) {
                margin(body, button(this, "Оценка критиков Rotten Tomatoes  ↗", MUTED, PANEL,
                    v -> openExternal(film.scoreSource)), 12, 45);
            }
            if (!film.source().isEmpty() && !film.id.startsWith("channel-") && !film.id.startsWith("mf-")) {
                String credit = film.id.startsWith("mf-") ? "Открыть на Мосфильме" : film.source().contains("tvmaze.com") ? "Данные и оценка TVmaze · CC BY-SA" :
                    film.producer + (film.license.isEmpty() ? "" : "  ·  " + film.license);
                if (credit.isEmpty()) credit = film.id.startsWith("kp-")?"Кинопоиск · данные каталога":"Сведения о фильме";
                margin(body, button(this, credit + "  ↗", MUTED, PANEL, v -> openExternal(film.source())), 8, 45);
            }
            LinearLayout picks=column(this);margin(body,picks,0,-2);
            suggest(picks,film);
        } else {
            margin(body, button(this, "Убрать из моих видео", MUTED, PANEL, v ->
                new AlertDialog.Builder(this).setMessage("Убрать это видео из «Кадра»?")
                    .setNegativeButton("Отмена", null).setPositiveButton("Убрать", (dialog, which) -> {
                        for (Library.Episode item : film.episodes) downloads.remove(film, item);
                        library.remove(film); detail = null; page = 3; myTab = 2; render();
                    }).show()), 17, 44);
        }
    }

    private void suggest(LinearLayout slot,Library.Film anchor){
        int version=searchGeneration;
        catalogSearch.execute(()->{
            Library snapshot=new Library(getApplicationContext());
            List<Library.Film> similar=snapshot.recommend(anchor,false);
            List<Library.Film> included=anchor==null?new ArrayList<>():snapshot.recommend(anchor,true);
            included.removeAll(similar.subList(0,Math.min(12,similar.size())));
            runOnUiThread(()->{
                if(version!=searchGeneration||isDestroyed()||isFinishing())return;
                section(slot,anchor==null?"Открытия из каталога":"Похожее для тебя",similar,false);
                if(anchor!=null)section(slot,"С источниками видео",included,false);
            });
        });
    }
    private final java.util.concurrent.ExecutorService downloadWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private boolean queuing;
    private void downloadSeries(Library.Film film){
        java.util.TreeSet<Integer> seasons=new java.util.TreeSet<>();
        for(Library.Episode e:film.episodes)if(downloads.canDownload(e)&&e.season>0)seasons.add(e.season);
        if(seasons.size()<2){chooseDownloads(film,0);return;}
        List<Integer> numbered=new ArrayList<>(seasons);numbered.add(0,0);
        String[] options=new String[numbered.size()];options[0]="Все сезоны";
        for(int i=1;i<options.length;i++)options[i]="Сезон "+numbered.get(i);
        new AlertDialog.Builder(this).setTitle("Выбери сезон").setItems(options,(d,n)->chooseDownloads(film,numbered.get(n))).show();
    }
    private void chooseDownloads(Library.Film film,int season){
        List<Library.Episode> choices=new ArrayList<>();
        for(Library.Episode e:film.episodes)if(downloads.canDownload(e)&&(season==0||season==e.season))choices.add(e);
        if(choices.isEmpty()){toast("Нет прямых файлов");return;}
        String[] names=new String[choices.size()];boolean[] selected=new boolean[names.length];
        for(int i=0;i<names.length;i++){
            Library.Episode e=choices.get(i);selected[i]=true;
            names[i]=(e.season>0?"Сезон "+e.season+"   ·   ":(film.episodes.indexOf(e)+1)+".  ")+e.name+(library.watched(film,e)?"   ✓":"");
        }
        AlertDialog picker=new AlertDialog.Builder(this).setTitle("Скачать серии"+(downloads.wifi()?" · Wi-Fi":""))
            .setMultiChoiceItems(names,selected,(dlg,n,on)->selected[n]=on)
            .setNeutralButton("Снять все",null).setNegativeButton("Отмена",null)
            .setPositiveButton("Скачать",(dlg,n)->{
                List<Library.Episode> list=new ArrayList<>();
                for(int i=0;i<selected.length;i++)if(selected[i])list.add(choices.get(i));
                if(list.isEmpty())toast("Серии не выбраны");else enqueue(film,list);
            }).create();
        picker.show();
        picker.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            boolean all=true;for(boolean b:selected)all&=b;
            for(int i=0;i<selected.length;i++)picker.getListView().setItemChecked(i,selected[i]=!all);
            ((TextView)v).setText(all?"Все серии":"Снять все");
        });
    }
    private void enqueue(Library.Film film,List<Library.Episode> list){
        if(queuing){toast("Добавляем предыдущие серии");return;}
        queuing=true;toast(downloads.wifi()?"Загрузка по Wi-Fi":"Добавляем в очередь");
        downloadWorker.execute(()->{
            int added=0,bad=0;
            for(Library.Episode e:list)try{if(downloads.start(film,e))added++;}catch(RuntimeException err){bad++;}
            String result="В очереди новых файлов · "+added+(bad>0?"   Ошибок · "+bad:"");
            runOnUiThread(()->{queuing=false;if(!isDestroyed()&&!isFinishing()){toast(result);render();}});
        });
    }
    private void renameVk(Library.Film f){
        for(int i=0;i<VkVideo.SEEDS.length;i++)if(f.official.endsWith(VkVideo.SEEDS[i])){
            int index=i;EditText field=new EditText(this);field.setHint("Название фильма");field.setSingleLine(true);
            if(!f.title.startsWith("VK Видео · "))field.setText(f.title);
            new AlertDialog.Builder(this).setTitle("Название для поиска").setView(field).setNegativeButton("Отмена",null)
                .setPositiveButton("Сохранить",(dlg,n)->{
                    try{
                        String name=Finder.trim(field.getText().toString(),140);
                        library.prefs.edit().putString("vk-card:"+index,VkVideo.seed(index,name,f.image).toString()).putBoolean("vk-manual:"+index,!name.isEmpty()).apply();
                        library=new Library(this);render();
                    }catch(Exception ex){toast("Не удалось сохранить");}
                }).show();return;
        }
    }
    private void offlineButtons(Library.Film f){
        android.content.SharedPreferences web=Profiles.web(this);
        Offline.Target current=Offline.Target.get(f,lastPart(f),f.series?web.getInt("season:"+f.id,0):0,f.series?web.getInt("episode:"+f.id,0):0);
        margin(body,button(this,f.series?"↓   Скачать серию":"↓   Скачать",ACCENT,PANEL,v->{
            if(f.parts.size()>1){
                String[] names=new String[f.parts.size()];
                for(int i=0;i<names.length;i++)names[i]=Streams.label(f,i);
                new AlertDialog.Builder(this).setTitle("Выбери "+(f.series?"серию":"часть")).setItems(names,(dlg,i)->offline(f,Offline.Target.get(f,i,0,0))).setNegativeButton("Отмена",null).show();
            }else if(f.series&&(f.parts.isEmpty()||f.curated))lookup(f,true);
            else offline(f,current);
        }),9,49);
        java.util.Set<String> copies=new java.util.LinkedHashSet<>();
        for(String key:new String[]{current.key,"copy:"+f.id,"last-copy:"+f.id}){
            String id=library.prefs.getString(key,"");if(id.isEmpty()||!copies.add(id))continue;
            Library.Film file=library.find(id);
            if(file==null||file.episodes.isEmpty())continue;
            TextView status=button(this,"Моя загрузка",PAPER,PANEL,v->{
                Downloads.State state=downloads.cached(downloadStats,file,file.episodes.get(0));
                if(!file.series&&state!=null&&state.ready())play(file,0);else details(file);
            });
            status.setOnLongClickListener(v->{details(file);return true;});
            Runnable refresh=()->{
                Downloads.State state=downloads.cached(downloadStats,file,file.episodes.get(0));
                status.setText((state==null?"Мой файл":state.ready()?"▶  Смотреть офлайн":state.caption())+(f.series?"  ·  "+file.title:""));
            };
            refresh.run();downloadViews.add(refresh);margin(body,status,7,-2);
        }
    }
    private void offline(Library.Film film,Offline.Target target){
        List<Streams.Choice> choices=Streams.get(film,target.index);
        if(target.index>=0)Streams.add(choices,library.previous(film.id+"."+target.index+".0.0"));
        String key=film.id+"."+Math.max(0,target.index)+"."+target.season+"."+target.episode;
        Streams.add(choices,library.previous(key));
        Streams.add(choices,library.pinned(target));
        library.sortVideo(choices);
        new OfflineSheet(this,library,film,target,this::render).show(choices,()->attach(film,target));
    }
    private void libPin(Offline.Target target,String link){
        library.prefs.edit().putString("pinned:"+target.key,link).apply();
    }
    private void attach(Library.Film film){attach(film,null);}
    private void attach(Library.Film film,Offline.Target target){
        EditText input=new EditText(this);input.setHint("https://vk.ru/video… или https://…/film.mp4");input.setMaxLines(6);
        new AlertDialog.Builder(this).setTitle("Добавить источник")
            .setMessage("Вставь прямую ссылку на видео или ссылку на публикацию"+(target==null?".":" для «"+target.name+"».") + " Ссылку на площадку проверим на наличие файла."+(film.series?" Для загрузки сезона целиком вставь несколько ссылок, по одной на серию.":""))
            .setView(input).setNegativeButton("Отмена",null).setPositiveButton("Добавить",(dlg,n)->{
                try{
                    String link=input.getText().toString().trim();
                    if(target!=null&&Playlists.valid(link)&&Streams.convert(link,"",0)!=null){
                        String url=Feed.normalizeUrl(link);libPin(target,url);
                        toast("Ссылка добавлена к карточке");render();offline(film,target);return;
                    }
                    org.json.JSONArray eps=new org.json.JSONArray();
                    java.util.Set<String> used=new java.util.HashSet<>();
                    for(String line:input.getText().toString().split("\\n")){
                        String url=line.trim();if(url.isEmpty()||!used.add(url))continue;
                        org.json.JSONObject ep=new org.json.JSONObject().put("url",url).put("name",film.series?"Серия "+(eps.length()+1):film.title);
                        if(!Playlists.valid(url)||Playlists.website(url)||!downloads.canDownload(new Library.Episode(ep)))throw new Exception();
                        eps.put(ep);
                    }
                    if(eps.length()==0||!film.series&&eps.length()!=1)throw new Exception();
                    boolean single=target!=null&&eps.length()==1;
                    org.json.JSONObject row=new org.json.JSONObject().put("title",single?target.name:film.title).put("series",film.series&&!single).put("episodes",eps);
                    Playlists.Batch b=Playlists.parse(new org.json.JSONArray().put(row).toString().getBytes("UTF-8"));
                    library.merge(b);Library.Film copy=library.find(b.rows.getJSONObject(0).getString("id"));
                    library.prefs.edit().putString(single?target.key:"copy:"+film.id,copy.id).putString("last-copy:"+film.id,copy.id).apply();
                    if(copy.series){details(copy);downloadSeries(copy);}else enqueue(copy,copy.episodes);
                }catch(Exception wrong){toast("Укажи ссылку на отдельную публикацию или прямые ссылки на видеофайлы");}
            }).show();
    }

    private void showDownloads() {
        Switch wifi=new Switch(this);wifi.setText("Только Wi-Fi для новых загрузок");wifi.setTextColor(PAPER);
        wifi.setChecked(downloads.wifi());wifi.setOnCheckedChangeListener((v,on)->downloads.wifi(on));margin(body,wifi,15,45);
        TextView summary=text(this,"Проверяем файлы…",13,MUTED,"sans-serif");margin(body,summary,9,-2);
        downloadViews.add(()->{
            long bytes=0;int waiting=0,done=0,errors=0;
            for(Downloads.State state:downloadStats.values()){
                if(state.ready())done++;else if(state.failed())errors++;else waiting++;
                bytes+=Math.max(0,state.currentBytes);
            }
            summary.setText("Готово "+done+"   ·   В очереди "+waiting+"   ·   "+android.text.format.Formatter.formatFileSize(this,bytes)+(errors>0?"   ·   Ошибок "+errors:""));
        });
        int count = 0;
        for (Library.Film film : library.playable()) {
            List<Library.Episode> group=downloads.entries(film);
            if(film.series&&group.stream().filter(downloads::canDownload).count()>1){
                margin(body,button(this,film.title+"  ·  Управление",ACCENT,PANEL,v->{
                    new AlertDialog.Builder(this).setTitle(film.title).setItems(new String[]{"Открыть сериал","Скачать ещё серии","Удалить загрузки сериала"},(dlg,n)->{
                        if(n==0)details(film);else if(n==1)downloadSeries(film);
                        else new AlertDialog.Builder(this).setMessage("Удалить сохранённые серии и отменить их загрузку? История останется.")
                            .setNegativeButton("Назад",null).setPositiveButton("Удалить",(dialog,k)->{
                                downloadWorker.execute(()->{
                                    for(Library.Episode ep:group)if(downloads.canDownload(ep))downloads.remove(film,ep);
                                    runOnUiThread(()->{if(!isDestroyed())render();});
                                });
                            }).show();
                    }).show();
                }),18,46);
            }
            for (Library.Episode item : group) {
                int index = film.episodes.indexOf(item);
                String title = film.series ? film.title + " · " + item.name : film.title;
                margin(body, button(this, "▶  " + title, PAPER, PANEL, v -> {
                    Downloads.State state = downloads.state(film, item);
                    if (downloads.builtIn(item) || (state != null && state.ready())) play(film, index);
                    else toast("Загрузка ещё не завершена");
                }), 17, 47);
                downloadButton(body, film, index, true);
                count++;
            }
        }
        if (count == 0) empty(body, "Здесь появятся загрузки", "Открой фильм и нажми «Скачать», если источник поддерживает загрузку.", () -> {
            page = 1; playable = true; render();
        });
    }

    private void downloadButton(LinearLayout where, Library.Film film, int index, boolean inList) {
        Library.Episode episode = film.episodes.get(index);
        if (downloads.builtIn(episode)) {
            margin(where, text(this, "✓  Уже доступно офлайн", 13, MUTED, "sans-serif-medium"), 9, -2);
            return;
        }
        if (!downloads.canDownload(episode)) return;
        TextView action = button(this, "↓   Скачать", ACCENT, PANEL, v -> {
            Downloads.State state = downloads.state(film, episode);
            if (state != null && !state.failed()) {
                String actionName = state.ready() ? "Удалить загрузку" : "Отменить загрузку";
                new AlertDialog.Builder(this).setMessage(actionName + "?")
                    .setNegativeButton("Назад", null).setPositiveButton(actionName, (dialog, which) -> {
                        downloads.remove(film, episode);
                        render();
                    }).show();
            } else {
                enqueue(film,java.util.Collections.singletonList(episode));
            }
        });
        margin(where, action, 7, 43);
        Runnable refresh = () -> {
            Downloads.State state = downloads.cached(downloadStats,film,episode);
            String label = state == null ? "↓   Скачать" : !state.failed() ? state.caption() : "↻   Скачать заново";
            if (inList && state != null && state.ready()) label = "✓   Офлайн"+state.size()+"  ·  Удалить";
            action.setText(label);
        };
        refresh.run();
        downloadViews.add(refresh);
    }

    private void play(Library.Film film, int index) {
        hideKeyboard();
        returningFromPlayer = true;
        startActivity(new Intent(this, PlayerActivity.class).putExtra("film", film.id).putExtra("episode", index));
    }

    void refreshAfterVideo(){returningFromPlayer=true;}
    private void stream(Library.Film film,int part,int season,int episode){
        hideKeyboard();returningFromPlayer=true;
        int code=PlayPlan.initial(this,library,film);
        if(film.series&&season>0&&episode>0)code=PlayPlan.pair(season,episode);
        WatchUi.launch(this,film,code,null);
    }
    private int lastPart(Library.Film film){
        return Math.max(0,Math.min(film.parts.size()-1,Profiles.web(this).getInt("last:"+film.id,0)));
    }
    private void pickPart(Library.Film film){
        java.util.TreeSet<Integer> seasons=new java.util.TreeSet<>();
        for(org.json.JSONObject p:film.parts)seasons.add(Streams.season(p));
        if(seasons.size()<2){pickEpisode(film,seasons.first());return;}
        List<Integer> numbers=new ArrayList<>(seasons);
        String[] labels=new String[numbers.size()];
        for(int i=0;i<labels.length;i++)labels[i]="Сезон "+numbers.get(i);
        new AlertDialog.Builder(this).setTitle("Сезоны").setItems(labels,(dlg,n)->pickEpisode(film,numbers.get(n))).show();
    }
    private void pickEpisode(Library.Film film,int season){
        List<Integer> indexes=new ArrayList<>();List<String> labels=new ArrayList<>();
        for(int i=0;i<film.parts.size();i++){
            if(Streams.season(film.parts.get(i))!=season)continue;
            indexes.add(i);labels.add((library.partWatched(film,i)?"✓   ":"")+Streams.label(film,i));
        }
        new AlertDialog.Builder(this).setTitle(film.title).setSingleChoiceItems(labels.toArray(new String[0]),indexes.indexOf(lastPart(film)),
            (dialog,n)->{dialog.dismiss();stream(film,indexes.get(n),0,0);}).show();
    }
    private void lookup(Library.Film film){lookup(film,false);}
    private void lookup(Library.Film film,boolean download){
        if(!film.series){stream(film,0,0,0);return;}
        LinearLayout box=row(this);box.setPadding(d(18),d(12),d(18),d(12));
        EditText s=new EditText(this),e=new EditText(this);
        for(EditText edit:new EditText[]{s,e}){
            edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);edit.setHint(edit==s?"Сезон":"Серия");
            box.addView(edit,new LinearLayout.LayoutParams(0,-2,1));
        }
        android.content.SharedPreferences recent=Profiles.web(this);
        if(recent.getInt("season:"+film.id,0)>0){
            s.setText(String.valueOf(recent.getInt("season:"+film.id,1)));
            e.setText(String.valueOf(recent.getInt("episode:"+film.id,1)));
        }
        new AlertDialog.Builder(this).setTitle("Сезон и серия").setView(box).setNegativeButton("Отмена",null)
            .setPositiveButton(download?"К загрузке":"Найти",(dlg,n)->{
                try{
                    int a=s.length()==0?1:Integer.parseInt(s.getText().toString());
                    int b=e.length()==0?1:Integer.parseInt(e.getText().toString());
                    if(a<1||b<1||a>200||b>10000)throw new NumberFormatException();
                    if(download)offline(film,Offline.Target.get(film,0,a,b));else stream(film,0,a,b);
                }catch(NumberFormatException ex){toast("Проверь номера сезона и серии");}
            }).show();
    }

    private void searchOptions(){openSettings(3);}
    private void searchVideo(LinearLayout slot,String term,Library.Film film,int generation){
        boolean exact=film!=null;
        if(!library.network()||term.trim().length()<2)return;
        int season=exact&&film.series?1:0;
        int number=season;
        if(exact&&film.series&&film.parts.size()<2){
            android.content.SharedPreferences state=Profiles.web(this);
            season=Math.max(1,state.getInt("season:"+film.id,1));number=Math.max(1,state.getInt("episode:"+film.id,1));
        }
        if(exact&&!film.parts.isEmpty()&&(film.parts.size()>1||film.curated)){
            org.json.JSONObject row=film.parts.get(lastPart(film));
            season=Streams.season(row);number=Streams.episode(row);
            if(season==0&&film.series)return;
        }
        final int ss=season,ep=number;
        String label=exact?(ss>0?"Варианты · Сезон "+ss+" · Серия "+ep:"Найдено в сети"):"Видео в сети";
        final int providerMask=library.mask(),total=Integer.bitCount(providerMask);
        TextView note=text(this,"Ищем · "+library.sources()+"…",13,MUTED,"sans-serif");
        margin(slot,note,6,-2);
        pendingWeb=()->{
            if(searchGeneration!=generation||isDestroyed())return;
            webTask=webSearch.submit(()->{
                try{
                    Finder.search(term,exact?film.year:0,exact?film.minutes:0,ss,ep,exact,providerMask,result->runOnUiThread(()->{
                        if(generation!=searchGeneration||isDestroyed()||!slot.isAttachedToWindow())return;
                        slot.removeAllViews();
                        java.util.Set<String> known=new java.util.HashSet<>();
                        if(exact)for(Streams.Choice choice:Streams.get(film,lastPart(film)))known.add(choice.url);
                        List<Finder.Hit> accepted=new ArrayList<>();
                        for(Finder.Hit hit:result.items)if(!known.contains(hit.choice().url)&&library.accept(hit,exact))accepted.add(hit);
                        String preferred=library.preferred();
                        accepted.sort((a,b)->Boolean.compare(b.choice().kind.equals(preferred),a.choice().kind.equals(preferred)));
                        if(preferred.equals("auto")&&library.avoidAds()&&library.manyAds())accepted.sort(java.util.Comparator.comparingInt(x->x.provider==1?1:0));
                        String state=result.count<total?"  ·  поиск "+result.count+"/"+total:result.failed>0?"  ·  недоступно "+result.failed+" из "+total:"";
                        if(accepted.isEmpty()){
                            String msg=result.count<total?"Проверяем источники…":result.failed==total?"Площадки не ответили":exact?"Других совпадений нет":"Подходящих видео нет";
                            margin(slot,text(this,msg+state,13,MUTED,"sans-serif"),8,-2);
                            return;
                        }
                        margin(slot,text(this,label+"  ·  "+accepted.size()+state,14,ACCENT,"sans-serif-medium"),8,-2);
                        HorizontalScrollView rail=new HorizontalScrollView(this);
                        rail.setHorizontalScrollBarEnabled(false);
                        LinearLayout choices=row(this);rail.addView(choices);margin(slot,rail,8,119);
                        for(Finder.Hit item:accepted){
                            LinearLayout tile=column(this);interactive(tile,PANEL,17);tile.setGravity(Gravity.CENTER_VERTICAL);
                            tile.setPadding(d(13),d(8),d(12),d(9));tile.setFocusable(true);
                            TextView provider=text(this,"▶   "+item.providerLabel(),12,ACCENT,"sans-serif-medium");
                            provider.setSingleLine();provider.setEllipsize(android.text.TextUtils.TruncateAt.END);tile.addView(provider);
                            tile.addView(text(this,Trust.label(item.confidence),12,MUTED,"sans-serif"));
                            TextView caption=text(this,item.name,14,PAPER,"sans-serif-medium");caption.setMaxLines(2);
                            caption.setEllipsize(android.text.TextUtils.TruncateAt.END);margin(tile,caption,7,-2);
                            tile.setOnClickListener(v->{
                                if(exact){
                                    ExtraIndex.remember(library,film);
                                    int index=lastPart(film);
                                    hideKeyboard();returningFromPlayer=true;
                                    WatchUi.launch(this,film,film.series&&ss>0&&ep>0?PlayPlan.pair(ss,ep):PlayPlan.initial(this,library,film),item.link);
                                }else{
                                    Library.Film hit=library.addMedia(item.name,item.link,false,true);
                                    details(hit);
                                }
                            });
                            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(d(239),-1);params.rightMargin=d(9);
                            choices.addView(tile,params);
                        }
                    }));
                }catch(InterruptedException e){Thread.currentThread().interrupt();}
                catch(Exception e){runOnUiThread(()->{if(searchGeneration==generation)note.setText("Поиск видео временно недоступен");});}
            });
        };
        searchHandler.postDelayed(pendingWeb,exact?180:430);
    }

    private void importMenu() {
        new AlertDialog.Builder(this).setTitle("Открыть видео")
            .setItems(new String[]{"Файл с устройства", "Ссылка на видео", "Сохранить страницу","Каталог из файла · JSON, M3U, TXT","Каталог по HTTPS-ссылке","Вставить список ссылок"}, (dialog, which) -> {
                if (which == 0) {
                    Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    startActivityForResult(picker, 31);
                } else if(which==3){
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),32);
                } else if(which>3) playlistDialog(which==4);
                else linkDialog(which == 2);
            }).show();
    }

    private void playlistDialog(boolean remote){
        EditText box=new EditText(this);
        box.setHint(remote?"https://…/catalog.json":"По одной HTTPS-ссылке на строку");
        box.setSingleLine(remote);
        box.setMaxLines(remote?1:10);
        box.setPadding(d(19),d(14),d(19),d(14));
        new AlertDialog.Builder(this).setTitle(remote?"Адрес каталога":"Список фильмов")
            .setView(box).setNegativeButton("Отмена",null).setPositiveButton("Проверить",(dialog,n)->
                readPlaylist(null,box.getText().toString().trim(),remote)).show();
    }

    private void readPlaylist(Uri file,String value,boolean remote){
        if(remote&&!Playlists.valid(value)){toast("Нужна HTTPS-ссылка на каталог");return;}
        toast("Проверяю список…");
        catalogStartup.execute(()->{
            java.net.HttpURLConnection connection=null;
            try{
                byte[] data;
                if(remote){
                    connection=(java.net.HttpURLConnection)new java.net.URL(value).openConnection();
                    connection.setInstanceFollowRedirects(false);
                    connection.setConnectTimeout(8500);connection.setReadTimeout(12000);
                    if(connection.getResponseCode()!=200)throw new Exception("Нужна прямая ссылка без перенаправлений");
                }
                if(file!=null||remote){
                    try(InputStream stream=remote?connection.getInputStream():getContentResolver().openInputStream(file)){
                        data=Library.readLimited(stream,Playlists.MAX_BYTES);
                    }
                } else data=value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                Playlists.Batch batch=Playlists.parse(data);
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()) return;
                    new AlertDialog.Builder(this).setTitle("Импорт каталога")
                        .setMessage("Карточек  ·  "+batch.rows.length()+"\nВидео и страниц  ·  "+batch.clips+"\nПропущено  ·  "+batch.skipped+"\n\nСовпадения с личным списком повторно не добавятся.")
                        .setNegativeButton("Отмена",null).setPositiveButton("Добавить",(dialog,n)->{
                            try{
                                int count=library.merge(batch);
                                page=3;myTab=2;personalPage=0;detail=null;
                                render();toast("Добавлено в «Библиотека → Мои видео» · "+count);
                            }catch(Exception bad){toast("Личный каталог переполнен");}
                        }).show();
                });
            }catch(Exception bad){
                String note=bad.getClass()==Exception.class?bad.getMessage():"Не удалось прочитать список. Проверь формат и размер до 2 МБ";
                runOnUiThread(()->{if(!isDestroyed())toast(note);});
            }finally{if(connection!=null)connection.disconnect();}
        });
    }

    private void linkDialog(boolean website) {
        LinearLayout fields = column(this);
        fields.setPadding(d(19), 0, d(19), 0);
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setHint("Название");
        fields.addView(name);
        EditText link = new EditText(this);
        link.setSingleLine();
        link.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        link.setHint("https://…");
        fields.addView(link);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(website ? "Сохранить веб-страницу" : "Прямая ссылка на видео").setView(fields)
            .setNegativeButton("Отмена", null).setPositiveButton(website ? "Сохранить" : "Открыть", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String url = link.getText().toString().trim();
            Uri uri = Uri.parse(url);
            if (!Playlists.valid(url)) {
                link.setError(website ? "Вставь HTTPS-адрес страницы" : "Вставь HTTPS-ссылку на видео");
                return;
            }
            String title = name.getText().toString().trim();
            dialog.dismiss();
            addPicked(title.isEmpty() ? uri.getHost() : title, url, false, website || Playlists.website(url));
        }));
        dialog.show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if(request==708){
            Finder.clear();Updates.schedule(this);
            if(!ready)return;
            String action=data==null?"":data.getStringExtra("action");
            if("reset".equals(action)){library.restoreSources();toast("Исключения сняты");}
            if("downloads".equals(action)){openShelf(3);return;}
            render();
            if("import".equals(action))importMenu();
            if("data".equals(action))dataOptions();
            return;
        }
        if(request==607){Updates.schedule(this);recreate();return;}
        super.onActivityResult(request, result, data);
        if((request==81||request==82)&&result==RESULT_OK&&data!=null&&data.getData()!=null){transfer(data.getData(),request==81);return;}
        if(request==32 && result==RESULT_OK && data!=null && data.getData()!=null){
            readPlaylist(data.getData(),"",false);return;
        }
        if (request != 31 || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        String name = "Видео с устройства";
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try (android.database.Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
            }
        } catch (Exception failed) {
            toast("Не удалось открыть файл. Выбери его в другом хранилище.");
            return;
        }
        addPicked(name, uri.toString(), true, false);
    }

    private void addPicked(String title, String url, boolean local, boolean website) {
        Library.Film film = library.addMedia(title, url, local, website);
        page = 3; myTab = 2;
        details(film);
        if (!website) play(film, 0);
        else if(Streams.embedded(film))stream(film,0,0,0);
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
    private void openExternal(String url) {
        Uri uri = Uri.parse(url);
        if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
        catch (Exception ignored) { toast("Нет браузера для открытия ссылки"); }
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused != null) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
            .hideSoftInputFromWindow(focused.getWindowToken(), 0);
    }

    @Override public void onBackPressed() {
        if (detail != null) { detail = null; render(); }
        else if (page != 0) { page = 0; render(); }
        else super.onBackPressed();
    }
}
