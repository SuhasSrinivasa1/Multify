package com.multify.intraday;

import android.content.SharedPreferences;
import org.json.*;
import java.util.*;
import java.io.IOException;
import java.util.function.LongSupplier;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Single-writer, write-ahead order ledger. Only broker facts can advance fill/flat/coverage state. */
final class LiveFlow {
    static final class NotSent extends IOException {}
    record Inspection(JSONObject row,long net,long started){}
    record Timing(String symbol,String event,String operation,long origin,String source,int bps,double trigger){}
    record Draft(double reference,long units,long deadline,double cap,Price book){}
    interface Port {
        String owner();long now();
        default long deliveryNet(String sym,boolean carried)throws Exception{throw new IOException();}
        default JSONObject recoverTrigger(String ref,String symbol,long sent)throws Exception{return null;}
        default JSONObject trigger(String id)throws Exception{throw new IOException();}
        default void checkpoint(String data){}
        default void verified(Timing timing){}
        default Inspection inspect(String reference,String id,String symbol)throws Exception{
            return new Inspection(detail(reference,id),net(symbol),now());
        }
        default JSONObject tracked(String op,JSONObject body,long deadline,Timing timing)throws Exception{
            return post(op,body,deadline);
        }
        long net(String symbol)throws Exception;
        JSONObject detail(String reference,String id)throws Exception;
        JSONObject post(String operation,JSONObject body,long entryDeadline)throws Exception;
        Price quote(String symbol)throws Exception;
    }
    interface Market extends Port {
        boolean same();
        default boolean products(){return false;}
        default Plan routePlan(String sym,boolean sell,double cap,double low,double high,long until,ProductBook expected)throws Exception{
            return plan(sym,sell,cap,low,high,until);
        }
        default boolean concurrent(){return false;}
        default void warm(){}
        default Price poll(String symbol)throws Exception{return quote(symbol);}
        default long reviewNet(String symbol,boolean delivery,boolean carry)throws Exception{
            return delivery?deliveryNet(symbol,carry):net(symbol);
        }
        default Inspection review(String ref,String id,String symbol)throws Exception{return inspect(ref,id,symbol);}
        default long version(){return 0;}
        default void invalidate(){}
        default Draft draft(String symbol,double cap,long deadline)throws Exception{
            Price q=quote(symbol);
            need(q.usable(now()),"Short needs a fresh bid");
            return new Draft(q.bid(),Math.min(q.bids(),(long)(cap/q.bid())),Math.min(deadline,q.stamp()+3000),cap,q);
        }
        default Plan reversal(String symbol,double cap,Draft preview,long deadline)throws Exception{
            if(preview==null||preview.deadline()<now())preview=draft(symbol,cap,deadline);
            return plan(symbol,true,cap,preview.reference(),preview.reference(),deadline);
        }
        Plan plan(String symbol,boolean sell,double cap,double low,double high,long deadline)throws Exception;
    }
    interface Margin {double required(double price,long units)throws Exception;}
    record Price(double bid,double ask,long stamp,long bids,long offers,double lower,double upper,ShortRule move){
        Price(double bid,double ask,long stamp,long bids,long offers,double lower,double upper){
            this(bid,ask,stamp,bids,offers,lower,upper,ShortRule.UNKNOWN);
        }
        boolean usable(long t){
            return Double.isFinite(bid+ask)&&bid>0&&ask>=bid&&stamp>0&&stamp<=t&&t-stamp<=3000&&bids>0&&offers>0;
        }
    }
    record Plan(String symbol,boolean shortSide,long qty,double price,double tick,double lower,
                double upper,double cap,double margin,long deadline,ShortRule move){}
    static boolean inSession(long t){
        String s=Rules.session(t);return s.equals("Study window")||s.equals("Exits only")||s.equals("Close studies");
    }
    static void need(boolean ok,String message)throws ReadOnly.Fault{
        if(!ok)throw new ReadOnly.Fault(message);
    }
    static long size(double cap,double price,long depth,long freeze){
        long qty=BigDecimal.valueOf(cap).divide(BigDecimal.valueOf(price),0,RoundingMode.DOWN).longValue();
        qty=Math.min(qty,depth);
        if(freeze>0)qty=Math.min(qty,freeze);
        return qty;
    }
    static Plan plan(String symbol,boolean sell,double cap,double low,double high,long deadline,double tick,long freeze,
                     Price q,double cash,double available,Margin margin,LongSupplier clock)throws Exception{
        long t=clock.getAsLong();
        need(SignalParser.valid(symbol)&&Rules.start(t)&&t<=deadline&&q.usable(t),"No fresh executable quote");
        need(Double.isFinite(cap+tick+q.lower+q.upper+cash+available+low+high)&&tick>0&&cap>0&&cap<=1e12&&
            available>0&&cash>0&&q.lower>0&&q.upper>q.lower&&q.bid>q.lower&&q.ask<q.upper&&freeze>=0,"Check cash, tick or price band");
        if(sell){
            q.move.require();
            deadline=Math.min(deadline,q.move.validUntil(q.stamp));
            need(t<=deadline,"Stale daily move · short skipped");
        }
        double price=sell?q.bid:q.ask;
        need((q.ask-q.bid)/q.bid<=.003&&price>=low*.995&&price<=high*1.005&&low>0&&high>=low,"Price moved outside the alert range");
        need(Math.abs(price/tick-Math.rint(price/tick))<.00001,"Unexpected price increment");
        double hard=new StepStop(price,!sell,tick,.02).stop();
        need(hard>q.lower&&hard<q.upper&&Math.abs(hard-price)>=tick*.99,"Stop outside price limits");
        // Notional ceiling, independent of how much intraday leverage the broker offers.
        long qty=size(Math.min(cap,Math.min(cash,available)),price,sell?q.bids:q.offers,freeze);
        need(qty>0&&qty<=Integer.MAX_VALUE,"No affordable shares");
        double required=margin.required(price,qty);
        need(Double.isFinite(required)&&required>0&&required<=Math.min(cap,Math.min(cash,available)),"Insufficient broker margin");
        t=clock.getAsLong();
        if(!q.usable(t)||t>deadline||!Rules.start(t))throw new EntryPrices.Refresh("Price or account expired during margin check");
        return new Plan(symbol,sell,qty,price,tick,q.lower,q.upper,cap,required,Math.min(deadline,q.stamp+3000),q.move);
    }
    final Port port;
    final SharedPreferences store;
    final JSONObject data;
    final String key,symbol,ref,day;
    final int sign,trailStartBps;
    final double tick;
    boolean delivery(){return "CNC".equals(data.optString("product"));}
    String slot(){return delivery()?symbol+"/CNC":symbol;}
    long net()throws Exception{return delivery()?port.deliveryNet(symbol,data.optBoolean("carried")):port.net(symbol);}
    boolean adding(){return data.has("sentA")&&!data.optBoolean("addFinal");}
    long revision;
    interface Drain {void refresh(LiveFlow f)throws Exception;}
    Drain drain;
    java.util.concurrent.CompletableFuture<Draft> preview;
    private void noteExitMove(Price price)throws Exception{
        if(sign>0&&data.has("sellEvent")&&price.move().over()&&!data.has("sellVetoPct"))
            data.put("sellVetoPct",price.move().percent());
    }
    private Price exitPrice(Price price){
        if(price!=null&&price.usable(port.now())&&price.stamp()>=data.optLong("quoteStamp"))return price;
        if(preview==null||preview.isCompletedExceptionally())return null;
        Draft p=preview.getNow(null);
        return p!=null&&p.deadline()>=port.now()&&p.book().usable(port.now())&&
              p.book().stamp()>=data.optLong("quoteStamp")?p.book():null;
    }
    Timing timing(String action){
        if(action.equals("ADD_SHORT"))return new Timing(symbol,data.optString("addEvent"),action,data.optLong("addAt"),"ALERT",0,0);
        boolean trail=action.equals("TRAIL"),entry=action.equals("BUY")||action.equals("SHORT");
        boolean closing=action.equals("EXIT")||action.equals("CANCEL_STOP");
        long start=data.optLong("start");
        long when=trail?data.optLong("stepAt",start):entry?data.optLong("receivedAt",start):
            closing?data.optLong("sellAt",data.optLong("exitAt",start)):data.optLong("fillAt",start);
        String source=trail?data.optString("stepSource","PRICE"):entry?"ALERT":closing?data.optString("why","EXIT"):"FILL";
        return new Timing(symbol,closing?data.optString("sellEvent",data.optString("event")):data.optString("event"),
            action,when,source,trail?data.optInt("locked"):0,data.optDouble("desired",0));
    }
    void confirmed(Timing timing){
        if(timing!=null)try{port.verified(timing);}catch(RuntimeException ignored){}
    }
    private LiveFlow(Port port,SharedPreferences store,JSONObject data)throws Exception{
        this.port=port;this.store=store;this.data=data;
        trailStartBps=StepStop.validateStart(data.has("trailStartBps")?data.getInt("trailStartBps"):StepStop.ARM);
        symbol=data.getString("symbol");ref=data.getString("ref");day=data.getString("day");key="leg."+ref;
        tick=data.getDouble("tick");sign=data.getBoolean("short")?-1:1;
        need((!delivery()||sign==1)&&SignalParser.valid(symbol)&&ref.matches("M[0-9a-f]{16}")&&tick>0&&
            data.getString("owner").equals(port.owner())&&!port.owner().isEmpty(),"Account does not match open trade");
    }
    static LiveFlow recover(Port port,SharedPreferences store,String key)throws Exception{
        LiveFlow f=new LiveFlow(port,store,new JSONObject(store.getString(key,"")));
        need(f.key.equals(key),"Order identity mismatch");return f;
    }
    static LiveFlow prepare(Port port,SharedPreferences store,Plan p,String event)throws Exception{
        return prepare(port,store,p,event,false);
    }
    static LiveFlow prepare(Port port,SharedPreferences store,Plan p,String event,boolean delivery)throws Exception{
        return prepare(port,store,p,event,delivery,StepStop.ARM);
    }
    static LiveFlow prepare(Port port,SharedPreferences store,Plan p,String event,boolean delivery,int startBps)throws Exception{
        need(!delivery||!p.shortSide,"Delivery shorts prohibited");
        need(Rules.start(port.now())&&port.now()<=p.deadline&&p.qty>0&&p.price>0&&p.cap>0&&p.margin>0&&
             p.price*p.qty<=p.cap+.00001&&p.margin<=p.cap,"Entry expired or exceeds allocation");
        if(p.shortSide)p.move.require();
        String ref="M"+UUID.randomUUID().toString().replace("-","").substring(0,16);
        JSONObject row=new JSONObject().put("symbol",p.symbol).put("short",p.shortSide).put("tick",p.tick)
            .put("day",Rules.day(port.now())).put("owner",port.owner()).put("ref",ref).put("quantity",p.qty)
            .put("event",event).put("trailStartBps",StepStop.validateStart(startBps)).put("start",port.now()).put("lower",p.lower).put("upper",p.upper)
            .put("cap",p.cap).put("margin",p.margin).put("limit",p.price).put("deadline",p.deadline)
            .put("product",delivery?"CNC":"MIS").put("phase","Prepared");
        if(p.move.known())row.put("entryDayPct",p.move.percent());
        if(p.shortSide)row.put("shortChecked",p.move.allowed());
        var f=new LiveFlow(port,store,row);
        need(!store.contains(f.key)&&!store.contains("used."+event),"Repeat entry blocked");
        if(!store.edit().putString(f.key,row.toString()).putString("used."+event,ref).commit())throw new IOException();
        return f;
    }
    void save()throws Exception{
        revision++;data.put("updated",port.now());
        String encoded=data.toString();
        if(!store.edit().putString(key,encoded).commit())throw new IOException("Journal write");
        try{port.checkpoint(encoded);}catch(RuntimeException ignored){}
    }
    void phase(String value)throws Exception{data.put("phase",value);save();}
    void own()throws Exception{
        need(data.getString("owner").equals(port.owner())&&day.equals(Rules.day(port.now()))&&inSession(port.now()),
            "Session changed. Verify this position in Groww.");
    }
    long remaining(){return data.optLong("filled")-data.optLong("closed");}
    boolean flat(){return data.optBoolean("flat");}
    boolean protectedNow(){
        return (!delivery()||"ACTIVE".equals(data.optString("gttState"))&&!data.has("gttIntent"))&&
            remaining()>0&&data.optLong("covered")==remaining()&&data.optDouble("confirmed",0)>0&&
            data.optBoolean("entryFinal")&&!adding()&&!data.optBoolean("exit")&&!data.has("amend")&&!data.has("cancelS");
    }
    String side(boolean entry){return (sign==1)==entry?"BUY":"SELL";}
    static String id(JSONObject o)throws Exception{
        String id=o.getString("groww_order_id");
        need(id.matches("[A-Za-z0-9_-]{1,80}")&&!id.equalsIgnoreCase("null"),"Missing broker ID");return id;
    }
    /** Persist an irreversible intent before sending any bytes. An ambiguous write is never repeated. */
    void send(String leg,long quantity,double price,double trigger,long deadline)throws Exception{
        own();need(!data.has("sent"+leg)&&quantity>0&&price>=data.getDouble("lower")&&price<=data.getDouble("upper"),
                "Order already submitted or outside price limits");
        var body=new JSONObject().put("trading_symbol",symbol).put("quantity",quantity).put("product",delivery()?"CNC":"MIS")
            .put("exchange","NSE").put("segment","CASH").put("validity","DAY").put("price",price)
            .put("transaction_type",side(leg.equals("E")||leg.equals("A"))).put("order_reference_id",ref+leg)
            .put("trigger_price",trigger).put("order_type",leg.equals("S")?"SL":"LIMIT");
        data.put("sent"+leg,port.now()).put("qty"+leg,quantity).put("price"+leg,price);
        if(leg.equals("S"))data.put("target",trigger);
        phase(leg.equals("E")||leg.equals("A")?"Entry awaiting Groww":leg.equals("S")?"Verifying broker stop":"Exit awaiting Groww");
        String action=leg.equals("A")?"ADD_SHORT":leg.equals("E")?(sign>0?"BUY":"SHORT"):leg.equals("S")?"INITIAL_STOP":"EXIT";
        JSONObject reply=port.tracked("create",body,deadline,timing(action));
        if(!reply.isNull("groww_order_id")){data.put("id"+leg,id(reply));save();}
    }
    record Order(String id,String status,long qty,long filled,long remaining,double average,double trigger,double price){
        boolean terminal(){return GrowwOrders.terminal(status);}
        boolean rejected(){return status.equals("FAILED")||status.equals("REJECTED");}
        boolean pendingStop(){return status.equals("TRIGGER_PENDING")&&filled==0&&qty==remaining;}
    }
    Order lookup(String leg)throws Exception{
        need(data.has("sent"+leg),"No matching order intent");
        String old=data.optString("id"+leg);
        return validate(leg,port.detail(ref+leg,old));
    }
    Order validate(String leg,JSONObject x)throws Exception{
        String old=data.optString("id"+leg);
        String id=id(x);
        need((old.isEmpty()||id.equals(old))&&(ref+leg).equals(x.getString("order_reference_id"))&&
            symbol.equals(x.getString("trading_symbol"))&&"NSE".equals(x.getString("exchange"))&&
            "CASH".equals(x.getString("segment"))&&data.optString("product","MIS").equals(x.getString("product"))&&
            side(leg.equals("E")||leg.equals("A")).equals(x.getString("transaction_type"))&&
            (leg.equals("S")?"SL":"LIMIT").equals(x.getString("order_type")),"Broker identity mismatch");
        long qty=BrokerBook.integer(x,"quantity"),filled=BrokerBook.integer(x,"filled_quantity");
        long rest=BrokerBook.integer(x,"remaining_quantity");
        double avg=filled==0?0:x.getDouble("average_fill_price"),price=x.getDouble("price"),trigger=x.optDouble("trigger_price",0);
        String status=x.getString("order_status");
        need(qty>0&&filled<=qty&&rest<=qty-filled&&qty<=data.getLong("quantity")+data.optLong("addQty")&&
             (leg.equals("S")||qty==data.getLong("qty"+leg))&&Double.isFinite(avg+price+trigger)&&
             (filled==0||avg>0)&&filled>=data.optLong("fill"+leg),"Invalid broker fill state");
        if(OrderReview.filledStatus(status))need(filled==qty&&rest==0,"Incomplete broker fill");
        if("DELIVERY_AWAITED".equals(status))need(delivery()&&OrderReview.confirmedDelivery(x),"Unexpected delivery status");
        if(status.equals("REJECTED")||status.equals("FAILED"))need(filled==0,"Conflicting broker status");
        if(leg.equals("A"))need(Math.abs(price-data.getDouble("addLimit"))<.00001,"Added entry price changed");
        if(leg.equals("E"))need(Math.abs(price-data.getDouble("limit"))<.00001,"Entry price changed outside app");
        if(!old.equals(id)||filled!=data.optLong("fill"+leg)||!status.equals(data.optString("state"+leg))){
            data.put("id"+leg,id).put("fill"+leg,filled).put("state"+leg,status).put("avg"+leg,avg);save();
        }
        return new Order(id,status,qty,filled,rest,avg,trigger,price);
    }
    void cancel(String leg,Order o)throws Exception{
        if(data.has("cancel"+leg)||o.terminal())return;
        own();data.put("cancel"+leg,port.now());save();
        var reply=port.tracked("cancel",new JSONObject().put("groww_order_id",o.id).put("segment","CASH"),0,
            timing(leg.equals("S")?"CANCEL_STOP":"CANCEL_ENTRY"));
        need(o.id.equals(id(reply)),"Cancellation acknowledgement unclear");
    }
    void enter()throws Exception{
        need(!data.has("sentE"),"Entry already submitted");
        if(sign<0)need(data.optBoolean("shortChecked")&&data.optDouble("entryDayPct",Double.NaN)<=3,
            "Missing short entry check");
        try{
            send("E",data.getLong("quantity"),data.getDouble("limit"),0,data.getLong("deadline"));
        }catch(NotSent ex){data.put("flat",true);phase("Entry disarmed before dispatch");return;}
        reconcile(null);
    }
    /** One additional sell against one aggregate MIS position. Keep the original buy-stop working. */
    void addShort(Plan p,String event,long received)throws Exception{
        own();
        need(sign<0&&!delivery()&&symbol.equals(p.symbol)&&p.shortSide&&protectedNow()&&
             !data.has("addEvent")&&data.optLong("closed")==0&&remaining()>0&&p.qty>0&&
             p.tick==tick&&p.price*p.qty<=p.cap+.00001&&p.margin>0&&p.margin<=p.cap&&
             port.now()<=p.deadline&&Rules.start(port.now())&&p.price<data.getDouble("confirmed"),
             "Short addition unsafe or already recorded");
        p.move.require();
        need(!store.contains("used."+event),"Repeat short addition");
        data.put("addEvent",event).put("addAt",received).put("addQty",p.qty).put("addLimit",p.price)
            .put("addDayPct",p.move.percent()).put("addMargin",p.margin);
        need(store.edit().putString(key,data.toString()).putString("used."+event,ref).commit(),"Unable to record addition");
        try{send("A",p.qty,p.price,0,p.deadline);}
        catch(NotSent stopped){data.put("addFinal",true);phase("Addition stopped before dispatch");return;}
        reconcile(null);
    }
    private void addedState()throws Exception{
        var a=lookup("A");
        long count=data.getLong("fillE")+a.filled;
        if(count>data.getLong("filled")){
            var fills=new StepStop.Fills();
            fills.add(data.getLong("fillE"),data.getDouble("avgE"));fills.add(a.filled,a.average);
            double avg=fills.average(),hard=new StepStop(avg,false,tick,StepStop.HARD).stop();
            double desired=Math.min(data.getDouble("desired"),hard);
            data.put("average",avg).put("filled",count).put("desired",desired).put("addFillAt",port.now())
                .put("locked",0).put("coverChangedAt",port.now());
            data.remove("firstTrailAt");
            phase("Resizing MIS stop to combined fill");confirmed(timing("ADD_SHORT"));
        }
        if(a.terminal()){
            data.put("addFinal",true);phase(a.filled>0?"Additional short filled":"Addition ended without fill");
        }else if(data.optBoolean("exit")||data.optBoolean("cancelRemainder")||a.filled>0||port.now()-data.getLong("sentA")>3000){
            cancel("A",a);
        }
    }
    void requestExit(String why)throws Exception{
        if(flat())return;
        if(!data.has("exitAt"))data.put("exitAt",port.now());
        data.put("exit",true).put("why",why);phase("Exit requested · "+why);
    }
    void setFlat(String why)throws Exception{
        need(net()==0,"Groww has not confirmed flat");
        data.put("flat",true).put("covered",0).put("confirmed",0).put("flatAt",port.now());
        double gross=sign*(data.optDouble("avgS",0)*data.optLong("fillS")+data.optDouble("avgX",0)*data.optLong("fillX")
                -data.optDouble("average",0)*data.optLong("filled"));
        data.put("gross",gross);phase(why);
        if(data.optLong("filled")>0)confirmed(timing("EXIT"));
    }
    private void entryState()throws Exception{
        if(data.optBoolean("entryFinal"))return;
        var e=lookup("E");
        if(e.filled>data.optLong("filled")){
            data.put("filled",e.filled).put("average",e.average).put("fillAt",port.now());
            StepStop first=new StepStop(e.average,sign>0,tick,.02);
            double prev=data.optDouble("desired",first.stop());
            data.put("desired",sign>0?Math.max(first.stop(),prev):Math.min(first.stop(),prev));
            // The stored quantity describes the last verified broker terms. A later fill
            // changes the desired size, not those terms. protectedNow checks equality.
            if(!data.has("covered"))data.put("covered",0);
            phase("Protecting confirmed fill");
            confirmed(timing(sign>0?"BUY":"SHORT"));
        }
        if(e.terminal()){
            data.put("entryFinal",true);save();
            if(e.filled==0)setFlat(e.rejected()?"Entry rejected":"Entry cancelled");
        }else if(data.optBoolean("cancelRemainder")||data.optBoolean("exit")||e.filled>0||port.now()-data.getLong("sentE")>3000){
            cancel("E",e);
        }
    }
    double tickPrice(double price,boolean up){
        double r=Rules.quantize(price,tick,!up);
        return BigDecimal.valueOf(r).setScale(6,RoundingMode.HALF_UP).doubleValue();
    }
    double bounded(double price,boolean up)throws Exception{
        return Math.max(tickPrice(data.getDouble("lower"),true),Math.min(tickPrice(data.getDouble("upper"),false),tickPrice(price,up)));
    }
    double protectiveLimit(double trigger)throws Exception{
        // A profit step uses the nearest distinct executable tick. Keep the initial
        // emergency buffer for the hard stop. The trigger never guarantees a fill.
        double pad=data.optInt("locked")>=trailStartBps?tick:Math.max(tick,trigger*.003);
        return bounded(trigger-sign*pad,sign<0);
    }
    void checkNet(long units)throws Exception{
        need(units>=0&&net()==sign*units,"Position differs from recorded fills. Review Groww.");
    }
    void checkPair(Inspection pair,long units)throws Exception{
        if(pair==null||port.now()-pair.started()>800||port.now()<pair.started()){checkNet(units);return;}
        need(units>=0&&pair.net()==sign*units,"Position differs from recorded fills. Review Groww.");
    }
    void amend(Order s,double trigger,double limit)throws Exception{
        own();
        need(!data.has("amend")&&s.pendingStop()&&s.qty<=remaining()&&
              sign*(trigger-s.trigger)>=-1e-7,"Stop reconciliation needed");
        JSONObject body=new JSONObject().put("groww_order_id",s.id).put("segment","CASH").put("order_type","SL")
            .put("trigger_price",trigger).put("price",limit).put("quantity",remaining());
        Timing m=timing(data.optInt("locked")>0?"TRAIL":"RESIZE");
        data.put("amend",body).put("amendAt",port.now()).put("amendOrigin",m.origin)
            .put("amendSource",m.source).put("amendStep",m.bps);phase("Verifying stop change");
        var reply=port.tracked("modify",body,0,m);
        need(s.id.equals(id(reply)),"Stop change acknowledgement unclear");
    }

    /** A trigger may fill before a modification response is visible. Match the exact
     * known order ID and one of the two journalled sets of terms before cancelling. */
    boolean recognizedDuringChange(Order s)throws Exception{
        JSONObject request=data.getJSONObject("amend");
        if(!s.id.equals(request.getString("groww_order_id")))return false;
        return s.qty==data.getLong("qtyS")&&Math.abs(s.trigger-data.getDouble("target"))<1e-6&&
                Math.abs(s.price-data.getDouble("priceS"))<1e-6||
            s.qty==request.getLong("quantity")&&Math.abs(s.trigger-request.getDouble("trigger_price"))<1e-6&&
                Math.abs(s.price-request.getDouble("price"))<1e-6;
    }
    Timing applied(double trigger){
        int bps=data.optInt("amendStep");
        return new Timing(symbol,data.optString("event"),bps>0?"TRAIL":"RESIZE",
            data.optLong("amendOrigin",port.now()),data.optString("amendSource","PRICE"),bps,trigger);
    }
    /** Each price is the executable side. Never loosen a confirmed stop after a late fill. */
    boolean mark(Price q)throws Exception{return mark(q,port.now(),"PRICE");}
    boolean mark(Price q,long arrived,String source)throws Exception{
        if(flat()||remaining()<=0||q==null||!q.usable(port.now())||
           q.stamp<data.optLong("quoteStamp"))return false;
        double price=sign>0?q.bid:q.ask,avg=data.getDouble("average"),desired=data.getDouble("desired");
        double last=data.optDouble("last",avg);
        data.put("last",price).put("quoteStamp",q.stamp);
        if(data.optBoolean("exit"))return false;
        if(sign*(price-desired)<-tick*1e-6||Math.abs(price-desired)<tick*1e-6&&
            (data.optInt("locked")==0||sign*(last-desired)>tick*1e-6)){
            requestExit("Stop reached");return true;
        }
        StepStop ladder=new StepStop(avg,sign>0,tick,StepStop.HARD,trailStartBps);
        ladder.update(price);
        if(ladder.armed()&&sign*(ladder.stop()-desired)>tick*1e-6){
            if(!data.has("firstTrailAt"))data.put("firstTrailAt",arrived);
            data.put("desired",tickPrice(ladder.stop(),sign>0)).put("locked",ladder.lockedBps())
                .put("stepAt",arrived).put("stepSource",source);
            save();return true;
        }
        return false;
    }
    void reconcile(Price q)throws Exception{reconcile(q,null);}
    void reconcile(Price q,Inspection pair)throws Exception{
        if(flat())return;
        if(!data.has("sentE")){data.put("flat",true);phase("Interrupted before order dispatch");return;}
        own();
        if(!delivery()&&"Close studies".equals(Rules.session(port.now()))&&!data.optBoolean("exit"))requestExit("Intraday cutoff");
        entryState();if(flat()||data.optLong("filled")==0)return;
        if(delivery()){DeliveryStop.reconcile(this,q);return;}
        if(adding())addedState();
        long filled=data.getLong("filled");
        boolean entryDone=data.optBoolean("entryFinal")&&!adding();
        if(data.has("sentS")&&pair==null&&!data.has("sentX")&&entryDone&&
              "TRIGGER_PENDING".equals(data.optString("stateS"))){
            pair=port.inspect(ref+"S",data.optString("idS"),symbol);
        }
        Order s=!data.has("sentS")?null:pair==null?lookup("S"):validate("S",pair.row());
        if(s!=null){
            data.put("closed",s.filled+data.optLong("fillX"));
            if(!s.pendingStop()){
                data.put("covered",0).put("confirmed",0);
                if(!data.optBoolean("exit")&&(s.terminal()||s.filled>0||"OPEN".equals(s.status))){
                    if(s.rejected()||s.status.equals("CANCELLED"))data.put("risk",true);
                    requestExit(s.rejected()?"Stop rejected":"Stop triggered or cancelled");
                }
            }
            if(s.terminal()&&s.filled==filled&&entryDone&&!data.has("sentX")){
                setFlat("Broker stop filled · flat");return;
            }
        }
        if(data.has("sentX")){
            need(entryDone&&(s==null||s.terminal()),"Exit requires settled entry and stop");
            var exit=lookup("X");
            long closed=(s==null?0:s.filled)+exit.filled;
            need(closed<=filled,"Exit overfill");data.put("closed",closed);
            if(exit.terminal()&&closed==filled){setFlat("Exit confirmed · flat");return;}
            checkNet(filled-closed);
            if(exit.terminal()||port.now()-data.getLong("sentX")>4000){
                data.put("risk",true);phase("Exit incomplete · manage in Groww");
            }else phase("Exit pending · "+remaining()+" remaining");
            return;
        }
        if(remaining()==0){phase("Waiting for final broker status");return;}
        if(!data.has("sentS")&&(!data.optBoolean("exit")||!entryDone)){
            double trigger=data.getDouble("desired"),limit=protectiveLimit(trigger);
            checkNet(remaining());
            if(trigger<=data.getDouble("lower")||trigger>=data.getDouble("upper")||sign*(trigger-limit)<0){
                data.put("risk",true);requestExit("No valid stop inside circuit");
            }else{
                send("S",remaining(),limit,trigger,0);
                pair=port.inspect(ref+"S",data.optString("idS"),symbol);
                s=validate("S",pair.row());
                if(!s.pendingStop()){
                    if(s.rejected()){data.put("risk",true);requestExit("Stop rejected");}
                    else{phase("Waiting for Groww stop confirmation");return;}
                }
            }
        }
        if(s!=null&&s.pendingStop()){
            Timing verifiedChange=null;
            if(data.has("amend")){
                JSONObject x=data.getJSONObject("amend");
                if(s.qty!=x.getLong("quantity")||Math.abs(s.trigger-x.getDouble("trigger_price"))>1e-6||
                    Math.abs(s.price-x.getDouble("price"))>1e-6){
                    // An unacknowledged modify can still leave the original stop working.
                    // Never repeat the modify. Only an independently matched old stop can be cancelled.
                    if(!data.optBoolean("exit")){
                        need(port.now()-data.getLong("amendAt")<3500,"Stop change unresolved · check Groww");
                        return;
                    }
                }else{
                    verifiedChange=applied(s.trigger);
                    data.put("target",s.trigger).put("priceS",s.price).put("qtyS",s.qty);data.remove("amend");save();
                }
            }
            need(s.qty==data.getLong("qtyS")&&Math.abs(s.trigger-data.getDouble("target"))<1e-6&&
                 Math.abs(s.price-data.getDouble("priceS"))<1e-6&&s.qty<=remaining(),"Stop changed outside the app");
            checkPair(pair,remaining());
            if(data.optLong("covered")!=s.qty||Math.abs(data.optDouble("confirmed",0)-s.trigger)>1e-6){
                data.put("covered",s.qty).put("confirmed",s.trigger).put("verifiedAt",port.now());
                phase("Groww stop confirmed");
                confirmed(verifiedChange==null?timing("INITIAL_STOP"):verifiedChange);
            }
        }
        if(q!=null)mark(q);
        if(drain!=null&&!data.optBoolean("exit"))drain.refresh(this);
        if(data.optBoolean("exit")&&entryDone){
            if(s!=null&&!s.terminal()&&!s.pendingStop()&&!s.status.equals("OPEN")&&s.filled==0){
                phase("Waiting for stop status");return;
            }
            if(s!=null&&data.has("amend")&&!s.terminal()){
                need(recognizedDuringChange(s),"Unexpected stop terms. Verify the change in Groww.");
                if(!s.pendingStop()&&!"OPEN".equals(s.status)){
                    phase("Waiting for amendment status");return;
                }
            }
            Price executable=exitPrice(q);
            if(executable==null)executable=port.quote(symbol);
            need(executable.usable(port.now()),"No fresh exit quote. Review Groww.");
            noteExitMove(executable);
            if(s!=null&&!s.terminal()){
                if(s.pendingStop()&&pair!=null&&port.now()-pair.started()<=350)checkPair(pair,remaining());
                else checkNet(remaining());
                cancel("S",s);s=lookup("S");
                data.put("closed",s.filled);save();
                if(!s.terminal()){phase("Waiting for stop cancellation");return;}
                if(remaining()==0){setFlat("Broker stop won exit race · flat");return;}
            }
            data.put("covered",0).put("confirmed",0);save();
            checkNet(remaining());
            if(!executable.usable(port.now()))executable=port.quote(symbol);
            need(executable.usable(port.now()),"Refresh the exit quote in Groww");
            noteExitMove(executable);
            double at=sign>0?executable.bid:executable.ask;
            double limit=bounded(at-sign*Math.max(tick,at*.003),sign<0);
            need(sign*(at-limit)>=-1e-6,"Exit outside price bounds");
            send("X",remaining(),limit,0,0);
            Order x=lookup("X");
            data.put("closed",(s==null?0:s.filled)+x.filled);
            if(x.terminal()&&remaining()==0)setFlat("Exit confirmed · flat");
            else{if(x.rejected())data.put("risk",true);phase("Exit awaiting confirmation");}
            return;
        }
        if(s==null||!s.pendingStop()){
            if(s!=null&&!s.terminal()&&port.now()-data.getLong("sentS")>3500)
                need(false,"Protection not acknowledged · check Groww");
            return;
        }
        double wanted=data.getDouble("desired");
        if(sign*(wanted-s.trigger)>tick*1e-6||s.qty!=remaining()){
            // Groww may not accept a trigger already crossed. Never relax the existing trigger.
            if(wanted<=data.getDouble("lower")||wanted>=data.getDouble("upper")){
                requestExit("Trail at circuit boundary");return;
            }
            if(s.qty==remaining()&&sign*(data.optDouble("last",wanted)-wanted)<-tick*1e-6)return;
            amend(s,wanted,protectiveLimit(wanted));
            Inspection proof=port.inspect(ref+"S",s.id,symbol);
            var changed=validate("S",proof.row);
            if(changed.pendingStop()&&changed.qty==remaining()&&Math.abs(changed.trigger-wanted)<1e-6&&
                Math.abs(changed.price-protectiveLimit(wanted))<1e-6){
                checkPair(proof,remaining());data.remove("amend");
                data.put("confirmed",wanted).put("covered",changed.qty).put("verifiedAt",port.now())
                    .put("target",wanted).put("priceS",changed.price).put("qtyS",changed.qty);
                phase("Groww stop confirmed");
                confirmed(applied(wanted));
            }
        }
    }
}
