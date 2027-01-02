package com.multify.intraday;

import android.database.Cursor;
import java.util.*;
import org.json.*;
import static com.multify.intraday.MarketStudy.*;
import static com.multify.intraday.PatternLab.*;

/** Runs on the existing low-priority log executor. Never posts tasks to the trading lane. */
final class IdleStudy {
    private final MarketLogs logs;
    private final Collector c;
    private final LogBook book;
    private final Map<String,Series> cache=new HashMap<>();
    private final Set<String> tried=new HashSet<>();
    private final List<String> stocks=new ArrayList<>(),calls=new ArrayList<>();
    private String day="",lastStatus="";
    private long lastStatusAt;
    private int minuteKey=-1,stockIndex,callIndex,reads;
    IdleStudy(MarketLogs logs){this.logs=logs;c=logs.c;book=logs.book;}
    private void status(String message){
        long t=c.now();
        if(!message.equals(lastStatus)||t-lastStatusAt>=300000){
            logs.status("IDLE_STUDY",message);lastStatusAt=t;lastStatus=message;
        }
    }
    void tick(){
        try{
            if(!LiveFlow.inSession(c.now()))return;
            if(!logs.canProbe()){status("PAUSED_FOR_PRIORITY");return;}
            if(!logs.source.ready()){status("NO_VERIFIED_SESSION");return;}
            read();
        }catch(StudySource.Unavailable ex){status(ex.code);}
        catch(java.io.IOException ex){status("NETWORK");}
        catch(Exception ex){logs.dropped.incrementAndGet();status("INCOMPLETE_SAMPLE");}
    }
    private String choose(String today,int t)throws Exception{
        if(!today.equals(day)){
            cache.clear();day=today;minuteKey=-1;stockIndex=callIndex=0;
        }
        if(t!=minuteKey){
            var signals=LogBook.signals(c.db,today);
            calls.clear();stocks.clear();tried.clear();reads=0;
            var pool=LogBook.universe(signals);
            pool.removeAll(Arrays.asList(INDEX));pool.removeAll(Arrays.asList(PROXY));
            for(var e:signals)if(LogBook.candidate(e)){
                String symbol=e.optString("symbol");
                if(pool.contains(symbol)&&!calls.contains(symbol))calls.add(symbol);
            }
            stocks.addAll(pool);minuteKey=t;
        }
        for(int j=0;j<INDEX.length;j++){
            if(tried.add(INDEX[j]))return INDEX[j];
            if(!cache.getOrDefault(INDEX[j],EMPTY).has(t,1)&&tried.add(PROXY[j]))return PROXY[j];
        }
        if(!calls.isEmpty()&&reads++==0){
            String sym=calls.get(callIndex++%calls.size());tried.add(sym);return sym;
        }
        for(int i=0;i<stocks.size();i++){
            String sym=stocks.get(stockIndex++%stocks.size());
            if(tried.add(sym))return sym;
        }
        return "";
    }
    private void read()throws Exception{
        long now=c.now(),epoch=c.api.epoch;String today=Rules.day(now);int t=minute(now);
        if(t<1)return;
        String sym=choose(today,t);
        if(sym.isEmpty()||!logs.canProbe())return;
        JSONObject data=logs.source.idleBars(sym,today,t);
        if(!logs.canProbe()||epoch!=c.api.epoch||!logs.source.ready())return;
        Series series=StudySource.normalize(today,t,data);
        Series old=cache.get(sym);
        if(old==null)old=book.cache(today,sym).data();
        for(int j=0;j<t;j++)if(series.bars[j]==null&&old.bars[j]!=null)series.add(j,old.bars[j]);
        if(!logs.canProbe()||epoch!=c.api.epoch||!today.equals(Rules.day(c.now())))return;
        cache.put(sym,series);
        book.put(today,sym,c.now(),series.count==t?"OK":"PARTIAL",series);
        if(!stocks.contains(sym)||!logs.canProbe())return;
        settle(today,sym,series,t,true);
        if(!Rules.start(c.now())||minute(c.now())!=t||t<5||t+1+HORIZON>EXIT||!logs.canProbe())return;
        if(!series.has(t,1)||!(series.bars[t-1].v()>0)){status("MISSING_STOCK_BAR");return;}
        Frame frame=new Frame(today,t,cache);
        if(frame.index.isEmpty()){status("MISSING_INDEX_BAR");return;}
        freeze(today,sym,frame,series);status("SAMPLING");
    }
    // The uniqueness and spacing checks survive process death. SQLite stores the actual inputs before any outcome.
    void freeze(String date,String sym,Frame frame,Series series)throws Exception{
        int t=frame.t;
        double[] x=features(series,frame);Pick pick=predict(x);
        JSONArray fields=new JSONArray();
        for(double v:x)fields.put(Double.isFinite(v)?Double.valueOf(v):JSONObject.NULL);
        String inputs=new JSONObject().put("index",frame.index).put("bank",frame.bank).put("peers",frame.peers)
            .put("listener_connected",SignalListener.connected).put("features",fields).toString();
        long now=c.now();
        if(!logs.canProbe()||!Rules.start(now)||!date.equals(Rules.day(now))||minute(now)!=t||
           now>=stamp(date,t+1)-1000||t+1+HORIZON>EXIT)return;
        book.getWritableDatabase().execSQL("INSERT OR IGNORE INTO probe_v1(day,sym,cut,at,side,family,regime,inputs) "+
            "SELECT ?,?,?,?,?,?,?,? WHERE NOT EXISTS(SELECT 1 FROM probe_v1 WHERE day=? AND sym=? AND cut>?)",
            new Object[]{date,sym,t,now,pick.sign(),pick.label(),market(x),inputs,date,sym,t-SPACING});
    }
    void settle(String date,String sym,Series series,int through,boolean live){
        if(!logs.quiet()||live&&!logs.canProbe())return;
        try(Cursor rows=book.getReadableDatabase().rawQuery(
                "SELECT cut,side FROM probe_v1 WHERE day=? AND sym=? AND side<>0 AND net IS NULL AND cut<=?",
                new String[]{date,sym,String.valueOf(through-1-HORIZON)})){
            while(rows.moveToNext()){
                int t=rows.getInt(0);
                if(!logs.quiet()||live&&!logs.canProbe()||c.now()<stamp(date,t+1+HORIZON))return;
                double result=net(series,t+1,rows.getInt(1));
                if(Double.isFinite(result))book.getWritableDatabase().execSQL(
                    "UPDATE probe_v1 SET net=?,scored=? WHERE day=? AND sym=? AND cut=? AND net IS NULL",
                    new Object[]{result,c.now(),date,sym,t});
            }
        }
    }
    void settleCached(String date){
        if(!logs.quiet()||LiveFlow.inSession(c.now()))return;
        try(Cursor rows=book.getReadableDatabase().rawQuery(
            "SELECT DISTINCT sym FROM probe_v1 WHERE day=? AND side<>0 AND net IS NULL",new String[]{date})){
            while(rows.moveToNext()&&logs.quiet()){
                String sym=rows.getString(0);
                settle(date,sym,book.cache(date,sym).data(),LENGTH,false);
            }
        }catch(Exception ex){logs.dropped.incrementAndGet();}
    }
}
