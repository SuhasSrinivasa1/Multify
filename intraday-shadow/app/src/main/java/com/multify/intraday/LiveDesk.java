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
    final ScheduledThreadPoolExecutor lane=new ScheduledThreadPoolExecutor(1);
    final Map<String,LiveFlow> legs=new LinkedHashMap<>();
    private final Map<String,String> latest=new ConcurrentHashMap<>();
    final Map<String,ArrayDeque<LiveFlow.Price>> books=new ConcurrentHashMap<>();
    private final Map<String,Long> polled=new HashMap<>(),verified=new HashMap<>();
    private final AtomicBoolean wake=new AtomicBoolean();
    private final AtomicLong session=new AtomicLong();
    private volatile long armedAt,dispatchSession;
    private volatile String dispatchSymbol="",dispatchEvent="";
    private boolean mayDispatch(){
        return validEntry()&&dispatchSession==session.get()&&!dispatchEvent.isEmpty()&&dispatchEvent.equals(latest.get(dispatchSymbol));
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
    private volatile boolean dirty;
    LiveDesk(Collector owner,Context ctx){
        c=owner;api=c.api;context=ctx.getApplicationContext();
        ledger=context.getSharedPreferences("live_mis_3",0);lane.setRemoveOnCancelPolicy(true);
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
    private boolean validEntry(){return validSession()&&Rules.start(c.now());}
    private boolean validSession(){
        LiveFlow.Market b=broker;
        return armed&&TradeService.active&&SignalListener.connected&&b!=null&&b.same()&&
            c.db.actions().bits()==flags&&c.db.error.isEmpty()&&Rules.day(c.now()).equals(Rules.day(armedAt))&&
            (Rules.start(c.now())||Rules.session(c.now()).equals("Exits only")&&exposed());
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
            reversals.clear();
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
                need(TradeService.active&&SignalListener.connected&&c.db.actions().bits()==a.bits()&&Rules.start(c.now()),"Session changed");
                need(c.db.prefs.edit().putBoolean("sample",true).putBoolean("pause",true).commit(),"Unable to store session");
                broker=b;flags=a.bits();armedAt=c.now();latest.clear();
                synchronized(session){
                    need(session.get()==key&&starting,"Activation cancelled");
                    armed=true;starting=false;
                }
                banner="Live on · waiting for a fresh Multify alert";publish();schedule();c.logs.status("REAL_ON","Verified session");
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
                var f=LiveFlow.recover(b,ledger,item.getKey());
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
        legs.clear();legs.putAll(recovered);broker=b;publish();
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
                    service();banner="Managing existing real trades · new entries off";dirty=true;schedule();
                }else{
                    banner="No current MIS position for recovered orders · check past fills in Groww";
                    changed();stopService();
                }
            }catch(Exception ex){warning("Verify open positions in Groww · "+display(ex));}
        });
    }
    void exitAll(){
        pause("Live entries off · closing app trades");
        lane.execute(()->{
            for(var f:legs.values())if(!f.flat())try{f.requestExit("Exit all");}
            catch(Exception e){warning("Exit request incomplete. Check Groww.");}
            dirty=true;runCycle();
        });
    }
    private void schedule(){
        if(running)return;running=true;
        lane.schedule(this::cycle,60,TimeUnit.MILLISECONDS);
    }
    private void cycle(){
        try{runCycle();}catch(Exception e){pause("Monitor interrupted");warning("Review positions and stops in Groww");}
        finally{
            if(armed||exposed())lane.schedule(this::cycle,250,TimeUnit.MILLISECONDS);
            else{running=false;stopService();}
        }
    }
    private void wakeSoon(){
        if(wake.compareAndSet(false,true))lane.execute(()->{
            wake.set(false);runCycle();
        });
    }
    void orderUpdate(){if(exposed()){dirty=true;wakeSoon();}}
    void price(String symbol,JSONObject q,long received){
        if(!symbols.contains(symbol)||!exposed())return;
        long t=q.optLong("last_trade_time");
        var p=new LiveFlow.Price(q.optDouble("bid_price"),q.optDouble("offer_price"),t,
            q.optLong("bid_quantity"),q.optLong("offer_quantity"),0,0);
        if(!p.usable(c.now())||c.now()-received>1000)return;
        ArrayDeque<LiveFlow.Price> list=books.computeIfAbsent(symbol,k->new ArrayDeque<>());
        synchronized(list){
            if(list.size()>256){list.clear();dirty=true;warning(symbol+" · Price delay. Review the stop.");}
            list.addLast(p);
        }
        wakeSoon();
    }
    private void publish()throws Exception{
        List<JSONObject> copy=new ArrayList<>(),history=new ArrayList<>();
        Set<String> active=new TreeSet<>();
        for(var f:legs.values())if(!f.flat()){copy.add(new JSONObject(f.data.toString()));active.add(f.symbol);}
        if(broker!=null){
            for(var item:ledger.getAll().entrySet())if(item.getKey().startsWith("leg.")){
                JSONObject row=new JSONObject((String)item.getValue());
                if(broker.owner().equals(row.optString("owner"))&&row.optBoolean("flat")&&!row.optBoolean("archived")&&row.optLong("filled")>0)
                    history.add(row);
            }
            history.sort((a,b)->Long.compare(b.optLong("flatAt"),a.optLong("flatAt")));
        }
        open=Collections.unmodifiableList(copy);closed=Collections.unmodifiableList(history);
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
        lane.execute(()->handle(event,key));return true;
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
                f.data.put("sellEvent",id);f.save();
                if(f.sign>0&&validEntry()&&new Actions(flags).on(Actions.POST)){
                    reversals.add(s);reverseBy.put(s,deadline);
                }
                if(!f.flat())f.requestExit("Multify SELL");
                result(id,s,"SELL received · checking fills and closing");
                dirty=true;runCycle();return;
            }
            need(id.equals(latest.get(s)),"A newer notification arrived");
            need(f==null||f.flat(),"Already managing a position in this stock");
            need(new Actions(flags).eligible(direct),"Entry switch off");
            double allocation=new Actions(flags).allocation(c.db.budget(s),direct);
            start(s,direct,allocation,event.getDouble("low"),event.getDouble("high"),deadline,id,false,key);
        }catch(Exception ex){
            result(id,s,display(ex));warning(s+" · "+display(ex));
            if(exposed())dirty=true;
        }
    }
    private void start(String sym,boolean sell,double cap,double lo,double hi,long deadline,String event,
                       boolean reversal,long key)throws Exception{
        need(validEntry()&&key==session.get()&&Rules.start(c.now())&&c.now()<deadline,"Entry window closed");
        for(var item:legs.values())if(!item.flat())need(item.protectedNow()&&
            c.now()-verified.getOrDefault(item.symbol,0L)<6000,"Verify other live stops before new risk");
        var plan=broker.plan(sym,sell,cap,lo,hi,deadline);
        need(validEntry()&&key==session.get()&&event.equals(latest.get(sym)),"Alert changed during broker checks");
        LiveFlow f=LiveFlow.prepare(broker,ledger,plan,event);
        f.data.put("fromSell",reversal);f.save();
        legs.put(sym,f);books.remove(sym);polled.remove(sym);verified.remove(sym);
        publish();
        try{
            need(validEntry()&&key==session.get()&&event.equals(latest.get(sym)),"Entry cancelled");
            dispatchSession=key;dispatchSymbol=sym;dispatchEvent=event;
            f.enter();verified.put(sym,c.now());dirty=true;
            result(event,sym,(sell?"SHORT":"BUY")+" · "+f.data.optString("phase"));publish();
            if(f.data.optBoolean("risk")){
                pause("Broker risk alert · new entries off");
                warning(sym+" · Check Groww now · "+f.data.optString("why","Protection problem"));
            }
        }catch(Exception e){
            pause("Order status uncertain. New orders off.");
            warning(sym+" · Check Groww now · "+display(e));dirty=true;throw e;
        }
    }

    private void runCycle(){
        LiveFlow.Market b=broker;
        if(b==null)return;
        long now=c.now();
        if(armed&&!validSession()){
            pause("Live entries paused · monitoring existing trades");
        }
        if(!b.same()){
            if(exposed())warning("Groww disconnected. Check live positions and stops now.");
            return;
        }
        boolean force=dirty,changed=false;
        dirty=false;
        // Rotate REST snapshots when several positions lose depth at the same time.
        String fallback=null;
        long oldest=Long.MAX_VALUE;
        if(now>=nextPrice)for(var f:legs.values()){
            long seen=polled.getOrDefault(f.symbol,0L);
            if(!f.flat()&&f.protectedNow()&&seen<oldest&&now-seen>=500){
                fallback=f.symbol;oldest=seen;
            }
        }
        for(var f:new ArrayList<>(legs.values())){
            String s=f.symbol;
            try{
                if(f.flat())continue;
                if(!LiveFlow.inSession(now)||!f.day.equals(Rules.day(now))){
                    warning(s+" · Verify intraday closure in Groww");continue;
                }
                LiveFlow.Price quote=null;boolean move=false;
                var book=books.get(s);
                if(book!=null){
                    for(int i=0;i<256;i++){
                        LiveFlow.Price q;
                        synchronized(book){q=book.pollFirst();}
                        if(q==null)break;
                        if(q.usable(c.now())&&q.stamp()>=f.data.optLong("quoteStamp")){
                            quote=q;polled.put(s,c.now());move|=f.mark(q);
                        }
                    }
                }
                boolean due=now-verified.getOrDefault(s,0L)>=1800;
                if(s.equals(fallback)&&f.protectedNow()&&now-polled.getOrDefault(s,0L)>=500){
                    nextPrice=now+250;polled.put(s,now);
                    try{
                        quote=b.quote(s);move|=f.mark(quote);
                        if(!quote.usable(c.now())&&now-f.data.optLong("quoteStamp",f.data.optLong("fillAt"))>5000)
                            warning(s+" · Stale price. Check broker stop.");
                    }catch(Exception e){warning(s+" · Quote unavailable. Check broker stop.");}
                }
                if(force||move||due||!f.protectedNow()||Rules.session(now).equals("Close studies")||
                     Math.abs(f.data.optDouble("desired",0)-f.data.optDouble("confirmed",0))>f.tick*.5){
                    f.reconcile(quote);verified.put(s,c.now());changed=true;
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
                reversals.remove(s);
                if(f!=null)result(f.data.optString("sellEvent"),s,"No short · interrupted or expired SELL");
                continue;
            }
            if(!f.flat())continue;
            reversals.remove(s);
            if(f.sign<0||f.data.optLong("filled")<=0||f.data.optBoolean("risk")){
                result(f.data.optString("sellEvent"),s,"No short · no eligible long fill");continue;
            }
            try{
                // The long's exit, stop and net must all be settled. Fetch a new executable bid.
                need(f.data.optLong("closed")==f.data.optLong("filled"),"Long exit still unconfirmed");
                var q=b.quote(s);
                need(q.usable(c.now()),"New short needs a fresh bid");
                double cap=Math.min(f.data.getDouble("cap"),c.db.budget(s)/2);
                start(s,true,cap,q.bid(),q.bid(),deadline,f.data.getString("sellEvent"),true,session.get());
            }catch(Exception e){
                result(f.data.optString("sellEvent"),s,"Short check · "+display(e));
                warning(s+" · Check short status · "+display(e));
            }
        }
        if(!armed&&!exposed())stopService();
    }
}
