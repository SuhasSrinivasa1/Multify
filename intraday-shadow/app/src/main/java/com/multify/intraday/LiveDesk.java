package com.multify.intraday;

import android.content.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.json.*;
import java.io.IOException;
import static com.multify.intraday.LiveFlow.need;

/** One session per process. Persist positions and write intents, never permission to start new trades. */
final class LiveDesk {
    final Collector c;final ReadOnly api;final Context context;final SharedPreferences ledger;
    final LiveRisk loss;
    private long dispatchRisk;
    final ScheduledThreadPoolExecutor lane=new ScheduledThreadPoolExecutor(1);
    final Map<String,LiveFlow> legs=new LinkedHashMap<>();
    private final Map<String,String> latest=new ConcurrentHashMap<>();
    record Tick(LiveFlow.Price price,long received,String source){}
    private final Map<String,LiveFlow> reading=new HashMap<>(),checking=new HashMap<>();
    private final ConcurrentLinkedQueue<Runnable> exits=new ConcurrentLinkedQueue<>();
    private final AtomicBoolean dirty=new AtomicBoolean();
    private final AtomicReference<String> hot=new AtomicReference<>("");
    private final Map<String,CompletableFuture<LiveFlow.Draft>> stages=new HashMap<>();
    private volatile long dispatchVersion;
    private String historyOwner="";
    private final Map<String,ArrayDeque<QuoteEvent>> books=new ConcurrentHashMap<>();
    private final Map<String,Long> polled=new HashMap<>(),verified=new HashMap<>();
    private final AtomicBoolean wake=new AtomicBoolean();
    private final AtomicLong session=new AtomicLong();
    private volatile long armedAt,dispatchSession;
    private volatile String dispatchSymbol="",dispatchEvent="";
    private boolean mayDispatch(){
        if(!exits.isEmpty()||!validEntry()||dispatchVersion!=broker.version()||dispatchSession!=session.get()||
            dispatchEvent.isEmpty()||!dispatchEvent.equals(latest.get(dispatchSymbol)))return false;
        try{
            drainAll(null);
        }catch(Exception e){return false;}
        return portfolio().permits(dispatchRisk)&&!locked()&&readyForRisk()&&validEntry()&&exits.isEmpty()
            &&dispatchSession==session.get()&&dispatchVersion==broker.version()&&dispatchEvent.equals(latest.get(dispatchSymbol));
    }
    private volatile int flags;
    volatile boolean starting,armed,needsRecovery;
    volatile String banner="",last="";
    volatile List<JSONObject> open=Collections.emptyList(),closed=Collections.emptyList();
    volatile Set<String> symbols=Collections.emptySet();
    private volatile LiveFlow.Market broker;
    private boolean running;
    private long nextPrice;
    private final Set<String> reversals=new LinkedHashSet<>();
    private final Map<String,Long> reverseBy=new HashMap<>();

    LiveDesk(Collector owner,Context ctx){
        c=owner;api=c.api;context=ctx.getApplicationContext();
        ledger=context.getSharedPreferences("live_mis_3",0);loss=new LiveRisk(ledger);lane.setRemoveOnCancelPolicy(true);
        try{
            for(var item:ledger.getAll().entrySet())if(item.getKey().startsWith("leg.")){
                var e=new JSONObject((String)item.getValue());
                if(!e.optBoolean("flat"))needsRecovery=true;
            }
        }catch(Exception e){needsRecovery=true;}
        if(needsRecovery)banner="Live trades need verification. Connect the same Groww account.";
    }
    boolean operating(){return armed||starting||needsRecovery||!open.isEmpty();}
    boolean exposed(){return needsRecovery||!open.isEmpty();}
    private boolean validEntry(){return validSession()&&Rules.start(c.now())&&!locked();}
    private boolean validSession(){
        LiveFlow.Market b=broker;
        return armed&&TradeService.active&&SignalListener.connected&&b!=null&&b.same()&&
            c.db.actions().bits()==flags&&c.db.error.isEmpty()&&Rules.day(c.now()).equals(Rules.day(armedAt))&&
            (Rules.start(c.now())||Rules.session(c.now()).equals("Exits only")&&exposed());
    }
    boolean locked(){return loss.locked(Rules.day(c.now()));}
    // Called only on the writer. Latch first, then use the normal cancel, reconcile and exit path.
    private DayRisk portfolio(){
        long now=c.now();String day=Rules.day(now);
        DayRisk r=loss.total(broker.owner(),day,now,legs.values());
        if(!loss.locked(day)&&r.hit()){
            boolean durable=loss.trip(day,r.net());
            c.logs.status("DAILY_LOCK","Real net paise "+Math.round(r.net()*100));
            warning(durable?"Daily loss limit reached · verify exits in Groww":"Daily lock storage failed · verify Groww immediately");
        }
        if(loss.locked(day)){
            reversals.clear();reverseBy.clear();stages.clear();
            if(armed||starting)pause(DayRisk.LOCK);
            boolean requested=false;
            for(LiveFlow f:legs.values())if(f.day.equals(day)&&!f.flat()&&!f.data.optBoolean("exit")){
                try{
                    f.data.put("cancelRemainder",true);
                    f.requestExit("Daily loss limit");requested=true;
                }catch(Exception e){warning("Daily exit not recorded · check Groww immediately");}
            }
            if(requested){dirty.set(true);wakeSoon();}
        }
        return r;
    }
    private void changed(){c.db.revision++;}
    private String display(Exception e){
        return e instanceof ReadOnly.Fault f?f.label:"Broker response uncertain. Check Groww.";
    }
    private void warning(String value){
        banner=value;c.notice.warn(value);changed();
    }
    void pause(String why){
        synchronized(session){session.incrementAndGet();armed=false;starting=false;}
        if(!why.equals(banner))c.logs.status("REAL_OFF",why);
        banner=why;changed();
        lane.execute(()->{
            reversals.clear();reverseBy.clear();stages.clear();
            for(var f:legs.values())if(!f.flat()&&!f.data.optBoolean("entryFinal")){
                try{f.data.put("cancelRemainder",true);f.save();}catch(Exception e){warning("Order journal unavailable");}
            }
            if(!exposed())stopService();
        });
    }
    private void stopService(){
        if(operating())return;
        context.stopService(new Intent(context,TradeService.class));c.liveSubscriptions();
    }
    private void service()throws Exception{
        context.startForegroundService(new Intent(context,TradeService.class));
        for(int i=0;i<60&&!TradeService.active;i++)Thread.sleep(50);
        need(TradeService.active,"Allow the live monitoring notification");
    }
    void arm(){
        if(operating())return;
        if(locked()){warning(DayRisk.LOCK);return;}
        long key=session.incrementAndGet();starting=true;banner="Checking Groww account, funds and orders…";
        c.follow(false);changed();
        lane.execute(()->{
            try{
                Actions a=c.db.actions();
                need(a.simple()&&a.on(Actions.BUY)&&a.on(Actions.CLOSE)&&a.on(Actions.TRAILING)&&
                        !a.both()&&!a.on(Actions.COUNTER),"Turn off the simulated dual BUY first");
                need(SignalListener.connected&&api.valid()&&api.sameNetwork()&&c.db.init()&&c.db.error.isEmpty(),
                     "Connect Groww and allow Multify alerts");
                need(!c.busy,"Finish the current login first");
                need(Rules.start(c.now()),"Enable real money during the entry window, 09:15 to 15:00 IST");
                service();api.recheckAddress();api.verify();api.master();
                var b=new GrowwOrders(api,this::mayDispatch);
                need(api.openMis==0&&api.clearCash>0&&api.funds>0,"Check cash, margin or existing MIS positions");
                b.inventory(null);b.check();
                need(api.store.getLong("expiry",0)>Rules.time(c.now()).withHour(15).withMinute(30).withSecond(0).toInstant().toEpochMilli(),
                    "Groww session must cover intraday close");
                restore(b);need(!needsRecovery,"Resolve previous live trades first");
                need(!locked(),DayRisk.LOCK);
                need(!loss.view.risk().incomplete,DayRisk.WAIT);
                need(TradeService.active&&SignalListener.connected&&c.db.actions().bits()==a.bits()&&Rules.start(c.now()),"Session changed");
                need(c.db.prefs.edit().putBoolean("sample",true).putBoolean("pause",true).commit(),"Unable to store session");
                broker=b;flags=a.bits();armedAt=c.now();latest.clear();
                synchronized(session){
                    need(session.get()==key&&starting,"Activation cancelled");
                    armed=true;starting=false;
                }
                banner="Live on · waiting for a fresh Multify alert";publish();schedule();b.warm();c.logs.status("REAL_ON","Verified session");
            }catch(Exception ex){
                if(session.get()==key){armed=false;starting=false;warning("Live off · "+display(ex));}
                stopService();
            }
        });
    }
    private void restore(GrowwOrders b)throws Exception{
        Map<String,LiveFlow> recovered=new LinkedHashMap<>();
        for(var item:ledger.getAll().entrySet())if(item.getKey().startsWith("leg.")){
            var row=new JSONObject((String)item.getValue());
            if(!row.optBoolean("flat")){
                need(row.getString("owner").equals(b.owner()),"Use the original Groww account");
                var f=LiveFlow.recover(b,ledger,item.getKey());f.drain=this::drain;
                if(f.day.compareTo(Rules.day(c.now()))<0){
                    // DAY orders cannot authorize cross-session writes. Require a fresh, quiet book.
                    b.inventory(f.symbol);
                    f.data.put("archived",true).put("flat",true).put("flatAt",c.now());
                    f.phase("Previous day flat now · review past fills in Groww");
                    last=f.symbol+" · Previous day flat now · review past fills in Groww";
                    continue;
                }
                need(f.day.equals(Rules.day(c.now())),"Check phone date and earlier orders in Groww.");
                need(recovered.put(f.symbol,f)==null,"Overlapping orders require review");
            }
        }
        legs.clear();books.clear();verified.clear();polled.clear();historyOwner="";legs.putAll(recovered);broker=b;loss.reset();publish();
    }
    void recover(){
        if(!exposed()||armed||starting)return;
        lane.execute(()->{
            try{
                if(armed||starting||!exposed())return;
                need(api.valid(),"Reconnect the original Groww login");
                if(!api.sameNetwork()||api.accountKey.isEmpty())api.signIn("","","",false,false,false);
                var b=new GrowwOrders(api,this::mayDispatch);b.check();restore(b);
                if(needsRecovery){
                    service();banner="Managing existing real trades · new entries off";dirty.set(true);schedule();
                }else{
                    banner="No current MIS position for recovered orders · check past fills in Groww";
                    changed();stopService();
                }
            }catch(Exception ex){warning("Verify open positions in Groww · "+display(ex));}
        });
    }
    void exitAll(){
        pause("Live entries off · closing app trades");
        urgent(()->{
            for(var f:legs.values())if(!f.flat())try{f.requestExit("Exit all");}
            catch(Exception e){warning("Exit request incomplete. Check Groww.");}
            dirty.set(true);runCycle();
        });
    }
    private void schedule(){
        if(running)return;running=true;
        lane.schedule(this::cycle,60,TimeUnit.MILLISECONDS);
    }
    private void cycle(){
        try{runCycle();}catch(Exception e){pause("Monitor interrupted");warning("Review positions and stops in Groww");}
        finally{
            if(armed||exposed())lane.schedule(this::cycle,100,TimeUnit.MILLISECONDS);
            else{running=false;stopService();}
        }
    }
    private void wakeSoon(){
        if(wake.compareAndSet(false,true))lane.execute(()->{
            wake.set(false);runCycle();
        });
    }
    private void urgent(Runnable task){
        exits.add(task);lane.execute(this::drainExits);
    }
    private void drainExits(){
        Runnable item;
        while((item=exits.poll())!=null)item.run();
    }
    void orderUpdate(){orderUpdate("");}
    void orderUpdate(String orderId){
        var b=broker;if(b!=null)b.invalidate();
        if(exposed()){hot.set(orderId);dirty.set(true);wakeSoon();}
    }
    void price(String symbol,JSONObject q,long received){
        if(!symbols.contains(symbol)||!exposed())return;
        var p=new LiveFlow.Price(q.optDouble("bid_price"),q.optDouble("offer_price"),q.optLong("last_trade_time"),
            q.optLong("bid_quantity"),q.optLong("offer_quantity"),0,0);
        if(!p.usable(c.now())||c.now()-received>1000||received>c.now())return;
        enqueue(symbol,new Tick(p,received,"STREAM"));
    }
    private record QuoteEvent(String symbol,Tick tick,long order){}
    private long quoteOrder;
    private void enqueue(String symbol,Tick tick){
        boolean overflow;
        synchronized(books){
            var list=books.computeIfAbsent(symbol,k->new ArrayDeque<>());
            overflow=list.size()>=512;
            if(overflow)list.removeFirst();
            list.addLast(new QuoteEvent(symbol,tick,++quoteOrder));
        }
        if(overflow){dirty.set(true);pause("Price queue overflow");warning(symbol+" · Price delay. Review the stop.");}
        wakeSoon();
    }
    private void drain(LiveFlow f)throws Exception{drainAll(null);}
    // Preserve cross-stock arrival order. A dip and recovery within one batch still trips the latch.
    private void drainAll(Map<String,LiveFlow.Price> latestPrices)throws Exception{
        List<QuoteEvent> batch=new ArrayList<>();
        synchronized(books){
            for(var list:books.values())while(!list.isEmpty())batch.add(list.removeFirst());
        }
        if(batch.isEmpty())return;
        batch.sort(Comparator.comparingLong(QuoteEvent::order));
        for(var event:batch){
            LiveFlow f=legs.get(event.symbol());Tick t=event.tick();
            if(f==null||f.flat()||f.remaining()<=0||!f.day.equals(Rules.day(c.now()))||
               t.received()<f.data.optLong("fillAt")||!t.price().usable(c.now())||
               t.price().stamp()<f.data.optLong("quoteStamp"))continue;
            if(latestPrices!=null)latestPrices.put(f.symbol,t.price());
            polled.put(f.symbol,t.received());
            f.mark(t.price(),t.received(),t.source());
            portfolio();
        }
    }
    private void publish()throws Exception{
        if(broker!=null)portfolio();
        List<JSONObject> copy=new ArrayList<>(),history=new ArrayList<>();
        Set<String> active=new TreeSet<>();
        for(var f:legs.values())if(!f.flat()){copy.add(new JSONObject(f.data.toString()));active.add(f.symbol);}
        if(broker!=null&&(!broker.owner().equals(historyOwner)||!symbols.equals(active))){
            for(var item:ledger.getAll().entrySet())if(item.getKey().startsWith("leg.")){
                JSONObject row=new JSONObject((String)item.getValue());
                if(broker.owner().equals(row.optString("owner"))&&row.optBoolean("flat")&&!row.optBoolean("archived")&&row.optLong("filled")>0)
                    history.add(row);
            }
            history.sort((a,b)->Long.compare(b.optLong("flatAt"),a.optLong("flatAt")));
            closed=Collections.unmodifiableList(history);historyOwner=broker.owner();
        }
        open=Collections.unmodifiableList(copy);
        needsRecovery=!active.isEmpty();
        boolean diff=!symbols.equals(active);
        symbols=Collections.unmodifiableSet(active);changed();
        if(diff||armed&&active.isEmpty())c.liveSubscriptions();
    }
    private void result(String id,String sym,String text){
        try{
            if(!id.isEmpty()&&!ledger.edit().putString("outcome."+id,"Real · "+text)
                  .putLong("decision."+id,c.now()).commit())throw new IOException();
            if(!id.isEmpty()&&!c.db.has("event-"+id)&&!c.db.has("skip-"+id))
                c.db.save(new JSONObject().put("kind","LIVE").put("id","event-"+id).put("at",c.now())
                    .put("symbol",sym).put("result","Real · "+text));
            last=sym+" · "+text;changed();
        }catch(Exception ex){pause("Trade journal unavailable");warning("Review recorded orders in Groww");}
    }
    boolean route(JSONObject event,boolean fresh){
        if(!operating())return false;
        String type=event.optString("type"),s=event.optString("symbol"),id=event.optString("id");
        if("SAFETY_PAUSE".equals(type)){pause("Safety alert · live entries off");warning("Check Multify and Groww.");return true;}
        if(!fresh||!Collector.eligible(event,c.now()))return true;
        if(!type.equals("BOOK_PROFIT")&&!type.equals("RELEASE")&&!type.equals("SHORT_OBSERVATION"))return true;
        if(!armed||event.optLong("at")<=armedAt||event.optLong("post")<=armedAt){
            result(id,s,"No new live orders · paused or earlier alert");return true;
        }
        latest.put(s,id);
        long key=session.get();
        if(type.equals("BOOK_PROFIT"))urgent(()->handle(event,key));
        else lane.execute(()->{drainExits();handle(event,key);});
        return true;
    }
    void handle(JSONObject event,long key){
        String s=event.optString("symbol"),id=event.optString("id"),kind=event.optString("type");
        boolean sell=kind.equals("BOOK_PROFIT"),direct=kind.equals("SHORT_OBSERVATION");
        long deadline=event.optLong("post")+Ticket.ALERT_AGE;
        try{
            need(key==session.get()&&(sell?validSession():validEntry())&&c.now()<=deadline&&event.optLong("post")<=event.optLong("at")&&
                 event.optLong("at")<=c.now(),"Session changed or alert expired");
            String fingerprint=event.getString("fingerprint");
            need(!ledger.contains("signal."+fingerprint),"Duplicate notification");
            need(ledger.edit().putBoolean("signal."+fingerprint,true).commit(),"Cannot record alert");
            LiveFlow f=legs.get(s);
            if(sell){
                need(f!=null&&f.day.equals(Rules.day(c.now()))&&f.data.optLong("start")<=event.optLong("at")&&
                    !f.data.has("sellEvent")&&!f.data.optBoolean("fromSell"),"No matching live entry");
                f.data.put("sellEvent",id).put("sellAt",event.getLong("at"));f.save();
                if(f.sign>0&&validEntry()&&new Actions(flags).on(Actions.POST)){
                    reversals.add(s);reverseBy.put(s,deadline);
                    double cap=Math.min(f.data.getDouble("cap"),c.db.budget(s)/2);
                    var b=broker;
                    if(b.concurrent()){
                        f.preview=BrokerReads.submit(BrokerReads.DRAFT,()->b.draft(s,cap,deadline));
                        stages.put(s,f.preview);
                    }
                }
                if(!f.flat())f.requestExit("Multify SELL");
                result(id,s,"SELL received · checking fills and closing");
                dirty.set(true);runCycle();return;
            }
            need(id.equals(latest.get(s)),"A newer notification arrived");
            need(f==null||f.flat(),"Already managing a position in this stock");
            need(new Actions(flags).eligible(direct),"Entry switch off");
            double allocation=new Actions(flags).allocation(c.db.budget(s),direct);
            start(new Entry(s,direct,allocation,event.getDouble("low"),event.getDouble("high"),deadline,id,false,
                key,event.getLong("at"),null,f),0);
        }catch(Exception ex){
            if(ex instanceof ShortRule.Held held){blocked(id,s,held);return;}
            result(id,s,display(ex));warning(s+" · "+display(ex));
            if(exposed())dirty.set(true);
        }
    }
    record Entry(String sym,boolean sell,double cap,double lo,double hi,long deadline,String event,
                 boolean reversal,long key,long received,LiveFlow.Draft preview,LiveFlow previous){}
    private boolean tightening(LiveFlow f){
        return Math.abs(f.data.optDouble("desired",0)-f.data.optDouble("confirmed",0))>f.tick*.5;
    }
    private void current(Entry e)throws Exception{
        need(validEntry()&&e.key==session.get()&&c.now()<e.deadline&&e.event.equals(latest.get(e.sym)),
             "Alert expired or session changed");
        need(legs.get(e.sym)==e.previous&&(e.previous==null||e.previous.flat()),"Check existing position");
    }
    private boolean readyForRisk(){
        long now=c.now();
        for(var item:legs.values())if(!item.flat()&&!item.symbol.equals(dispatchSymbol)){
            long checked=verified.getOrDefault(item.symbol,0L);
            if(!item.protectedNow()||tightening(item)||item.data.optBoolean("risk")||
                now<checked||now-checked>=6000)return false;
        }
        return true;
    }
    // A previous order can still be settling. Defer only reads, always within the original alert window.
    private void defer(Entry e,int attempt){
        lane.schedule(()->{
            try{drainExits();start(e,attempt+1);}
            catch(Exception ex){
                if(ex instanceof ShortRule.Held hold)blocked(e.event,e.sym,hold);
                else result(e.event,e.sym,display(ex));
            }
        },80,TimeUnit.MILLISECONDS);
    }
    private void start(Entry e,int attempt)throws Exception{
        current(e);
        if(!readyForRisk()){
            need(broker.concurrent()&&c.now()+100<e.deadline,"Verify other live stops before new risk");
            defer(e,attempt);return;
        }
        var b=broker;long version=b.version();
        Callable<LiveFlow.Plan> check=()->e.reversal?b.reversal(e.sym,e.cap,e.preview,e.deadline):
            b.plan(e.sym,e.sell,e.cap,e.lo,e.hi,e.deadline);
        if(e.reversal&&e.preview!=null&&e.preview.book().move().over())e.preview.book().move().require();
        if(!b.concurrent()){commit(e,b,version,check.call());return;}
        BrokerReads.submit(BrokerReads.PLAN,check).whenComplete((plan,error)->lane.execute(()->{
            try{
                drainExits();
                if(wake.get()||dirty.get())runCycle();
                need(broker==b&&b.same(),"Login changed before dispatch");
                current(e);
                if(error instanceof ShortRule.Held held)throw held;
                if((version!=b.version()||!readyForRisk()||error instanceof RejectedExecutionException)
                        &&c.now()+100<e.deadline){defer(e,attempt);return;}
                if(error instanceof Exception ex)throw ex;
                need(error==null&&plan!=null,"Broker verification unavailable");
                commit(e,b,version,plan);
            }catch(Exception ex){
                if(ex instanceof ShortRule.Held held){blocked(e.event,e.sym,held);return;}
                result(e.event,e.sym,display(ex));warning(e.sym+" · "+display(ex));
                if(exposed()){dirty.set(true);wakeSoon();}
            }
        }));
    }
    private void blocked(String event,String symbol,ShortRule.Held hold){
        result(event,symbol,hold.label);
        c.logs.status("SHORT_BLOCK",symbol+" · "+hold.label);
    }
    private void commit(Entry e,LiveFlow.Market b,long version,LiveFlow.Plan plan)throws Exception{
        current(e);need(readyForRisk(),"Verify other live stops before new risk");
        need(exits.isEmpty()&&version==b.version()&&c.now()<=plan.deadline()&&
              e.sym.equals(plan.symbol())&&plan.shortSide()==e.sell,"Broker snapshot changed");
        if(e.sell){
            plan.move().require();
            // The preview may finish while the authoritative post-flat checks are running.
            var stage=e.previous==null?null:e.previous.preview;
            if(e.reversal&&stage!=null&&stage.isDone()&&!stage.isCompletedExceptionally()){
                var draft=stage.getNow(null);
                if(draft!=null&&draft.book().move().over())draft.book().move().require();
            }
        }
        String sym=e.sym,event=e.event;
        drainAll(null);
        DayRisk day=portfolio();
        need(readyForRisk(),"Existing stop update in progress");
        need(!locked(),DayRisk.LOCK);
        need(!day.incomplete&&!day.stale,DayRisk.WAIT);
        long full=LiveFlow.size(e.cap,plan.price(),Long.MAX_VALUE,0);
        need(plan.qty()==full,"Skipped · full allocation unavailable at Groww");
        long risk=DayRisk.required(full,plan.price(),plan.tick(),plan.shortSide());
        if(!day.permits(risk)){
            result(event,sym,DayRisk.SKIP);
            c.logs.status("RISK_SKIP",sym+" · required paise "+risk+" · available "+day.room());
            return;
        }
        LiveFlow f=LiveFlow.prepare(b,ledger,plan,event);f.drain=this::drain;
        f.data.put("fromSell",e.reversal).put("receivedAt",e.received)
            .put("riskPaise",risk).put("roomPaise",day.room());f.save();
        legs.put(sym,f);books.remove(sym);polled.remove(sym);verified.remove(sym);
        publish();
        try{
            dispatchSession=e.key;dispatchVersion=version;dispatchSymbol=sym;dispatchEvent=event;dispatchRisk=risk;
            if(!mayDispatch()){f.data.put("flat",true);f.phase("Entry cancelled before dispatch");}
            else f.enter();
            verified.put(sym,c.now());if(!f.flat()&&!f.protectedNow())dirty.set(true);
            result(event,sym,(e.sell?"SHORT":"BUY")+" · "+f.data.optString("phase"));publish();
            if(f.data.optBoolean("risk")){
                pause("Broker risk alert · new entries off");
                warning(sym+" · Check Groww now · "+f.data.optString("why","Protection problem"));
            }
        }catch(Exception ex){
            portfolio();pause("Order status uncertain. New orders off.");
            warning(sym+" · Check Groww now · "+display(ex));dirty.set(true);throw ex;
        }finally{dispatchSymbol="";dispatchRisk=0;}
    }
    /** Routine quote and confirmation reads never hold the order writer. */
    private void fallback(LiveFlow.Market b,LiveFlow f){
        String s=f.symbol;
        if(reading.putIfAbsent(s,f)!=null)return;
        long sent=c.now();
        BrokerReads.submit(BrokerReads.MONITOR,()->b.poll(s)).whenComplete((q,error)->{
            long received=c.now();
            lane.execute(()->{
                reading.remove(s,f);
                if(broker!=b||!b.same()||legs.get(s)!=f||f.flat()||polled.getOrDefault(s,0L)>sent)return;
                if(error==null&&q!=null&&q.usable(c.now())&&received-sent<=1500&&q.stamp()>=f.data.optLong("quoteStamp")){
                    enqueue(s,new Tick(q,received,"REST"));
                }else if(c.now()-f.data.optLong("quoteStamp",f.data.optLong("fillAt"))>5000)
                    warning(s+" · Price stale. Check Groww stop.");
            });
        });
    }
    private void monitor(LiveFlow.Market b,LiveFlow f){
        String s=f.symbol;
        if(checking.putIfAbsent(s,f)!=null)return;
        long rev=f.revision,version=b.version();String id=f.data.optString("idS");
        BrokerReads.submit(BrokerReads.MONITOR,()->b.review(f.ref+"S",id,s)).whenComplete((pair,error)->lane.execute(()->{
            checking.remove(s,f);
            if(broker!=b||legs.get(s)!=f||f.flat()||rev!=f.revision||version!=b.version()||!b.same())return;
            try{
                need(error==null&&pair!=null&&pair.started()<=c.now()&&c.now()-pair.started()<=800,"Recheck pending");
                LiveFlow.Order stop=f.validate("S",pair.row());
                need(stop.pendingStop()&&stop.qty()==f.remaining()&&
                    Math.abs(stop.trigger()-f.data.getDouble("confirmed"))<1e-6&&
                    Math.abs(stop.price()-f.data.getDouble("priceS"))<1e-6,"Stop changed");
                f.checkPair(pair,f.remaining());
                verified.put(s,c.now());
            }catch(Exception ex){dirty.set(true);wakeSoon();}
        }));
    }
    private int rank(LiveFlow f,String id){
        if(f.data.optBoolean("exit"))return 0;
        if(f.remaining()>0&&(!f.protectedNow()||tightening(f)))return 1;
        if(!id.isEmpty()&&(id.equals(f.data.optString("idE"))||id.equals(f.data.optString("idS"))||
               id.equals(f.data.optString("idX"))))return 2;
        return f.protectedNow()?4:3;
    }
    private void runCycle(){
        LiveFlow.Market b=broker;if(b==null)return;
        long now=c.now();
        if(armed&&!validSession())pause("Live entries paused · monitoring existing trades");
        if(!b.same()){
            if(exposed())warning("Groww disconnected. Check live positions and stops now.");
            return;
        }
        boolean force=dirty.getAndSet(false),changed=false;
        String hotId=hot.getAndSet("");
        String fallback=null;
        long oldest=Long.MAX_VALUE;
        List<LiveFlow> active=new ArrayList<>();
        Map<String,LiveFlow.Price> quotes=new HashMap<>();
        try{drainAll(quotes);}
        catch(Exception ex){pause("Price journal unavailable");warning("Check Groww stops");}
        for(var f:legs.values())if(!f.flat()){
            if(!LiveFlow.inSession(now)||!f.day.equals(Rules.day(now))){
                warning(f.symbol+" · Verify intraday closure in Groww");continue;
            }
            active.add(f);
            long seen=polled.getOrDefault(f.symbol,0L);
            if(now>=nextPrice&&f.protectedNow()&&!reading.containsKey(f.symbol)&&seen<oldest&&now-seen>=250){
                fallback=f.symbol;oldest=seen;
            }
        }
        if(!active.isEmpty())portfolio();
        active.sort(Comparator.comparingInt(f->rank(f,hotId)));
        for(var f:active){
            String s=f.symbol;
            if(!exits.isEmpty()){dirty.set(true);wakeSoon();break;}
            try{
                LiveFlow.Price quote=quotes.get(s);
                long elapsed=now-verified.getOrDefault(s,0L);
                boolean due=elapsed>=1800;
                if(s.equals(fallback)&&f.protectedNow()&&!tightening(f)){
                    nextPrice=now+240;polled.put(s,now);
                    if(b.concurrent())fallback(b,f);
                    else{quote=b.quote(s);f.mark(quote,c.now(),"REST");portfolio();}
                }
                boolean alert=force&&(hotId.isEmpty()||rank(f,hotId)<4);
                boolean urgent=alert||Rules.session(now).equals("Close studies")||
                    (f.protectedNow()?tightening(f):elapsed>=180||f.data.optBoolean("exit")&&!f.data.has("sentX")&&!f.data.has("cancelS"));
                if(!urgent&&due&&b.concurrent()&&f.protectedNow()){monitor(b,f);continue;}
                if(urgent||due){
                    try{f.reconcile(quote);}finally{portfolio();}verified.put(s,c.now());changed=true;
                    if(f.data.optBoolean("risk")){
                        pause("Live orders paused after broker risk alert");
                        warning(s+" · "+f.data.optString("phase")+" · Verify directly in Groww");
                    }
                    if(!f.flat()&&f.remaining()>0&&!f.protectedNow()&&
                       c.now()-f.data.optLong("fillAt")>3000&&!f.data.optBoolean("exit")&&!f.data.has("amend")){
                        pause("Protection unresolved");warning(s+" · UNPROTECTED POSITION · Check Groww immediately");
                    }
                    if(f.data.optBoolean("exit")&&!f.flat()&&c.now()-f.data.optLong("exitAt",now)>5000)
                        warning(s+" · Exit pending. Check Groww immediately.");
                }
            }catch(Exception ex){
                changed=true;
                pause("Broker verification pending. Entries paused.");
                warning(s+" · "+(f.remaining()>0&&!f.protectedNow()?"UNPROTECTED POSITION · ":"")+display(ex));
            }
        }
        if(changed)try{publish();}catch(Exception e){pause("Journal error");warning("Check Groww for live orders");}
        for(String s:new ArrayList<>(reversals)){
            var f=legs.get(s);long deadline=reverseBy.getOrDefault(s,0L);
            if(f==null||!armed||c.now()>=deadline||!f.data.optString("sellEvent").equals(latest.get(s))){
                reversals.remove(s);stages.remove(s);reverseBy.remove(s);
                if(f!=null)result(f.data.optString("sellEvent"),s,"No short · interrupted or expired SELL");
                continue;
            }
            if(!f.flat())continue;
            reversals.remove(s);reverseBy.remove(s);
            var stage=stages.remove(s);
            if(f.sign<0||f.data.optLong("filled")<=0||f.data.optBoolean("risk")){
                result(f.data.optString("sellEvent"),s,"No short · no eligible long fill");continue;
            }
            try{
                // The long's exit, stop and net must all be settled. Fetch a new executable bid.
                need(f.data.optLong("closed")==f.data.optLong("filled"),"Long exit still unconfirmed");
                if(f.data.has("sellVetoPct"))new ShortRule(f.data.getDouble("sellVetoPct"),true).require();
                LiveFlow.Draft preview=stage==null||stage.isCompletedExceptionally()?null:stage.getNow(null);
                double cap=Math.min(f.data.getDouble("cap"),c.db.budget(s)/2);
                start(new Entry(s,true,cap,0,0,deadline,f.data.getString("sellEvent"),true,session.get(),
                    f.data.getLong("sellAt"),preview,f),0);
            }catch(Exception e){
                if(e instanceof ShortRule.Held held){blocked(f.data.optString("sellEvent"),s,held);continue;}
                result(f.data.optString("sellEvent"),s,"Short check · "+display(e));
                warning(s+" · Check short status · "+display(e));
            }
        }
        if(armed&&!dirty.get()&&exits.isEmpty()&&!wake.get())b.warm();
        if(!armed&&!exposed())stopService();
    }
}
