package com.multify.intraday;
import android.content.*;
import android.os.SystemClock;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Single writer for quote decisions. An arriving exit can cancel a pending BUY while HTTP is in flight. */
final class Collector {
    private static Collector instance;
    static synchronized Collector get(Context c){if(instance==null)instance=new Collector(c.getApplicationContext());return instance;}
    final Journal db;final ReadOnly api;final History history;final BrokerDesk desk;
    final ScheduledThreadPoolExecutor lane=new ScheduledThreadPoolExecutor(1);
    final ExecutorService account=Executors.newSingleThreadExecutor();
    final Map<String,JSONObject> watch=new LinkedHashMap<>();
    final Map<String,Long> previous=new HashMap<>();
    final Map<String,String> newest=new ConcurrentHashMap<>();
    final QuoteQueue queue=new QuoteQueue();
    private ScheduledFuture<?> timer;
    volatile int watching;volatile long lastSample,lastReadMs,lastActionMs;
    volatile String lastAction="";
    volatile boolean busy;private volatile long generation;
    private Collector(Context c){
        this(c,new ReadOnly(c));
        api.monitorNetwork(()->{
            desk.cancel("Network changed");
            db.prefs.edit().putBoolean("pause",true).apply();db.revision++;
        });
        if(db.prefs.getBoolean("sample",false))db.prefs.edit().putBoolean("pause",true).apply();
    }
    private final java.util.function.LongSupplier clock;
    long now(){return clock.getAsLong();}
    Collector(Context c,ReadOnly reads){this(c,reads,System::currentTimeMillis);}
    Collector(Context c,ReadOnly reads,java.util.function.LongSupplier time){
        clock=time;
        db=Journal.get(c);api=reads;history=new History(this);desk=new BrokerDesk(this);lane.setRemoveOnCancelPolicy(true);
    }
    boolean enabled(){return db.prefs.getBoolean("sample",false)&&api.valid();}
    boolean allow(){return !db.prefs.getBoolean("pause",false);}
    boolean following(){return enabled()&&allow();}
    synchronized boolean follow(boolean active){
        if(active&&(!api.valid()||!SignalListener.connected||!db.error.isEmpty()))return false;
        var edit=db.prefs.edit().putBoolean("pause",!active);
        if(active)edit.putBoolean("sample",true).putLong("followFrom",now());
        if(!edit.commit())return false;
        db.revision++;resume();return true;
    }
    interface Task {void run()throws Exception;}
    synchronized void run(Task task){
        if(busy)return;busy=true;
        long expected=generation;
        account.execute(()->{try{if(generation==expected)task.run();}catch(Exception e){fault("",e);}finally{if(generation!=expected)api.forget();busy=false;db.revision++;}});
    }
    void fault(String s,Exception e){
        api.last=e instanceof ReadOnly.Fault?((ReadOnly.Fault)e).label:"Read failed • check network and schema";
        if(api.last.startsWith("403")||api.last.startsWith("401"))db.prefs.edit().putBoolean("sample",false).apply();
        db.note(s,api.last);
    }
    void expireOld(long now)throws Exception{
        synchronized(db){
            var engine=db.engine(true);
            for(String s:engine.symbols())if(!Rules.day(engine.started(s)).equals(Rules.day(now)))
                db.step(true,"GAP",s,UUID.randomUUID().toString(),now,0,0,0,false);
        }
    }
    void resume(){
        lane.execute(()->{
            if(!db.init())return;
            long now=now();
            try{expireOld(now);}catch(Exception e){fault("",e);return;}
            if(!enabled()){reschedule();return;}
            // Fetch the master before an alert if this session did not already load it.
            try{api.master();}catch(Exception e){fault("",e);}
            Map<String,JSONObject> last=new LinkedHashMap<>();
            for(JSONObject row:db.latest("SIGNAL",500))if(eligible(row,now)&&db.engine(true).open(row.optString("symbol")))last.putIfAbsent(row.optString("symbol"),row);
            for(JSONObject row:last.values()){
                String s=row.optString("symbol");newest.putIfAbsent(s,row.optString("id"));
                if(row.optString("id").equals(newest.get(s)))track(row,now);
            }
            reschedule();
        });
    }
    void paceChanged(){lane.execute(()->{queue.wake();reschedule();});}
    static boolean eligible(JSONObject e,long now){
        return "Observed".equals(e.optString("state"))&&Rules.day(e.optLong("at")).equals(Rules.day(now))&&SignalParser.valid(e.optString("symbol"));
    }
    void onSignal(JSONObject e){onSignal(e,false);}
    void onSignal(JSONObject e,boolean fresh){
        if(e.optBoolean("paused")||"SAFETY_PAUSE".equals(e.optString("type")))desk.cancel("Safety pause");
        long now=now();if(!eligible(e,now))return;
        newest.put(e.optString("symbol"),e.optString("id"));
        lane.execute(()->{track(e,now());reschedule();});
        desk.offer(e,fresh);
    }
    void track(JSONObject e,long now){
        if(!enabled()||!eligible(e,now))return;
        String s=e.optString("symbol");
        if(!db.engine(true).open(s)&&(!allow()||!afterStart(e)))return;
        JSONObject pending=watch.get(s);
        if(pending!=null&&"BOOK_PROFIT".equals(pending.optString("type"))&&db.engine(true).open(s)&&
            !db.has("event-"+pending.optString("id"))&&!"BOOK_PROFIT".equals(e.optString("type"))){
            db.note(s,"New entry held while exit awaits a quote");return;
        }
        watch.put(s,e);queue.alert(s,"BOOK_PROFIT".equals(e.optString("type")));watching=queue.size();
    }
    private boolean afterStart(JSONObject e){
        long t=db.prefs.getLong("followFrom",0);
        return t==0||(e.optBoolean("receivedWhileOn")&&e.optLong("post")>t&&e.optLong("at")>t);
    }
    private void reschedule(){
        if(timer!=null)timer.cancel(false);timer=null;
        if(!enabled()||queue.size()==0)return;
        long delay=Math.max(queue.waitMs(SystemClock.elapsedRealtime()),api.until-System.currentTimeMillis());
        timer=lane.schedule(this::sample,Math.min(60000,delay),TimeUnit.MILLISECONDS);
    }
    private void drop(String s){
        watch.remove(s);queue.forget(s);previous.remove(s);watching=queue.size();
    }
    private void sample(){
        timer=null;if(!enabled()||watch.isEmpty())return;
        long now=System.currentTimeMillis();
        if(now<api.until){reschedule();return;}
        long sent=SystemClock.elapsedRealtime();
        String s=queue.next(sent);
        if(s==null){reschedule();return;}
        JSONObject signal=watch.get(s);boolean fast=false;
        try{
            String session=Rules.session(now);
            if(!Rules.day(now).equals(Rules.day(signal.optLong("at")))||session.startsWith("Closed")||
                    session.startsWith("Outside")||session.startsWith("Calendar")){
                synchronized(db){if(db.engine(true).active(s))db.step(true,"GAP",s,UUID.randomUUID().toString(),now,0,0,0,false);}
                drop(s);return;
            }
            expireOld(now);api.master();ReadOnly.Instrument in=api.symbols.get(s);
            if(in==null){drop(s);db.note(s,"Symbol absent from today's NSE EQ list");return;}
            long start=System.currentTimeMillis();JSONObject q=api.quote(s);
            long receipt=System.currentTimeMillis();lastSample=receipt;lastReadMs=receipt-start;
            if(!enabled()||!Rules.day(start).equals(Rules.day(receipt)))return;
            fast=process(s,signal,in,q,start,receipt);
            if(!db.engine(true).open(s)&&(db.has("event-"+signal.optString("id"))||db.has("skip-"+signal.optString("id"))
                  ||receipt-signal.optLong("at")>30000))drop(s);
        }catch(Exception e){fault(s,e);}
        finally{queue.complete(s,sent,fast);reschedule();}
    }
    /** Deterministic decision path shared by recorded quotes and tests. */
    boolean process(String s,JSONObject signal,ReadOnly.Instrument in,JSONObject q,long start,long receipt)throws Exception{
        double b=q.optDouble("bid_price",0),a=q.optDouble("offer_price",0);
        long buy=q.optLong("bid_quantity"),sell=q.optLong("offer_quantity"),trade=q.optLong("last_trade_time");
        String reason=Rules.fresh(trade,receipt,previous.getOrDefault(s,0L),b,a,buy,sell);
        String link=signal.getString("id"),kind=signal.optString("type"),id=UUID.randomUUID().toString(),op="OBSERVE";
        long age=receipt-signal.getLong("at"),sincePost=receipt-signal.optLong("post",signal.getLong("at"));
        boolean direct=kind.equals("SHORT_OBSERVATION"),book=kind.equals("BOOK_PROFIT");
        boolean isFresh=age>=0&&age<=30000&&sincePost<=30000&&sincePost>=-1000;
        boolean wide=b>0&&(a-b)/b>.003;
        if(receipt<start||receipt-start>3000)reason="Slow or reordered response";
        String window=Rules.session(receipt);
        if(!window.equals("Study window")&&!window.equals("Exits only")&&!window.equals("Close studies"))reason="Outside session";
        synchronized(db){
            ShadowEngine engine=db.engine(true);
            boolean active=engine.active(s),open=engine.open(s);
            boolean done=db.has("event-"+link)||db.has("skip-"+link);
            Actions current=db.actions();
            Actions choice=new Actions(current.bits()&signal.optInt("actions",current.bits()));
            boolean allowed=allow()&&Rules.start(receipt)&&in.intraday()&&in.lot()==1&&!wide;
            boolean permit=allowed&&!signal.optBoolean("paused")&&afterStart(signal)&&start>=signal.optLong("at");
            double cash=db.budget(s);
            boolean skip=false;
            if(reason.isEmpty()){
                previous.put(s,trade);
                if(active&&window.equals("Close studies"))op="END";
                else if(book&&!done){
                    if(!active||engine.booked(s)||engine.started(s)>signal.getLong("at")){reason="No matching open call";skip=true;}
                    else{
                        if(!isFresh||start<signal.getLong("at")){
                            reason="Expired SELL • keep existing stops";skip=true;
                        }else op="BOOK";
                        if(cash<b||buy<Math.floor(cash/b)||!link.equals(newest.getOrDefault(s,link)))permit=false;
                    }
                }else if(!book&&!done&&(direct||kind.equals("RELEASE"))){
                    if(!link.equals(newest.getOrDefault(s,link)))reason="Superseded alert";
                    else if(open||active&&!engine.booked(s))reason="Call already active";
                    else if(!isFresh)reason="Entry expired";
                    else if(!permit)reason=wide?"Wide spread":"Paused, cutoff or MIS unavailable";
                    else reason=choice.entryBlock(direct,cash,signal.optDouble("low"),signal.optDouble("high"),b,a,buy,sell);
                    if(reason.isEmpty())op=direct?"SHORT":"BUY";else skip=true;
                }
                if(skip)db.save(new JSONObject().put("kind","FAULT").put("symbol",s).put("at",receipt).put("id","skip-"+link).put("reason",reason));
                if(op.equals("OBSERVE")&&active&&(open||!engine.booked(s)))op="TICK";
                if(!op.equals("OBSERVE")){
                    boolean alert=op.equals("BUY")||op.equals("SHORT")||op.equals("BOOK");
                    String event=alert?"event-"+link:id;
                    if(!db.step(true,op,s,event,receipt,b,a,in.tick(),alert?permit:allowed,alert?choice:current))reason="Duplicate or missing campaign";
                    else if(alert){
                        lastActionMs=age;lastAction=s+" · "+engine.result(s,op,receipt);
                    }
                }
            }
            db.save(new JSONObject().put("id","q-"+id).put("kind","OBS").put("at",receipt).put("symbol",s)
                .put("link",link).put("lastTrade",trade).put("networkMs",receipt-start).put("signalAge",age)
                .put("bid",b).put("ask",a).put("bidQty",buy).put("askQty",sell).put("ltp",q.optDouble("last_price",0))
                .put("volume",q.optLong("volume")).put("op",op).put("reason",reason));
            api.last=s+" • "+(reason.isEmpty()?op:reason);
            return db.fast()&&(engine.open(s)||(!done&&!skip&&isFresh));
        }
    }
    void stop(){
        generation++;desk.cancel("Signed out");history.running=false;db.prefs.edit().putBoolean("sample",false).commit();
        lane.execute(()->{watch.clear();queue.clear();watching=0;previous.clear();newest.clear();api.forget();reschedule();db.revision++;});
    }
}
