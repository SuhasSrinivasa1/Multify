package com.multify.intraday;
import android.content.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** One bounded-frequency snapshot loop shared by UI and listener. */
final class Collector {
    private static Collector instance;
    static synchronized Collector get(Context c){if(instance==null)instance=new Collector(c.getApplicationContext());return instance;}
    final Journal db;final ReadOnly api;final History history;
    final ScheduledThreadPoolExecutor lane=new ScheduledThreadPoolExecutor(1);
    final Map<String,JSONObject> watch=new LinkedHashMap<>();
    final Map<String,Long> previous=new HashMap<>();
    volatile int watching;volatile long lastSample;
    volatile boolean busy;boolean scheduled;
    private Collector(Context c){db=Journal.get(c);api=new ReadOnly(c);history=new History(this);lane.setRemoveOnCancelPolicy(true);}
    boolean enabled(){return db.prefs.getBoolean("sample",false)&&api.valid();}
    boolean allow(){return !db.prefs.getBoolean("pause",false);}
    interface Task {void run()throws Exception;}
    synchronized void run(Task task){
        if(busy)return;busy=true;
        lane.execute(()->{try{task.run();}catch(Exception e){fault("",e);}finally{busy=false;db.revision++;}});
    }
    void fault(String s,Exception e){
        api.last=e instanceof ReadOnly.Fault?((ReadOnly.Fault)e).label:"Read failed • check network and schema";
        if(api.last.startsWith("403")||api.last.startsWith("401"))db.prefs.edit().putBoolean("sample",false).apply();
        db.note(s,api.last);
    }
    void expireOld(long now)throws Exception{
        synchronized(db){
            for(String s:db.engine(true).symbols()){
                String id=db.engine(true).campaign(s);
                for(var p:db.engine(true).positions())if(id.equals(p.campaign)&&!Rules.day(p.enteredAt).equals(Rules.day(now))){
                    db.step(true,"GAP",s,UUID.randomUUID().toString(),now,0,0,0,false);break;
                }
            }
        }
    }
    void resume(){
        lane.execute(()->{
            if(!db.init())return;
            long now=System.currentTimeMillis();
            try{expireOld(now);}catch(Exception e){fault("",e);return;}
            if(!enabled())return;
            List<JSONObject> latest=db.latest("SIGNAL",500);Collections.reverse(latest);
            for(JSONObject row:latest)track(row,now);schedule(0);
        });
    }
    void onSignal(JSONObject e){lane.execute(()->{track(e,System.currentTimeMillis());schedule(0);});}
    void track(JSONObject e,long now){
        if(!enabled()||!"Observed".equals(e.optString("state"))||!Rules.day(e.optLong("at")).equals(Rules.day(now)))return;
        String s=e.optString("symbol");if(!SignalParser.valid(s))return;watch.put(s,e);watching=watch.size();
    }
    void schedule(long ms){
        if(scheduled||watch.isEmpty()||!enabled())return;
        scheduled=true;lane.schedule(this::sample,ms,TimeUnit.MILLISECONDS);
    }
    void sample(){
        scheduled=false;if(!enabled()||watch.isEmpty())return;
        long now=System.currentTimeMillis();
        if(now<api.until){schedule(Math.min(60000,api.until-now));return;}
        String s=watch.keySet().iterator().next();JSONObject signal=watch.remove(s);
        if(!Rules.day(now).equals(Rules.day(signal.optLong("at")))||Rules.session(now).startsWith("Closed")||
            Rules.session(now).startsWith("Outside")||Rules.session(now).startsWith("Calendar")){
            try{if(db.engine(true).active(s))db.step(true,"GAP",s,UUID.randomUUID().toString(),now,0,0,0,false);}catch(Exception e){fault(s,e);}
            watching=watch.size();schedule(10);return;
        }
        watch.put(s,signal);long delay=Math.max(400,5000/watch.size());
        try{
            expireOld(now);api.master();ReadOnly.Instrument in=api.symbols.get(s);
            if(in==null){watch.remove(s);db.note(s,"Symbol absent from today's NSE EQ list");return;}
            long start=System.currentTimeMillis();JSONObject q=api.quote(s);
            long receipt=System.currentTimeMillis();lastSample=receipt;
            if(!enabled()||!Rules.day(start).equals(Rules.day(receipt)))return;
            double b=q.optDouble("bid_price",0),a=q.optDouble("offer_price",0);
            long buy=q.optLong("bid_quantity"),sell=q.optLong("offer_quantity"),trade=q.optLong("last_trade_time");
            String reason=Rules.reject(trade,receipt,previous.getOrDefault(s,0L),b,a,buy,sell);
            String link=signal.getString("id"),kind=signal.optString("type"),id=UUID.randomUUID().toString(),op="OBSERVE";
            long age=receipt-signal.getLong("at");
            double lo=signal.optDouble("low"),hi=signal.optDouble("high");
            boolean startOk=allow()&&Rules.start(receipt)&&in.intraday()&&in.lot()==1;
            synchronized(db){
                ShadowEngine engine=db.engine(true);
                boolean active=engine.active(s);
                if(reason.isEmpty()){
                    previous.put(s,trade);
                    if(active&&Rules.session(receipt).equals("Close studies"))op="END";
                    else if(active&&kind.equals("BOOK_PROFIT")&&!db.has("event-"+link)){
                        if(age<=30000)op="BOOK";else op="GAP";
                    }else if(active)op="TICK";
                    else if(kind.equals("RELEASE")&&!db.has("event-"+link)&&!db.has("skip-"+link)){
                        if(!startOk)reason="Paused, cutoff or MIS unavailable";
                        else if(age>30000||age<0)reason="Entry expired";
                        else if(a>hi*1.005||a<lo*.995)reason="Price drift";
                        else if(db.budget()<a||sell<Math.floor(db.budget()/a)||buy<Math.floor(db.budget()/b))reason="Budget or depth";
                        else op="BUY";
                    }
                    if(op.equals("OBSERVE")&&!active&&kind.equals("RELEASE")&&!reason.isEmpty()&&!db.has("skip-"+link))
                        db.save(new JSONObject().put("kind","FAULT").put("symbol",s).put("at",receipt).put("id","skip-"+link).put("reason",reason));
                    if(!op.equals("OBSERVE")){
                        String event=op.equals("BUY")||op.equals("BOOK")?"event-"+link:id;
                        if(!db.step(true,op,s,event,receipt,b,a,in.tick(),startOk))reason="Duplicate or missing campaign";
                    }
                }
                db.save(new JSONObject().put("id","q-"+id).put("kind","OBS").put("at",receipt).put("symbol",s)
                    .put("link",link).put("lastTrade",trade).put("networkMs",receipt-start).put("signalAge",age)
                    .put("bid",b).put("ask",a).put("bidQty",buy).put("askQty",sell).put("ltp",q.optDouble("last_price",0))
                    .put("volume",q.optLong("volume")).put("op",op).put("reason",reason));
            }
            api.last=s+" • "+(reason.isEmpty()?op:reason);
        }catch(Exception e){fault(s,e);delay=Math.max(3000,delay);}
        finally{watching=watch.size();schedule(delay);}
    }
    void stop(){history.running=false;db.prefs.edit().putBoolean("sample",false).commit();lane.execute(()->{watch.clear();watching=0;previous.clear();api.clear();db.revision++;});}
}
