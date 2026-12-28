package app.kadr;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.datasource.*;
import java.io.*;
import java.util.*;

/** Progressive HTTPS files only. A bounded first request keeps intermediaries
 * from buffering an entire movie before the extractor can read the index. */
final class RangeStream implements DataSource {
    private final HttpDataSource upstream;
    private DataSpec base;
    private long position,end,next;
    private String validator;
    private boolean plain;
    RangeStream(HttpDataSource source){upstream=source;}
    public void addTransferListener(TransferListener listener){upstream.addTransferListener(listener);}
    public Map<String,List<String>> getResponseHeaders(){return upstream.getResponseHeaders();}
    public Uri getUri(){return upstream.getUri();}
    private String header(String name){
        for(Map.Entry<String,List<String>> item:getResponseHeaders().entrySet())
            if(name.equalsIgnoreCase(item.getKey())&&!item.getValue().isEmpty())return item.getValue().get(0);
        return "";
    }
    private long ordinary()throws IOException{
        plain=true;
        return upstream.open(base);
    }
    public long open(DataSpec spec)throws IOException{
        base=spec;position=spec.position;end=-1;validator="";plain=false;
        if(spec.length!=C.LENGTH_UNSET||spec.httpMethod!=DataSpec.HTTP_METHOD_GET)return ordinary();
        try{
            if(request(1024*1024))return end-position;
        }catch(HttpDataSource.InvalidResponseCodeException e){
            if(e.responseCode!=416)throw e;
        }
        upstream.close();
        return ordinary();
    }
    private boolean request(int bytes)throws IOException{
        long size=end<0?bytes:Math.min(bytes,end-position);
        upstream.open(base.buildUpon().setPosition(position).setLength(size).build());
        if(upstream.getResponseCode()!=206)return false;
        long[] range=PlaybackHealth.range(header("Content-Range"),position,size);
        if(range==null)return false;
        String id=header("ETag");
        if(end>=0&&(end!=range[1]||!validator.isEmpty()&&!validator.equals(id)))
            throw new IOException("Media changed during playback");
        validator=id;end=range[1];next=range[0];
        return true;
    }
    public int read(byte[] dst,int offset,int size)throws IOException{
        if(size==0)return 0;
        if(plain)return upstream.read(dst,offset,size);
        if(position==end)return C.RESULT_END_OF_INPUT;
        if(position==next){
            upstream.close();
            if(!request(4*1024*1024))throw new IOException("Media range mismatch");
        }
        int count=upstream.read(dst,offset,(int)Math.min(size,next-position));
        if(count==C.RESULT_END_OF_INPUT)throw new EOFException("Incomplete media range");
        position+=count;
        return count;
    }
    public void close()throws IOException{base=null;upstream.close();}
}
