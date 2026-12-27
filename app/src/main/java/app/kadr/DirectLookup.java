package app.kadr;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.regex.*;
import android.os.*;

/** Collect full-length results for one title and episode. Use public files or an official embed. */
final class DirectLookup {
    private static final ExecutorService IO=Executors.newFixedThreadPool(5);
    private final Handler main=new Handler(Looper.getMainLooper());
    private final List<Future<?>> jobs=new ArrayList<>();
    private final Set<String> checked=new HashSet<>();
    private final Library library;
    private final PlayPlan plan;
    private final Runnable done;
    private int running;
    private volatile boolean closed;
    DirectLookup(Library l,PlayPlan plan,Runnable done){this.library=l;this.plan=plan;this.done=done;}
    void start(){
        main.postDelayed(this::finish,13500);
        for(Streams.Choice p:plan.providers)if(!Program.embeddable(p))probe(p);
        if(library.network()&&!plan.film.personal){
            int mask=library.mask()&~1;
            if((mask&4)!=0)job(()->Offline.search(plan.film,Offline.Target.get(plan.film,Math.max(0,plan.part),plan.season,plan.number)),this::accept);
            if((mask&~4)!=0){
                // Publish each provider as soon as it answers. A stalled provider cannot block another.
                search(plan.film.title,mask&~4);
                if((mask&10)!=0&&plan.film.normalizedOriginal.length()>=3&&!plan.film.normalizedOriginal.equals(plan.film.normalizedTitle))
                    search(plan.film.original,mask&10);
            }
        }
        if(running==0)finish();
    }
    private void search(String title,int mask){
        job(()->Finder.search(title,plan.film.year,plan.film.minutes,plan.season,plan.number,true,mask,
            partial->{if(!closed)main.post(()->{if(!closed)rank(partial);});}),result->{});
    }
    private void rank(Finder.Result result){
        ArrayList<Streams.Choice> ranked=new ArrayList<>();
        for(Finder.Hit h:result.items)if(Program.suitable(plan,h)&&library.accept(h,true)){
            Streams.Choice c=Streams.convert(h.link,h.providerLabel(),h.rank);
            if(c!=null){
                if(h.provider==1&&h.trustedChannel)plan.approveRt(h.link);
                Streams.add(ranked,c);
            }
        }
        library.sortVideo(ranked);
        int before=plan.choices.size();
        for(Streams.Choice p:ranked)if(Program.embeddable(p)){
            if(plan.choices.size()<before+8)plan.offer(p,Math.min(90,plan.choices.size()));
        }else probe(p);
        if(plan.choices.size()>before)queue();
    }
    private void probe(Streams.Choice p){
        if(!plan.permitted(Feed.canonical(p),p)||checked.size()>=6||!checked.add(p.url)||library.blocked(p))return;
        job(()->Offline.provider(p),this::accept);
    }
    private <T> void job(Callable<T> work,Consumer<T> sink){
        running++;
        jobs.add(IO.submit(()->{
            T val=null;
            try{if(!closed)val=work.call();}catch(Exception unavailable){}
            T result=val;
            if(!closed)main.post(()->{
                if(closed)return;
                if(result!=null)sink.accept(result);
                if(--running==0)finish();
            });
        }));
    }
    private void accept(List<Offline.File> values){
        if(values.size()>1&&plan.film.series){
            // A provider may return an entire season. Never guess by the file order.
            boolean tagged=false;
            for(Offline.File f:values)if(PlayPlan.episodeTag(f.url)!=0)tagged=true;
            if(!tagged)return;
        }
        for(Offline.File f:values){
            if(!Rules.validate(f.url)||Program.reject(f.title,plan))continue;
            int code=PlayPlan.episodeTag(f.url);
            if(plan.film.series&&((values.size()>1&&code==0)||(code!=0&&code!=PlayPlan.pair(plan.season,plan.number))))continue;
            if(Trust.unwanted(f.title)||Trust.unwanted(f.by))continue;
            boolean ru=Library.normalize(f.title).matches(".*(?:русск|дубляж|\\bru\\b|\\brus\\b).*");
            if(f.by.startsWith("Internet Archive"))plan.archiveFile(f.url);
            plan.add(f.url,f.by+" · "+f.title,350,ru,false);
        }
        queue();
    }
    private void queue(){
        if(!plan.choices.isEmpty()&&plan.next(failed)>=0){
            main.removeCallbacks(finishSoon);main.postDelayed(finishSoon,210);
        }
    }
    final Set<String> failed=new HashSet<>();
    private final Runnable finishSoon=this::publish;
    private void publish(){if(!closed){plan.sort();done.run();}}
    boolean finished(){return closed;}
    private void finish(){if(closed)return;close();plan.sort();done.run();}
    void close(){closed=true;main.removeCallbacksAndMessages(null);for(Future<?> f:jobs)f.cancel(true);}
}
