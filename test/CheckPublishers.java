package app.kadr;

import android.content.Context;
import java.nio.file.*;
import java.util.*;

/** Optional metadata-only verification of the non-direct entries in Catalog100. */
public class CheckPublishers {
    public static void main(String[] args)throws Exception{
        Library lib=new Library(new Context());
        for(String row:Files.readAllLines(Paths.get(args[0]))){
            String[] fields=row.split("\t",-1);
            if(fields[4].equals("direct"))continue;
            Library.Film f=lib.find(fields[1]);int code=Integer.parseInt(fields[3]);
            PlayPlan p=new PlayPlan(lib,f,code,null);
            String outcome="no-catalog-player";
            if(!Channels.label(f).isEmpty()){
                try{
                    String url=Channels.resolve(f.source,p.season,p.number,Channels::read);
                    outcome=url.isEmpty()?"episode-unconfirmed":"official-episode-page";
                }catch(Exception unavailable){outcome="episode-unconfirmed";}
            }else{
                List<String> urls=new ArrayList<>();
                for(PlayPlan.Pick pick:p.choices)urls.add(pick.url);
                Studio result=Studio.check(p,urls,lib.mask(),true,Studio::read);
                result.merge(p);
                if(p.next(result.failed)>=0)outcome="allowed-embed";
                else if(!p.choices.isEmpty())outcome="manual";
                else if(!result.failed.isEmpty())outcome="rejected";
            }
            System.out.println(f.id+"\t"+outcome);
            Thread.sleep(1200);
        }
    }
}
