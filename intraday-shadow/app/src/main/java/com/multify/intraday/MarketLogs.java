package com.multify.intraday;

import android.content.Context;
import android.os.SystemClock;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.io.*;
import static com.multify.intraday.MarketStudy.*;

/** Best-effort observation. Nothing here has a route to authorize, cancel or modify an order. */
final class MarketLogs {
    private static Thread thread(Runnable r){
        Thread t=new Thread(r,"multify-logs");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;
    }
    final Collector c;final LogBook book;
    final ReviewStore store;private final Context app;
    private String scheduled="",catchupDay="";
    StudySource source;
    final AtomicLong dropped=new AtomicLong();
    final AtomicBoolean exporting=new AtomicBoolean();
    volatile String progress="";
    private final ThreadPoolExecutor db=new ThreadPoolExecutor(1,1,25,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(2048),MarketLogs::thread);
    private final ScheduledThreadPoolExecutor io=new ScheduledThreadPoolExecutor(1,MarketLogs::thread);
    private final Map<String,Long> sampled=new ConcurrentHashMap<>(),latest=new ConcurrentHashMap<>();
    private volatile long nextWake;
    private String lastDaily="";
    private int automaticRuns;
    private ScheduledFuture<?> daily,pulse,probe;
    final IdleStudy idle;
    private volatile long quietUntil;
    boolean quiet(){
        return c.now()>=quietUntil&&!c.busy&&!c.signingOut&&!c.history.running&&c.db.error.isEmpty()&&
            !c.real.starting&&!c.real.exposed()&&c.real.preflight.isEmpty()&&c.watching==0;
    }
    boolean canProbe(){
        return quiet()&&!exporting.get()&&LiveFlow.inSession(c.now())&&c.real.lane.getActiveCount()==0;
    }
    private void heartbeat(){
        try{
            long now=c.now();
            if(LiveFlow.inSession(now)){
                boolean connected=SignalListener.connected,login=c.api.sameNetwork();
                String mode=c.real.armed?"LIVE":c.real.priority()?"SUPERVISION":c.following()?"SIMULATION":"OFF";
                submit(()->book.insert(now,"HEALTH",new JSONObject().put("listener_connected",connected)
                    .put("groww_session_on_network",login).put("mode",mode)
                    .put("feed_state",c.feed.state).put("feed_retries",c.feed.reconnects).put("diagnostic_drops",dropped.get())));
            }
            resume();
        }catch(Exception ignored){dropped.incrementAndGet();}
    }
    MarketLogs(Context ctx,Collector c){
        this.c=c;app=ctx.getApplicationContext();store=new ReviewStore(ctx);book=new LogBook(ctx);source=new StudySource(c);idle=new IdleStudy(this);
        db.allowCoreThreadTimeOut(true);io.setRemoveOnCancelPolicy(true);
    }
    interface Work{void run()throws Exception;}
    private void submit(Work action){
        try{db.execute(()->{try{action.run();}catch(Exception e){dropped.incrementAndGet();}});}
        catch(Exception ex){dropped.incrementAndGet();}
    }
    void flush()throws Exception{db.submit(()->{}).get(10,TimeUnit.SECONDS);}
    void close(){io.shutdownNow();db.shutdownNow();book.close();store.close();}
    void status(String type,String message){
        long now=c.now();
        submit(()->book.insert(now,"SYSTEM",new JSONObject().put("category",type).put("message",message)));
    }
    void http(String method,int code,long latency){
        long now=c.now();
        submit(()->book.insert(now,"HTTP",new JSONObject().put("operation",method).put("status",code).put("duration_ms",Math.max(0,latency))));
    }
    void timing(LiveFlow.Timing t,String stage,long now,int code){
        submit(()->{
            var data=new JSONObject().put("event",t.event()).put("symbol",t.symbol()).put("action",t.operation())
                .put("stage",stage).put("origin",t.origin()).put("source",t.source()).put("bps",t.bps());
            if(t.trigger()>0)data.put("trigger",t.trigger());
            if(now>=t.origin()&&t.origin()>0)data.put("elapsed_ms",now-t.origin());
            if(code>0)data.put("http",code);
            book.insert(now,"TIMING",data);
        });
    }
    void checkpoint(String serialized){
        submit(()->{
            var leg=LogBook.trade(new JSONObject(serialized));
            book.insert(leg.optLong("updated",c.now()),"BROKER",leg);
        });
    }
    void quote(String symbol,JSONObject q,long at,String origin){
        if(symbol==null||q==null)return;
        String k=origin+"|"+symbol;
        if(at-sampled.getOrDefault(k,0L)<1000)return;
        sampled.put(k,at);
        if(origin.equals("REST"))latest.put(symbol,at);
        submit(()->book.insert(at,"QUOTE",LogBook.snapshot(symbol,q,origin,"")));
    }
    private static String why(Exception e){
        if(e instanceof StudySource.Unavailable u)return u.code;
        if(e instanceof IOException)return "NETWORK";
        return "INCOMPLETE_DATA";
    }
    void alert(JSONObject a,boolean fresh,String mode){
        if(a==null)return;
        if(fresh)quietUntil=Math.max(quietUntil,Math.min(c.now(),a.optLong("at",c.now()))+45000);
        String id=a.optString("id"),s=a.optString("symbol");
        long at=a.optLong("at");
        submit(()->book.insert(at,"CONTEXT",new JSONObject().put("event",id).put("mode",mode).put("fresh",fresh)));
        if(!fresh||!LogBook.candidate(a)||!LiveFlow.inSession(at))return;
        try{
            for(int seconds:new int[]{5,15,30}){
                long due=at+seconds*1000L;
                io.schedule(()->{
                    // Live monitoring already receives a stream. Do not compete for broker capacity.
                    if(c.real.priority()||c.signingOut||!source.ready()||c.now()-due>1500||
                        latest.getOrDefault(s,0L)>=due||!LiveFlow.inSession(c.now()))return;
                    try{
                        JSONObject q=source.fetch(s,null,0);long received=c.now();
                        submit(()->book.insert(received,"QUOTE",LogBook.snapshot(s,q,"DELAY_"+seconds,id)));
                    }catch(Exception ignored){/* Missing observations are counted explicitly. */}
                },Math.max(1,due-c.now()),TimeUnit.MILLISECONDS);
            }
            // Let the trading quote arrive first. This independent read cannot hold the trade worker.
            io.schedule(()->{
                try{
                    if(!source.ready()||c.now()-at>30000)return;
                    for(String symbol:new String[]{s,INDEX[0],INDEX[1]}){
                        if(c.now()-at>30000||!source.ready())break;
                        long previous=latest.getOrDefault(symbol,0L);
                        if(previous>=at||!symbol.equals(s)&&at-previous<5000)continue;
                        try{
                            JSONObject q=source.fetch(symbol,null,0);long received=c.now();
                            latest.put(symbol,received);
                            submit(()->book.insert(received,"QUOTE",LogBook.snapshot(symbol,q,"ALERT_READ",id)));
                        }catch(Exception e){
                            String reason=why(e);status("QUOTE",symbol+" · "+reason);
                            if(stopRead(reason))break;
                        }
                    }
                }catch(Exception e){dropped.incrementAndGet();}
            },1200,TimeUnit.MILLISECONDS);
            resume();
        }catch(Exception e){dropped.incrementAndGet();}
    }
    static boolean stopRead(String reason){
        return reason.matches("HTTP_(401|403|429)|DATA_BUDGET|COOLDOWN|PAUSED|LIVE_PRIORITY|OFFLINE|IP_UNVERIFIED");
    }
    /** Arm a local after-close task while the process exists. Opening Logs can recover a missed run. */
    synchronized void resume(){
        try{
            if(probe==null)probe=io.scheduleWithFixedDelay(idle::tick,15,6,TimeUnit.SECONDS);
            if(pulse==null)pulse=io.scheduleWithFixedDelay(this::heartbeat,3,300,TimeUnit.SECONDS);
            long now=c.now();String day=Rules.day(now);
            if(!LiveFlow.inSession(now)&&!day.equals(catchupDay)){
                catchupDay=day;
                io.execute(()->{try{ReviewWorker.catchUp(app,now);}catch(Exception e){status("STUDY","Catch-up pending");}});
            }
            if(!Rules.start(stamp(day,0)))return;
            if(!day.equals(scheduled)){
                scheduled=day;
                io.execute(()->{
                    try{ReviewWorker.schedule(app,day,now);}
                    catch(Exception unavailable){status("STUDY","Background job unavailable. Reopen Logs after close.");}
                });
            }
            long closeAt=stamp(day,LENGTH+2);
            if(now<closeAt){
                if(daily==null||daily.isDone())daily=io.schedule(this::resume,closeAt-now+1000,TimeUnit.MILLISECONDS);
                return;
            }
            if(!lastDaily.equals(day)){lastDaily=day;automaticRuns=0;}
            if(automaticRuns>=2||automaticRuns>0&&!source.ready()||c.real.priority()||now<nextWake)return;
            automaticRuns++;nextWake=now+300000;
            afterClose(day);
        }catch(Exception ignored){dropped.incrementAndGet();}
    }
    Future<Boolean> afterClose(String day){
        return io.submit(()->{
            if(c.real.priority()||LiveFlow.inSession(c.now())||exporting.get()||c.now()<stamp(day,LENGTH+2))return true;
            try{
                if(!c.db.init())return true;
                var all=LogBook.signals(c.db,day);
                String status;
                try{status=enrich(day,all,false);}catch(Exception e){status=why(e);}
                flush();if(c.real.priority()||exporting.get())return true;
                idle.settleCached(day);
                var report=new DayReview(this,day,all);
                report.run(true);
                if(store.report(day).isEmpty()){
                    status("STUDY","Pending · no saved review for "+day);
                    return true;
                }
                ReviewWorker.dates(app).edit().remove(day).apply();
                status("STUDY",report.headline+" · "+day);c.db.revision++;
                return report.unverified>0||report.missingMinutes>0&&!"CHECKED".equals(status);
            }catch(Exception ex){status("STUDY","Review incomplete · retry in Logs");return true;}
        });
    }
    void study(String day,Done done){
        if(!exporting.compareAndSet(false,true)){done.finish(false,"A review or export is in progress");return;}
        io.execute(()->{
            boolean ok=false;String message;
            try{
                var all=LogBook.signals(c.db,day);
                boolean online=!c.real.priority()&&!LiveFlow.inSession(c.now())&&c.now()>=stamp(day,LENGTH+2);
                if(online)try{enrich(day,all,true);}catch(Exception ignored){}
                flush();idle.settleCached(day);
                var report=new DayReview(this,day,all);report.run(online);message=report.report;ok=true;
                if(!store.report(day).isEmpty())ReviewWorker.dates(app).edit().remove(day).apply();
            }catch(Exception ex){message="Review unavailable. Original trading records remain on the device.";}
            exporting.set(false);progress="";done.finish(ok,message);
        });
    }
    String enrich(String day,List<JSONObject> alerts,boolean interactive)throws Exception{
        long now=c.now(),began=SystemClock.elapsedRealtime();
        int to=(int)Math.min(LENGTH,Math.floorDiv(now-stamp(day,0),60000L));
        if(to<1)return "NO_COMPLETED_MINUTES";
        if(!Rules.start(stamp(day,0)))return "OUTSIDE_NORMAL_CALENDAR";
        if(c.real.priority())return "LIVE_PRIORITY";
        if(!source.ready())return "OFFLINE_CACHE";
        if(LiveFlow.inSession(now)&&(c.watching>0||c.following()))return "MONITORING_PRIORITY";
        List<String> work=new ArrayList<>(LogBook.universe(alerts));
        int failures=0;
        for(int i=0;i<work.size();i++){
            if(!interactive&&exporting.get())return "EXPORT_IN_PROGRESS";
            if(SystemClock.elapsedRealtime()-began>60000)return "TIME_BUDGET";
            if(c.real.priority()||c.busy||!source.ready())return "PAUSED";
            String s=work.get(i);var prev=book.cache(day,s);
            if(interactive)progress="Checking minute data · "+(i+1)+" / "+work.size();
            if(prev.data().count<to&&(prev.at()==0||now-prev.at()>45000||
                  prev.at()<stamp(day,LENGTH+2)&&now>=stamp(day,LENGTH+2))){
                try{
                    JSONObject response=source.fetch(s,day,to);
                    Series series=StudySource.normalize(day,to,response);
                    for(int k=0;k<to;k++)if(series.bars[k]==null&&prev.data().bars[k]!=null)series.add(k,prev.data().bars[k]);
                    book.put(day,s,c.now(),series.count>=to?"OK":"PARTIAL",series);
                    failures=0;
                }catch(Exception ex){
                    String reason=why(ex);
                    if(stopRead(reason))return reason;
                    book.put(day,s,c.now(),reason,prev.data());
                    if(reason.equals("NETWORK")&&++failures>=2)return "NETWORK";
                }
            }
            for(int ix=0;ix<INDEX.length;ix++)if(INDEX[ix].equals(s)&&book.cache(day,s).data().count<to&&!work.contains(PROXY[ix]))
                work.add(i+1,PROXY[ix]);
        }
        return "CHECKED";
    }
    interface Done {void finish(boolean success,String message);}
    interface Sink {OutputStream open()throws Exception;}
    void export(String day,Sink target,Done done){
        if(!exporting.compareAndSet(false,true)){done.finish(false,"A log export is already running");return;}
        progress="Preparing local logs…";
        io.execute(()->{
            boolean ok=false;String message;
            try{
                var alerts=LogBook.signals(c.db,day);
                String status;
                try{status=enrich(day,alerts,true);}catch(Exception ex){status=why(ex);}
                progress="Writing the daily ZIP…";flush();
                idle.settleCached(day);
                var report=new DailyZip(this,day,alerts,status);
                report.reviewOnline=!c.real.priority()&&!LiveFlow.inSession(c.now());
                try(var out=target.open()){
                    if(out==null)throw new IOException();
                    report.write(out);
                }
                ok=true;message=report.summary();
            }catch(Exception e){message="Could not finish the ZIP. The original logs are still on this phone.";}
            progress=message;exporting.set(false);done.finish(ok,message);
        });
    }
}
