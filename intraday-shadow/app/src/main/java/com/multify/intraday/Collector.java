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
    final LiveDesk real;final MarketLogs logs;final DailySession daily;
    volatile boolean signingOut;
    final Notices notice;final GrowwFeed feed;final BrokerMonitor broker;
    final ExecutorService reads=Executors.newSingleThreadExecutor();
    final Map<String,Long> streamed=new HashMap<>(),applied=new HashMap<>();
    final Map<String,Long> delays=new HashMap<>();
    private boolean inFlight,bootstrapped;
    private final long born=System.currentTimeMillis();
    private boolean heartbeat;
    private long brokerAt;
    private volatile boolean loading;
    static final long RETRY=3000;
    volatile int watching;volatile long lastSample,lastReadMs,lastActionMs;
    volatile String lastAction="";
    volatile boolean busy;private volatile long generation;
    private Collector(Context c){
        this(c,new ReadOnly(c));
        api.monitorNetwork(()->{
            if(real.armed||real.starting||!real.safeToConnect())real.pause("Network changed · check Groww");
            desk.cancel("Network changed");notice.warn("Network changed. Reconnect Groww and check open trades.");
            db.prefs.edit().putBoolean("pause",true).apply();db.revision++;
        });
        if(db.prefs.getBoolean("sample",false))db.prefs.edit().putBoolean("pause",true).apply();
    }
    private final java.util.function.LongSupplier clock;
    long now(){return clock.getAsLong();}
    Collector(Context c,ReadOnly reads){this(c,reads,System::currentTimeMillis);}
    Collector(Context c,ReadOnly reads,java.util.function.LongSupplier time){
        clock=time;notice=new Notices(c);broker=new BrokerMonitor(this);
        db=Journal.get(c);api=reads;history=new History(this);desk=new BrokerDesk(this);feed=new GrowwFeed(this);real=new LiveDesk(this,c);lane.setRemoveOnCancelPolicy(true);
        logs=new MarketLogs(c,this);api.logs=logs;notice.logs=logs;
        daily=new DailySession(this,c);
    }
    boolean enabled(){return db.prefs.getBoolean("sample",false)&&api.valid();}
    volatile DayRisk paperRisk;
    volatile String paperDay="";
    boolean paperLocked(long at){return db.prefs.contains("paperLoss."+Rules.day(at));}
    boolean allow(){return !db.prefs.getBoolean("pause",false)&&!paperLocked(now());}
    private boolean updatePaper(DayRisk r,long at){
        paperDay=Rules.day(at);paperRisk=r;
        if(!paperLocked(at)&&r.hit()){
            db.prefs.edit().putLong("paperLoss."+paperDay,Math.round(r.net()*100)).putBoolean("pause",true).commit();
            logs.status("DAILY_LOCK","Simulation net paise "+Math.round(r.net()*100));
            notice.warn("Simulation · "+DayRisk.LOCK);db.revision++;
        }
        return paperLocked(at);
    }
    boolean following(){return enabled()&&allow();}
    synchronized boolean follow(boolean active){
        if(active&&(paperLocked(now())||!api.valid()||!SignalListener.connected||!db.error.isEmpty()))return false;
        var edit=db.prefs.edit().putBoolean("pause",!active);
        if(active)edit.putBoolean("sample",true).putLong("followFrom",now());
        if(!edit.commit())return false;
        logs.status("SIMULATION",active?"ON":"OFF");db.revision++;resume();return true;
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
        db.note(s,api.last);if(enabled()||db.prefs.getBoolean("sample",false)||api.last.startsWith("401")||api.last.startsWith("403"))notice.warn(api.last);
    }
    void expireOld(long now)throws Exception{
        synchronized(db){
            var engine=db.engine(true);
            for(String s:engine.symbols())if(!Rules.day(engine.started(s)).equals(Rules.day(now)))
                db.step(true,"GAP",s,UUID.randomUUID().toString(),now,0,0,0,false);
        }
    }

    void liveSubscriptions(){lane.execute(this::subscriptions);}
    private void subscriptions(){
        Map<String,String> symbols=new HashMap<>();
        for(String s:watch.keySet()){
            ReadOnly.Instrument info=api.symbols.get(s);
            if(info!=null&&!info.exchangeToken().isEmpty())symbols.put(s,info.exchangeToken());
        }
        Set<String> liveNames=new HashSet<>(real.symbols);liveNames.addAll(real.preflight);
        for(String s:liveNames){
            var i=api.symbols.get(s);
            if(i!=null&&!i.exchangeToken().isEmpty())symbols.put(s,i.exchangeToken());
        }
        feed.sync((enabled()&&(allow()||!watch.isEmpty()))||real.priority(),symbols);
    }
    private void warm(){
        if(loading||!enabled()||Rules.day(now()).equals(api.tradingDay))return;
        loading=true;
        reads.execute(()->{
            try{api.master();}catch(Exception e){fault("",e);}
            finally{loading=false;lane.execute(this::subscriptions);}
        });
    }
    void resume(){
        logs.resume();real.standby.resume();
        lane.execute(()->{
            if(!db.init()){notice.warn("Cannot recover the trade journal");return;}
            long now=now();
            try{
                expireOld(now);
                if(!bootstrapped){
                    bootstrapped=true;
                    for(var row:db.unfinished(born-1))finish(row,now,"Interrupted · no automatic replay");
                }
                if(enabled()){
                    warm();
                    for(String s:db.engine(true).symbols()){
                        if(!db.engine(true).open(s)||watch.containsKey(s))continue;
                        JSONObject row=db.monitor(s);
                        if(row==null){notice.warn(s+" · Trade monitoring needs review");continue;}
                        newest.putIfAbsent(s,row.optString("id"));
                        track(row,now);
                    }
                    if(!heartbeat){heartbeat=true;lane.schedule(this::health,5,TimeUnit.SECONDS);}
                }
            }catch(Exception e){fault("",e);}
            subscriptions();reschedule();
        });
    }
    private void health(){
        long t=now();
        if(!enabled()){
            heartbeat=false;subscriptions();
            if(!watch.isEmpty()||allow()&&db.prefs.getBoolean("sample",false))notice.warn("Groww session ended. Check open trades.");
            return;
        }
        if(following()&&t>=brokerAt){brokerAt=t+60000;broker.refresh();}
        for(String s:new ArrayList<>(watch.keySet())){
            var row=watch.get(s);if(row==null)continue;
            if(t-row.optLong("at")>30000)finish(row,t,"No eligible price before expiry");
            if(db.engine(true).open(s)&&t-applied.getOrDefault(s,row.optLong("at"))>6000)
                notice.warn(s+" · No fresh quote. Simulated stop monitoring delayed.");
            if(!pending(row)&&!db.engine(true).open(s))drop(s);
        }
        if(following()||!watch.isEmpty())warm();
        lane.schedule(this::health,5,TimeUnit.SECONDS);
    }
    void paceChanged(){lane.execute(()->{queue.wake();reschedule();});}
    static boolean eligible(JSONObject e,long now){
        return "Observed".equals(e.optString("state"))&&Rules.day(e.optLong("at")).equals(Rules.day(now))&&SignalParser.valid(e.optString("symbol"));
    }
    private boolean pending(JSONObject e){
        JSONObject a=db.action(e.optString("id"));return a==null||a.has("retryUntil");
    }
    void finish(JSONObject e,long t,String why){
        synchronized(db){
            String id=e.optString("id"),s=e.optString("symbol");
            JSONObject a=db.action(id);
            if(a!=null&&!a.has("retryUntil"))return;
            boolean retry=a!=null;
            String msg=retry?a.optString("result").replace("Short waiting for price","Short skipped · "+why):why;
            try{
                db.save(new JSONObject().put("id",(retry?"pass-":"skip-")+id).put("kind","FAULT")
                    .put("symbol",s).put("at",t).put("reason",msg));
                delays.remove(id);
                if(e.optBoolean("receivedWhileOn")&&!e.optBoolean("paused")){
                    lastAction=s+" · "+msg;lastActionMs=Math.max(0,t-e.optLong("at"));notice.warn(lastAction);
                }
            }catch(Exception ex){notice.warn("Alert record failed. Check storage.");}
        }
    }
    void onSignal(JSONObject e){onSignal(e,false);}
    void onSignal(JSONObject e,boolean fresh){
        String mode=real.armed?"LIVE":real.operating()?"SUPERVISION":following()?"SIMULATION":"OFF";
        boolean routed=real.route(e,fresh);
        try{logs.alert(e,fresh,mode);}catch(RuntimeException ignored){logs.dropped.incrementAndGet();}
        if(routed)return;
        if(e.optBoolean("paused")||"SAFETY_PAUSE".equals(e.optString("type")))desk.cancel("Safety pause");
        long now=now();
        if(!eligible(e,now)){
            if("Observed".equals(e.optString("state")))lane.execute(()->finish(e,now,"Expired signal"));
            else if(fresh&&following()&&("UNKNOWN".equals(e.optString("type"))||"Stale signal".equals(e.optString("state"))||
                    "SAFETY_PAUSE".equals(e.optString("type"))))notice.warn("Multify · "+e.optString("state"));
            return;
        }
        newest.put(e.optString("symbol"),e.optString("id"));
        lane.execute(()->{track(e,now());reschedule();});
        desk.offer(e,fresh);
    }
    void track(JSONObject e,long now){
        String s=e.optString("symbol"),id=e.optString("id");
        if(!enabled()||!eligible(e,now)){finish(e,now,"Following off or session expired");return;}
        boolean open=db.engine(true).open(s);
        if(!open&&(!allow()||!afterStart(e))){finish(e,now,"New entries paused");return;}
        JSONObject old=watch.get(s);
        if(old!=null&&!old.optString("id").equals(id)&&pending(old)){
            if("BOOK_PROFIT".equals(old.optString("type"))&&open&&!db.has("event-"+old.optString("id"))){
                newest.replace(s,id,old.optString("id"));finish(e,now,"Earlier SELL waiting for a quote");return;
            }
            finish(old,now,"Superseded by newer alert");
        }
        watch.put(s,e);queue.alert(s,"BOOK_PROFIT".equals(e.optString("type")));watching=queue.size();
        subscriptions();
        if(pending(e)){
            long delay=Math.max(1,Math.min(e.optLong("at"),e.optLong("post",e.optLong("at")))+30001-now);
            lane.schedule(()->{
                if(pending(e))finish(e,now(),"No eligible quote before expiry");
                if(watch.get(s)==e&&!db.engine(true).open(s))drop(s);
            },delay,TimeUnit.MILLISECONDS);
        }
    }
    private boolean afterStart(JSONObject e){
        long t=db.prefs.getLong("followFrom",0);
        return t==0||(e.optBoolean("receivedWhileOn")&&e.optLong("post")>t&&e.optLong("at")>t);
    }
    private void reschedule(){
        if(timer!=null)timer.cancel(false);timer=null;
        if(inFlight||!enabled()||queue.size()==0)return;
        long delay=Math.max(queue.waitMs(SystemClock.elapsedRealtime()),api.until-now());
        timer=lane.schedule(this::sample,Math.min(60000,delay),TimeUnit.MILLISECONDS);
    }
    private void drop(String s){
        watch.remove(s);queue.forget(s);streamed.remove(s);previous.remove(s);watching=queue.size();subscriptions();
    }
    private boolean session(String s,JSONObject e,long t)throws Exception{
        String window=Rules.session(t);
        if(!Rules.day(t).equals(Rules.day(e.optLong("at")))||window.startsWith("Closed")||
              window.startsWith("Outside")||window.startsWith("Calendar")){
            synchronized(db){
                finish(e,t,window);
                if(db.engine(true).active(s))db.step(true,"GAP",s,UUID.randomUUID().toString(),t,0,0,0,false);
            }
            drop(s);return false;
        }
        return true;
    }
    /** Only this decision lane can advance a position. HTTP cannot stall the stream. */
    void push(String s,JSONObject q,long received){
        JSONObject e=watch.get(s);
        if(e==null||received<e.optLong("at")||!enabled())return;
        try{
            long t=now();
            if(!session(s,e,t)||t-received>1000||t<received)return;
            ReadOnly.Instrument in=api.symbols.get(s);
            if(in==null||!Rules.day(t).equals(api.tradingDay))return;
            long stamp=q.getLong("last_trade_time");
            if(stamp>t||t-stamp>3000||stamp<previous.getOrDefault(s,0L))return;
            if(pending(e)&&stamp/1000<e.optLong("at")/1000)return;
            // Streaming depth timestamps can have only second resolution. Never use a pre-alert receipt.
            process(s,e,in,q,received,t);
            streamed.put(s,t);
            if(!db.engine(true).open(s)&&!pending(e))drop(s);
        }catch(Exception ex){fault(s,ex);}
    }
    private void sample(){
        timer=null;if(!enabled()||watch.isEmpty())return;
        long t=now(),sent=SystemClock.elapsedRealtime();
        if(t<api.until){reschedule();return;}
        String s=queue.next(sent);if(s==null){reschedule();return;}
        JSONObject e=watch.get(s);
        try{
            if(e==null||!session(s,e,t)){reschedule();return;}
            if(t-streamed.getOrDefault(s,0L)<900&&!pending(e)){
                queue.complete(s,sent,true);reschedule();return;
            }
            inFlight=true;long epoch=api.epoch;
            reads.execute(()->fetch(s,e,epoch,sent));
        }catch(Exception ex){inFlight=false;fault(s,ex);queue.complete(s,sent,false);reschedule();}
    }
    private void fetch(String s,JSONObject e,long epoch,long sent){
        try{
            api.master();
            ReadOnly.Instrument in=api.symbols.get(s);
            long start=now();
            JSONObject q=in==null?null:api.quote(s);
            lane.execute(()->{
                boolean fast=false;
                try{
                    long t=now();
                    if(watch.get(s)!=e||api.epoch!=epoch||!enabled()||!session(s,e,t))return;
                    if(in==null){finish(e,t,"Symbol absent from today's NSE EQ list");drop(s);return;}
                    if(streamed.getOrDefault(s,0L)>=start&&!pending(e)){fast=true;return;}
                    lastSample=t;lastReadMs=t-start;
                    fast=process(s,e,in,q,start,t);
                    if(!db.engine(true).open(s)&&!pending(e))drop(s);
                }catch(Exception ex){fault(s,ex);}
                finally{inFlight=false;queue.complete(s,sent,fast||db.engine(true).open(s));reschedule();}
            });
        }catch(Exception ex){
            lane.execute(()->{
                inFlight=false;
                if(watch.get(s)==e){
                    fault(s,ex);
                    if(!enabled())finish(e,now(),api.last);
                }
                queue.complete(s,sent,true);reschedule();
            });
        }
    }

    private void expireLater(JSONObject signal,long deadline){
        if(!signal.optBoolean("receivedWhileOn"))return;
        lane.schedule(()->{
            if(pending(signal))finish(signal,now(),"No eligible price in retry window");
            String s=signal.optString("symbol");
            if(watch.get(s)==signal&&!db.engine(true).open(s))drop(s);
        },Math.max(1,deadline-now()+1),TimeUnit.MILLISECONDS);
    }
    private String shortBlock(ShadowEngine engine,String s,double price,double cash,long bids){
        long units=engine.reversalUnits(s,price,cash);
        if(units<1)return "Budget too small";
        if(units>bids)return "Insufficient depth";
        return "";
    }
    private static boolean transientBlock(String reason){
        return "Wide spread".equals(reason)||"Insufficient depth".equals(reason)||ShortRule.WAIT.equals(reason);
    }
    /** Deterministic path for a new book, streamed depth or an HTTP snapshot. */
    boolean process(String s,JSONObject signal,ReadOnly.Instrument in,JSONObject q,long start,long receipt)throws Exception{
        double b=q.optDouble("bid_price",0),a=q.optDouble("offer_price",0);
        long buy=q.optLong("bid_quantity"),sell=q.optLong("offer_quantity"),trade=FeedWire.millis(q.optLong("last_trade_time"));
        String reason=Rules.fresh(trade,receipt,previous.getOrDefault(s,0L),b,a,buy,sell);
        String link=signal.getString("id"),kind=signal.optString("type"),op="OBSERVE";
        long age=receipt-signal.getLong("at"),sincePost=receipt-signal.optLong("post",signal.getLong("at"));
        boolean direct=kind.equals("SHORT_OBSERVATION"),book=kind.equals("BOOK_PROFIT");
        boolean fresh=age>=0&&age<=30000&&sincePost<=30000&&sincePost>=-1000;
        boolean wide=b>0&&(a-b)/b>.003;
        if(receipt<start||receipt-start>3000)reason="Slow or reordered response";
        String window=Rules.session(receipt);
        if(!window.equals("Study window")&&!window.equals("Exits only")&&!window.equals("Close studies"))reason="Outside session";
        synchronized(db){
            ShadowEngine engine=db.engine(true);
            boolean active=engine.active(s),open=engine.open(s);
            JSONObject old=db.action(link);
            boolean retry=old!=null&&old.has("retryUntil"),done=old!=null&&!retry;
            Actions current=db.actions(),choice=new Actions(current.bits()&signal.optInt("actions",current.bits()));
            boolean allowed=allow()&&Rules.start(receipt)&&in.intraday()&&in.lot()==1;
            boolean latest=link.equals(newest.getOrDefault(s,link));
            boolean permit=allowed&&!wide&&!signal.optBoolean("paused")&&afterStart(signal)&&start>=signal.optLong("at")&&latest;
            double cash=db.budget(s);
            long deadline=0;
            boolean skip=false;
            String parent="";
            long ttl=signal.optLong("post",signal.optLong("at"))+30000;
            if(!done&&q.optBoolean("stream")&&trade/1000<signal.optLong("at")/1000)reason="Pre-alert depth";
            if(!done&&(!fresh||retry&&receipt>old.optLong("retryUntil")||
                    receipt>delays.getOrDefault(link,Long.MAX_VALUE))){
                finish(signal,receipt,"Price window expired");done=true;retry=false;
            }
            if(reason.isEmpty()){
                ShortRule move=!done&&(book||direct||choice.on(Actions.COUNTER))?ShortRule.from(q):ShortRule.UNKNOWN;
                String veto=!move.known()&&q.optBoolean("stream")?ShortRule.WAIT:move.reason();
                previous.put(s,trade);
                DayRisk risk=DayRisk.paper(engine,receipt,s,b,a);
                if(updatePaper(risk,receipt)){
                    if(!done)finish(signal,receipt,DayRisk.LOCK);
                    reason=DayRisk.LOCK;permit=false;
                    if(active)op="LOSS";
                }else if(active&&window.equals("Close studies")){
                    if(!done)finish(signal,receipt,"Session closing");
                    op="END";
                }else if(book&&!done){
                    if(!active||engine.started(s)>signal.getLong("at")||engine.booked(s)&&!retry){
                        reason="No matching open call";skip=true;
                    }else if(start<signal.getLong("at")){
                        reason="Waiting for post-alert price";
                    }else{
                        String block=!latest?"Superseded alert":!allowed||signal.optBoolean("paused")||!afterStart(signal)?
                            "Paused, cutoff or MIS unavailable":wide?"Wide spread":shortBlock(engine,s,b,cash,buy);
                        if(!choice.on(Actions.POST))block="Short switch off";
                        else if(!engine.direct(s)&&!veto.isEmpty()&&
                                (block.isEmpty()||transientBlock(block)))block=veto;
                        if(block.isEmpty()&&!engine.direct(s)&&(choice.products()||!engine.hasSide(s,ShadowEngine.Side.SHORT))){
                            long next=engine.reversalUnits(s,b,cash);
                            if(!risk.permits(DayRisk.required(next,b,in.tick(),true)))
                                block=risk.stale||risk.incomplete?DayRisk.WAIT:DayRisk.SKIP;
                        }
                        if(!block.isEmpty())permit=false;
                        if(retry){
                            parent=old.optString("parent");
                            if(!parent.equals(engine.campaign(s))||engine.hasSide(s,ShadowEngine.Side.SHORT)){
                                reason="Position changed";skip=true;
                            }else if(permit)op="POST";
                            else{reason=block;skip=!transientBlock(block);}
                        }else{
                            // Commit the exit now. Only the independent new short may wait for another book.
                            op="BOOK";parent=engine.campaign(s);reason=block;
                            if(choice.simple()&&choice.on(Actions.POST)&&transientBlock(block))
                                deadline=Math.min(ttl,receipt+RETRY);
                        }
                    }
                }else if(!book&&!done&&(direct||kind.equals("RELEASE"))){
                    if(!latest)reason="Superseded alert";
                    else if(open||active&&!engine.booked(s))reason="Call already active";
                    else if((direct||choice.on(Actions.COUNTER)&&!choice.on(Actions.BUY))&&!veto.isEmpty())reason=veto;
                    else if(!permit)reason=wide&&allowed?"Wide spread":"Paused, cutoff or MIS unavailable";
                    else reason=choice.entryBlock(direct,cash,signal.optDouble("low"),signal.optDouble("high"),b,a,buy,sell,
                        !direct&&choice.both()&&!veto.isEmpty());
                    if(reason.isEmpty()){
                        double cap=choice.allocation(cash,direct);
                        long buyRisk=!direct&&choice.on(Actions.BUY)?DayRisk.required((long)Math.floor(cap/a),a,in.tick(),false):0;
                        long sellRisk=direct||choice.on(Actions.COUNTER)&&(!choice.both()||veto.isEmpty())?
                            DayRisk.required((long)Math.floor(cap/b),b,in.tick(),true):0;
                        if(!risk.permits(buyRisk+sellRisk))reason=risk.stale||risk.incomplete?DayRisk.WAIT:DayRisk.SKIP;
                    }
                    if(reason.isEmpty()){
                        op=direct?"SHORT":"BUY";
                        if(!direct&&choice.both()&&!veto.isEmpty())reason=move.reason();
                    }
                    else if(transientBlock(reason)&&choice.eligible(direct)&&allowed&&!signal.optBoolean("paused")&&afterStart(signal)){
                        if(!delays.containsKey(link)){
                            deadline=Math.min(ttl,receipt+RETRY);
                            delays.put(link,deadline);expireLater(signal,deadline);
                        }
                    }else skip=true;
                }
                if(skip)finish(signal,receipt,reason);
                if(op.equals("OBSERVE")&&active&&(open||!engine.booked(s)))op="TICK";
                if(!op.equals("OBSERVE")){
                    boolean alert=op.equals("BUY")||op.equals("SHORT")||op.equals("BOOK")||op.equals("POST");
                    String event=alert?(op.equals("POST")?"post-":"event-")+link:UUID.randomUUID().toString();
                    // Distinct events may arrive in the same clock millisecond. Preserve arrival order.
                    long at=Math.max(receipt,applied.getOrDefault(s,0L)+1);
                    if(!db.step(true,op,s,event,at,b,a,in.tick(),alert?permit:allowed&&!wide&&!current.on(Actions.EXTRA),
                            alert?choice:current,reason,deadline,parent)){
                        reason="Duplicate or missing campaign";
                        if(alert)finish(signal,receipt,reason);
                    }else{
                        applied.put(s,at);
                        if(updatePaper(DayRisk.paper(engine,at,s,b,a),at)&&engine.open(s)){
                            if(db.step(true,"LOSS",s,UUID.randomUUID().toString(),at+1,b,a,in.tick(),false))
                                applied.put(s,at+1);
                        }
                        if(alert){
                            delays.remove(link);
                            JSONObject result=db.action(link);
                            lastActionMs=age;lastAction=s+" · "+result.optString("result",op);
                            if(result.has("retryUntil"))expireLater(signal,deadline);
                            if(lastAction.contains("Short skipped"))notice.warn(lastAction);
                        }
                    }
                }
            }
            // The input stream is transient. Persist every applied quote once in SAMPLE, not twice.
            if(!q.optBoolean("stream")||!reason.isEmpty()&&!done){
                db.save(new JSONObject().put("id","q-"+UUID.randomUUID()).put("kind","OBS").put("at",receipt).put("symbol",s)
                    .put("link",link).put("lastTrade",trade).put("networkMs",receipt-start).put("signalAge",age)
                    .put("bid",b).put("ask",a).put("bidQty",buy).put("askQty",sell).put("ltp",q.optDouble("last_price",0))
                    .put("volume",q.optLong("volume")).put("op",op).put("reason",reason));
            }
            api.last=s+" • "+(reason.isEmpty()?op:reason);
            return db.fast()&&(engine.open(s)||pending(signal)&&fresh);
        }
    }
    synchronized void stop(){
        signingOut=true;
        generation++;desk.cancel("Signed out");history.running=false;db.prefs.edit().putBoolean("sample",false).commit();
        feed.sync(false,Collections.emptyMap());broker.status="";
        lane.execute(()->{
            for(var row:watch.values())finish(row,now(),"Signed out");
            watch.clear();queue.clear();delays.clear();streamed.clear();watching=0;previous.clear();newest.clear();
            api.forget();daily.remove();signingOut=false;reschedule();db.revision++;
        });
    }
}
