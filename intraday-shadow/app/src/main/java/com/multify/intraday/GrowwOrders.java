package com.multify.intraday;

import android.net.Network;
import android.os.SystemClock;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static com.multify.intraday.LiveFlow.need;
import java.util.function.BooleanSupplier;

/** One authenticated production transport. The account and the Android network are pinned
 * for each authorization. The only other calls in the application remain read-only. */
final class GrowwOrders implements LiveFlow.Market {
    private final ReadOnly api;
    final Map<String,LiveFlow.Price> stream=new ConcurrentHashMap<>();
    public boolean products(){return true;}
    public JSONObject trigger(String id)throws Exception{return read(ReadOnly.Route.GTT,id,true);}
    public JSONObject recoverTrigger(String ref,String symbol,long sent)throws Exception{
        return GttRecovery.find((route,key)->read(route,key,true),ref,symbol,sent);
    }
    JSONObject deliveryQuote(String sym)throws Exception{return read(ReadOnly.Route.QUOTE,sym,true);}
    boolean confirmedGone(LiveFlow f)throws Exception{
        if(!f.data.has("gttId"))return false;
        String id=f.data.getString("gttId");var g=trigger(id);
        if(!id.equals(g.optString("smart_order_id"))||!"GTT".equals(g.optString("smart_order_type"))||
           !g.optString("status").matches("CANCELLED|EXPIRED|FAILED|REJECTED"))return false;
        inventory(f.symbol);
        if(deliveryNet(f.symbol,false)!=0||deliveryNet(f.symbol,true)!=0)return false;
        var active=StockScope.orders(this::regular,ReadOnly.Route.ACTIVE_GTT,StockScope.one(f.symbol));
        if(active.length()>=50)return false;
        for(int i=0;i<active.length();i++)if(f.symbol.equals(active.getJSONObject(i).getString("trading_symbol")))return false;
        return true;
    }
    public long deliveryNet(String sym,boolean carried)throws Exception{
        if(!carried)return BrokerReads.net(read(ReadOnly.Route.POSITIONS,null,true).getJSONArray("positions"),sym,"CNC");
        return ProductBook.held(read(ReadOnly.Route.HOLDINGS,null,true).getJSONArray("holdings"),sym);
    }
    java.util.function.Predicate<String> owns;
    final String account;
    final long epoch;
    private final BooleanSupplier entryAllowed;
    private final Network network;

    private final AtomicLong generation=new AtomicLong();
    private final AtomicBoolean refreshing=new AtomicBoolean();
    private final Object addressLock=new Object();
    private volatile long nextWarm;
    private volatile BrokerReads.Account cached;
    private final Map<String,ReadOnly.Instrument> eligible;
    GrowwOrders(ReadOnly api,BooleanSupplier entryAllowed)throws Exception{
        this.api=api;account=api.accountKey;epoch=api.epoch;network=api.network();this.entryAllowed=entryAllowed;
        if(account.isEmpty()||network==null||!api.sameNetwork())throw new ReadOnly.Fault("Verify Groww account and network");
        Map<String,ReadOnly.Instrument> list=new HashMap<>();
        for(var e:api.symbols.entrySet()){
            var i=e.getValue();if(i.lot()==1&&i.tick()>0)list.put(e.getKey(),i);
        }
        eligible=Collections.unmodifiableMap(list);
    }
    public boolean concurrent(){return true;}
    public long now(){return System.currentTimeMillis();}
    public long version(){return generation.get();}
    public void invalidate(){generation.incrementAndGet();cached=null;}
    public String owner(){return account;}
    public void checkpoint(String encoded){if(api.logs!=null)api.logs.checkpoint(encoded);}
    public void verified(LiveFlow.Timing t){if(api.logs!=null)api.logs.timing(t,"CONFIRMED",now(),0);}
    public boolean same(){
        return api.epoch==epoch&&api.sameNetwork()&&account.equals(api.accountKey)&&network.equals(api.network());
    }
    void check()throws Exception{
        need(same(),"Groww session or account changed");
        if(!api.currentIp())synchronized(addressLock){
            need(same(),"Session changed");
            if(!api.currentIp())api.recheckAddress();
        }
        need(same()&&api.currentIp(),"Verify registered network");
    }
    private JSONObject read(ReadOnly.Route route,String sym,boolean urgent)throws Exception{
        check();JSONObject p=api.request(route,api.token(),sym,null,network,epoch,urgent);
        need(same(),"Session changed during read");return p;
    }
    private JSONObject regular(ReadOnly.Route route,String sym)throws Exception{return read(route,sym,false);}
    private JSONObject preflight(ReadOnly.Route route,String key)throws Exception{
        JSONObject answer=regular(route,key);
        if(route==ReadOnly.Route.ORDERS&&owns!=null){
            JSONArray list=answer.getJSONArray("order_list");
            for(int i=0;i<list.length();i++){
                var order=list.getJSONObject(i);
                // This recognises another installation's reserved reference format.
                // A personal trade has no such reference. Never adopt an unknown order.
                if(InstallGuard.otherAppOrder(order.optString("order_reference_id",""),owns))
                    throw new ReadOnly.Fault("Another Multify ledger found today · check earlier trades before the next session");
            }
        }
        return answer;
    }
    public JSONObject detail(String reference,String id)throws Exception{
        if(id.isEmpty()){
            var status=read(ReadOnly.Route.REFERENCE,reference,true);
            if(!reference.equals(status.getString("order_reference_id")))throw new IOException();
            id=status.getString("groww_order_id");
        }
        var detail=read(ReadOnly.Route.DETAIL,id,true);
        if(!id.equals(detail.getString("groww_order_id")))throw new IOException();
        return detail;
    }
    public long net(String symbol)throws Exception{
        return BrokerReads.net(read(ReadOnly.Route.POSITIONS,null,true).getJSONArray("positions"),symbol);
    }
    public LiveFlow.Inspection inspect(String reference,String id,String symbol)throws Exception{
        return BrokerReads.inspectStop(()->detail(reference,id),()->net(symbol),now());
    }
    static boolean terminal(String status){
        return OrderReview.terminal(status);
    }
    void inventory(String sym)throws Exception{
        OrderReview.read(this::regular,sym,api.logs).requireClear();
        need(net(sym)==0,"Existing MIS shares in this Multify stock");
    }
    void checkManagedDelivery(LiveFlow f)throws Exception{
        var expected=ProductBook.expected(f,null);
        var inventory=BrokerReads.inventory(this::regular,StockScope.one(f.symbol));
        inventory.verify(f.symbol,regular(ReadOnly.Route.POSITIONS,null).getJSONArray("positions"),expected,this::regular);
    }
    // Only routine monitoring shares snapshots. Orders, confirmations and exits use
    // independent reads. A write or a broker push invalidates the whole snapshot.
    static final class MonitorRead {
        private JSONArray rows;
        private long revision=-1,created;
        synchronized JSONArray read(long generation,java.util.function.LongSupplier clock,
                                    Callable<JSONArray> fetch)throws Exception{
            long now=clock.getAsLong();
            if(rows!=null&&generation==revision&&now>=created&&now-created<=250)return rows;
            rows=null;
            var next=fetch.call();
            rows=next;revision=generation;created=now;return rows;
        }
    }
    private final MonitorRead positionView=new MonitorRead(),holdingView=new MonitorRead();
    public long reviewNet(String sym,boolean delivery,boolean carried)throws Exception{
        long rev=version();boolean shares=delivery&&carried;
        var rows=(shares?holdingView:positionView).read(rev,SystemClock::elapsedRealtime,()->
            regular(shares?ReadOnly.Route.HOLDINGS:ReadOnly.Route.POSITIONS,null).getJSONArray(shares?"holdings":"positions"));
        need(rev==version()&&same(),"Monitor snapshot expired");
        return shares?ProductBook.held(rows,sym):BrokerReads.net(rows,sym,delivery?"CNC":"MIS");
    }
    public LiveFlow.Inspection review(String reference,String id,String symbol)throws Exception{
        return BrokerReads.inspectOn(BrokerReads.REVIEW,()->regular(ReadOnly.Route.DETAIL,id),
            ()->reviewNet(symbol,false,false),now());
    }
    public LiveFlow.Price poll(String symbol)throws Exception{
        return BrokerReads.quote(regular(ReadOnly.Route.QUOTE,symbol));
    }
    public LiveFlow.Price quote(String symbol)throws Exception{
        return BrokerReads.quote(read(ReadOnly.Route.QUOTE,symbol,true));
    }
    /** Hint only. A cached flat or margin value never authorizes a live write. */
    public void warm(){
        long mono=SystemClock.elapsedRealtime();
        if(mono<nextWarm||!same()||!refreshing.compareAndSet(false,true))return;
        nextWarm=mono+12000;
        long key=version();
        BrokerReads.submit(BrokerReads.MONITOR,()->{
            if(same()&&api.renewSoon())synchronized(addressLock){
                if(same()&&api.renewSoon())api.recheckAddress();
            }
            if(key!=version()||!same())return null;
            var hint=BrokerReads.snapshot(this::regular,now(),key);
            if(key==version()&&same())cached=hint;
            return hint;
        }).whenComplete((a,e)->refreshing.set(false));
    }
    private ReadOnly.Instrument instrument(String sym,boolean sell)throws Exception{
        var ins=eligible.get(sym);
        need(Rules.day(now()).equals(api.tradingDay)&&ins!=null,"NSE cash stock unavailable");
        need(sell?ins.intraday():ins.delivery(),sell?"Groww MIS unavailable for this stock":"Delivery unavailable for this stock");
        return ins;
    }
    public LiveFlow.Draft draft(String symbol,double cap,long deadline)throws Exception{
        var ins=instrument(symbol,true);
        var hint=cached;
        double preview=cap;
        if(hint!=null&&hint.generation()==version()&&now()-hint.at()>=0&&now()-hint.at()<=15000&&
           BrokerReads.net(hint.positions(),symbol)>0&&hint.cash()>0&&hint.funds()>0)
            preview=Math.min(cap,Math.min(hint.cash(),hint.funds()));
        var q=BrokerReads.quote(regular(ReadOnly.Route.QUOTE,symbol));
        need(q.usable(now()),"Missing short preview price");
        long quantity=LiveFlow.size(preview,q.bid(),q.bids(),ins.limit());
        return new LiveFlow.Draft(q.bid(),quantity,Math.min(deadline,q.stamp()+3000),preview,q);
    }
    public LiveFlow.Plan plan(String sym,boolean sell,double cap,double low,double high,long until)throws Exception{
        return routePlan(sym,sell,cap,low,high,until,ProductBook.expected(null,null));
    }
    public LiveFlow.Plan routePlan(String sym,boolean sell,double cap,double low,double high,long until,ProductBook expected)throws Exception{
        return complete(sym,sell,cap,low,high,null,until,low==0&&high==0,expected);
    }
    public LiveFlow.Plan reversal(String sym,double cap,LiveFlow.Draft draft,long deadline)throws Exception{
        return complete(sym,true,cap,0,0,draft,deadline,true,ProductBook.expected(null,null));
    }
    private LiveFlow.Plan complete(String sym,boolean sell,double cap,double low,double high,
                                   LiveFlow.Draft draft,long until,boolean reversing,ProductBook expected)throws Exception{
        check();var ins=instrument(sym,sell);
        long version=version(),at=now();
        need(at<until&&Rules.start(at),"Entry window closed");
        need(sell||api.ddpi,"Delivery requires active Groww DDPI for the overnight GTT");
        long entryUntil=Math.min(until,at+EntryPrices.ACCOUNT_MS-1);
        var cost=new EntryPrices.Cost((price,units)->{
            need(same()&&version==version(),"Account changed during margin check");
            EntryPrices.validate(at,now(),until);
            return api.required(api.token(),sym,price,units,sell,network,epoch,sell?"MIS":"CNC");
        });
        var verified=BrokerReads.products(this::preflight,sym,at,version,expected,rest->{
            long stamp=now();
            if(stamp<entryUntil&&same()&&version==version())
                cost.preview(DepthBook.combine(rest,stream.get(sym),stamp),stamp,sell,cap,ins.tick(),ins.limit());
        });
        check();need(version==version(),"Account changed during checks");
        var funds=verified.snapshot();cached=funds;
        var q=EntryPrices.select(verified.quote(),sell,at,until,this::now,()->stream.get(sym),()->{
            need(same()&&version==version(),"Account changed during price check");
            return poll(sym);
        },()->Thread.sleep(120),note->{if(api.logs!=null)api.logs.status("PRICE_CHECK",sym+" · "+note);});
        need(same()&&version==version(),"Account changed during price check");
        if(api.logs!=null)api.logs.status("ENTRY_BOOK",sym+" · bid "+q.bid()+" × "+q.bids()+" · ask "+q.ask()+" × "+q.offers()+
            " · age ms "+(now()-q.stamp()));
        if(sell&&api.logs!=null)api.logs.status("SHORT_MOVE",sym+" · "+(q.move().known()?
            q.move().percent()+"% · age ms "+(now()-q.move().observedAt()):"missing or stale"));
        if(reversing){
            if(draft!=null&&draft.deadline()>=now()&&draft.reference()>0)low=high=draft.reference();
            else low=high=q.bid();
        }
        var plan=LiveFlow.plan(sym,sell,cap,low,high,entryUntil,ins.tick(),ins.limit(),q,funds.cash(),
            sell?funds.funds():funds.delivery(),cost,this::now);
        need(same()&&version==version(),"Account snapshot changed");
        EntryPrices.validate(at,now(),until);
        return plan;
    }
    public JSONObject post(String operation,JSONObject body,long deadline)throws Exception{
        return tracked(operation,body,deadline,null);
    }
    public JSONObject tracked(String operation,JSONObject body,long deadline,LiveFlow.Timing mark)throws Exception{
        boolean smart=operation.startsWith("gtt");
        String smartId=body.optString("smart_order_id");
        if(smart){
            need(deadline==0&&mark!=null,"Invalid delivery protection request");
            if(!operation.equals("gttCreate"))need(smartId.matches("[A-Za-z0-9_-]{1,80}"),"Invalid smart order identity");
            if(!operation.equals("gttCancel"))DeliveryStop.validateBody(body,operation.equals("gttCreate"));
        }
        String path=switch(operation){
            case "gttCreate"->"order-advance/create";
            case "gttModify"->"order-advance/modify/"+smartId;
            case "gttCancel"->"order-advance/cancel/CASH/GTT/"+smartId;
            case "create"->"order/create";
            case "modify"->"order/modify";
            case "cancel"->"order/cancel";
            default->throw new IOException();
        };
        if(!"CASH".equals(body.getString("segment")))throw new IOException();
        if(smart){
            body=new JSONObject(body.toString());body.remove("smart_order_id");
        }else if(operation.equals("create")){
            String ref=body.getString("order_reference_id");
            boolean delivery="CNC".equals(body.getString("product"));
            if(delivery){
                need(ref.endsWith("E")&&deadline>0&&api.ddpi&&"BUY".equals(body.getString("transaction_type"))||
                     ref.endsWith("X")&&deadline==0&&"SELL".equals(body.getString("transaction_type")),"Invalid CNC direction");
            }else need(("E".equals(ref.substring(ref.length()-1))||ref.endsWith("A"))?
                 deadline>0&&"SELL".equals(body.getString("transaction_type")):deadline==0&&"BUY".equals(body.getString("transaction_type")),"Invalid MIS direction");
            if(!"NSE".equals(body.getString("exchange"))||!delivery&&!"MIS".equals(body.getString("product"))||
                !"DAY".equals(body.getString("validity"))||!SignalParser.valid(body.getString("trading_symbol"))||
                !body.getString("order_reference_id").matches("M[0-9a-f]{16}[EASX]")||
                !body.getString("transaction_type").matches("BUY|SELL"))throw new IOException();
        }else if(!body.getString("groww_order_id").matches("[A-Za-z0-9_-]{1,80}"))throw new IOException();
        if(!smart&&!operation.equals("cancel")){
            if(!body.getString("order_type").matches("LIMIT|SL")||!(body.getDouble("price")>0)||body.getLong("quantity")<=0)
                throw new IOException();
        }
        try{api.permit(api.writeStarts,deadline==0);}
        catch(ReadOnly.Fault e){if(deadline>0)throw new LiveFlow.NotSent();throw e;}
        check();
        if(now()<Math.max(api.until,api.writeStarts.retryUntil()))throw new ReadOnly.Fault("Broker rate limit · check orders in Groww");
        String bearer=api.token();
        byte[] raw=operation.equals("gttCancel")?new byte[0]:body.toString().getBytes(StandardCharsets.UTF_8);
        long began=SystemClock.elapsedRealtime();int httpStatus=-1;
        var c=(HttpsURLConnection)network.openConnection(new URL("https://api.groww.in/v1/"+path));
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setConnectTimeout(2500);c.setReadTimeout(3000);c.setRequestMethod(operation.equals("gttModify")?"PUT":"POST");c.setDoOutput(true);
            c.setFixedLengthStreamingMode(raw.length);
            c.setRequestProperty("Authorization","Bearer "+bearer);c.setRequestProperty("X-API-VERSION","1.0");
            c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Accept","application/json");
            if(!same()||!api.currentIp()||!LiveFlow.inSession(now()))throw new IOException();
            if(deadline>0&&(!entryAllowed.getAsBoolean()||now()>deadline||!Rules.start(now())))
                throw new LiveFlow.NotSent();
            if(api.logs!=null&&mark!=null)api.logs.timing(mark,"REQUEST",now(),0);
            try(OutputStream out=c.getOutputStream()){
                if(!same()||!api.currentIp()||!LiveFlow.inSession(now()))throw new IOException();
                if(deadline>0&&(!entryAllowed.getAsBoolean()||now()>deadline||!Rules.start(now())))
                    throw new LiveFlow.NotSent();
                out.write(raw);
                invalidate();
            }
            if(api.logs!=null&&mark!=null)api.logs.timing(mark,"BODY_WRITTEN",now(),0);
            int code=c.getResponseCode();httpStatus=code;
            if(code==429)api.backoff(api.writeStarts,c);
            if(code>=200&&code<300)api.writeStarts.success(now());
            if(code<200||code>=300)throw new ReadOnly.Fault(ReadOnly.status(code));
            var response=new JSONObject(ReadOnly.read(c.getInputStream(),131072));
            if(!"SUCCESS".equalsIgnoreCase(response.optString("status")))throw new ReadOnly.Fault("Broker response requires verification");
            return response.getJSONObject("payload");
        }finally{
            c.disconnect();
            if(api.logs!=null&&mark!=null)api.logs.timing(mark,"RESPONSE",now(),httpStatus);
            if(api.logs!=null)try{api.logs.http("ORDER_"+operation,httpStatus,SystemClock.elapsedRealtime()-began);}
                catch(RuntimeException ignored){}
        }
    }
}
