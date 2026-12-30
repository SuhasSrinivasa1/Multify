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
    interface Port {
        String owner();long now();
        default void checkpoint(String data){}
        long net(String symbol)throws Exception;
        JSONObject detail(String reference,String id)throws Exception;
        JSONObject post(String operation,JSONObject body,long entryDeadline)throws Exception;
        Price quote(String symbol)throws Exception;
    }
    interface Market extends Port {
        boolean same();
        Plan plan(String symbol,boolean sell,double cap,double low,double high,long deadline)throws Exception;
    }
    interface Margin {double required(double price,long units)throws Exception;}
    record Price(double bid,double ask,long stamp,long bids,long offers,double lower,double upper){
        boolean usable(long t){
            return Double.isFinite(bid+ask)&&bid>0&&ask>=bid&&stamp>0&&stamp<=t&&t-stamp<=3000&&bids>0&&offers>0;
        }
    }
    record Plan(String symbol,boolean shortSide,long qty,double price,double tick,double lower,
                double upper,double cap,double margin,long deadline){}
    static boolean inSession(long t){
        String s=Rules.session(t);return s.equals("Study window")||s.equals("Exits only")||s.equals("Close studies");
    }
    static void need(boolean ok,String message)throws ReadOnly.Fault{
        if(!ok)throw new ReadOnly.Fault(message);
    }
    static Plan plan(String symbol,boolean sell,double cap,double low,double high,long deadline,double tick,long freeze,
                     Price q,double cash,double available,Margin margin,LongSupplier clock)throws Exception{
        long t=clock.getAsLong();
        need(SignalParser.valid(symbol)&&Rules.start(t)&&t<=deadline&&q.usable(t),"No fresh executable quote");
        need(Double.isFinite(cap+tick+q.lower+q.upper+cash+available+low+high)&&tick>0&&cap>0&&cap<=1e12&&
            available>0&&cash>0&&q.lower>0&&q.upper>q.lower&&q.bid>q.lower&&q.ask<q.upper&&freeze>=0,"Check cash, tick or price band");
        double price=sell?q.bid:q.ask;
        need((q.ask-q.bid)/q.bid<=.003&&price>=low*.995&&price<=high*1.005&&low>0&&high>=low,"Price moved outside the alert range");
        need(Math.abs(price/tick-Math.rint(price/tick))<.00001,"Unexpected price increment");
        double hard=new StepStop(price,!sell,tick,.02).stop();
        need(hard>q.lower&&hard<q.upper&&Math.abs(hard-price)>=tick*.99,"Stop outside price limits");
        // Notional ceiling, independent of how much intraday leverage the broker offers.
        long qty=BigDecimal.valueOf(Math.min(cap,Math.min(cash,available))).divide(BigDecimal.valueOf(price),0,RoundingMode.DOWN).longValue();
        qty=Math.min(qty,sell?q.bids:q.offers);
        if(freeze>0)qty=Math.min(qty,freeze);
        need(qty>0&&qty<=Integer.MAX_VALUE,"No affordable shares");
        double required=margin.required(price,qty);
        need(Double.isFinite(required)&&required>0&&required<=Math.min(cap,Math.min(cash,available)),"Insufficient broker margin");
        t=clock.getAsLong();need(q.usable(t)&&t<=deadline&&Rules.start(t),"Quote or alert expired during margin check");
        return new Plan(symbol,sell,qty,price,tick,q.lower,q.upper,cap,required,Math.min(deadline,q.stamp+3000));
    }
    final Port port;
    final SharedPreferences store;
    final JSONObject data;
    final String key,symbol,ref,day;
    final int sign;
    final double tick;
    private LiveFlow(Port port,SharedPreferences store,JSONObject data)throws Exception{
        this.port=port;this.store=store;this.data=data;
        symbol=data.getString("symbol");ref=data.getString("ref");day=data.getString("day");key="leg."+ref;
        tick=data.getDouble("tick");sign=data.getBoolean("short")?-1:1;
        need(SignalParser.valid(symbol)&&ref.matches("M[0-9a-f]{16}")&&tick>0&&
            data.getString("owner").equals(port.owner())&&!port.owner().isEmpty(),"Account does not match open trade");
    }
    static LiveFlow recover(Port port,SharedPreferences store,String key)throws Exception{
        LiveFlow f=new LiveFlow(port,store,new JSONObject(store.getString(key,"")));
        need(f.key.equals(key),"Order identity mismatch");return f;
    }
    static LiveFlow prepare(Port port,SharedPreferences store,Plan p,String event)throws Exception{
        need(Rules.start(port.now())&&port.now()<=p.deadline&&p.qty>0&&p.price>0&&p.cap>0&&p.margin>0&&
             p.price*p.qty<=p.cap+.00001&&p.margin<=p.cap,"Entry expired or exceeds allocation");
        String ref="M"+UUID.randomUUID().toString().replace("-","").substring(0,16);
        JSONObject row=new JSONObject().put("symbol",p.symbol).put("short",p.shortSide).put("tick",p.tick)
            .put("day",Rules.day(port.now())).put("owner",port.owner()).put("ref",ref).put("quantity",p.qty)
            .put("event",event).put("start",port.now()).put("lower",p.lower).put("upper",p.upper)
            .put("cap",p.cap).put("margin",p.margin).put("limit",p.price).put("deadline",p.deadline)
            .put("phase","Prepared");
        var f=new LiveFlow(port,store,row);
        need(!store.contains(f.key)&&!store.contains("used."+event),"Repeat entry blocked");
        if(!store.edit().putString(f.key,row.toString()).putString("used."+event,ref).commit())throw new IOException();
        return f;
    }
    void save()throws Exception{
        data.put("updated",port.now());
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
        return remaining()>0&&data.optLong("covered")==remaining()&&data.optDouble("confirmed",0)>0&&
            data.optBoolean("entryFinal")&&!data.optBoolean("exit")&&!data.has("amend")&&!data.has("cancelS");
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
        var body=new JSONObject().put("trading_symbol",symbol).put("quantity",quantity).put("product","MIS")
            .put("exchange","NSE").put("segment","CASH").put("validity","DAY").put("price",price)
            .put("transaction_type",side(leg.equals("E"))).put("order_reference_id",ref+leg)
            .put("trigger_price",trigger).put("order_type",leg.equals("S")?"SL":"LIMIT");
        data.put("sent"+leg,port.now()).put("qty"+leg,quantity).put("price"+leg,price);
        if(leg.equals("S"))data.put("target",trigger);
        phase(leg.equals("E")?"Entry awaiting Groww":leg.equals("S")?"Verifying broker stop":"Exit awaiting Groww");
        JSONObject reply=port.post("create",body,deadline);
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
        JSONObject x=port.detail(ref+leg,old);
        String id=id(x);
        need((old.isEmpty()||id.equals(old))&&(ref+leg).equals(x.getString("order_reference_id"))&&
            symbol.equals(x.getString("trading_symbol"))&&"NSE".equals(x.getString("exchange"))&&
            "CASH".equals(x.getString("segment"))&&"MIS".equals(x.getString("product"))&&
            side(leg.equals("E")).equals(x.getString("transaction_type"))&&
            (leg.equals("S")?"SL":"LIMIT").equals(x.getString("order_type")),"Broker identity mismatch");
        long qty=BrokerBook.integer(x,"quantity"),filled=BrokerBook.integer(x,"filled_quantity");
        long rest=BrokerBook.integer(x,"remaining_quantity");
        double avg=filled==0?0:x.getDouble("average_fill_price"),price=x.getDouble("price"),trigger=x.optDouble("trigger_price",0);
        String status=x.getString("order_status");
        boolean terminal=GrowwOrders.terminal(status);
        need(qty>0&&filled<=qty&&rest<=qty-filled&&qty<=data.getLong("quantity")&&
             (leg.equals("S")||qty==data.getLong("qty"+leg))&&Double.isFinite(avg+price+trigger)&&
             (filled==0||avg>0)&&filled>=data.optLong("fill"+leg),"Invalid broker fill state");
        if(status.equals("EXECUTED")||status.equals("COMPLETED"))need(filled==qty&&rest==0,"Incomplete broker fill");
        if(status.equals("REJECTED")||status.equals("FAILED"))need(filled==0,"Conflicting broker status");
        if(leg.equals("E"))need(Math.abs(price-data.getDouble("limit"))<.00001,"Entry price changed outside app");
        if(!old.equals(id)||filled!=data.optLong("fill"+leg)||!status.equals(data.optString("state"+leg))){
            data.put("id"+leg,id).put("fill"+leg,filled).put("state"+leg,status).put("avg"+leg,avg);save();
        }
        return new Order(id,status,qty,filled,rest,avg,trigger,price);
    }
    void cancel(String leg,Order o)throws Exception{
        if(data.has("cancel"+leg)||o.terminal())return;
        own();data.put("cancel"+leg,port.now());save();
        var reply=port.post("cancel",new JSONObject().put("groww_order_id",o.id).put("segment","CASH"),0);
        need(o.id.equals(id(reply)),"Cancellation acknowledgement unclear");
    }
    void enter()throws Exception{
        need(!data.has("sentE"),"Entry already submitted");
        try{
            send("E",data.getLong("quantity"),data.getDouble("limit"),0,data.getLong("deadline"));
        }catch(NotSent ex){data.put("flat",true);phase("Entry disarmed before dispatch");return;}
        reconcile(null);
    }
    void requestExit(String why)throws Exception{
        if(flat())return;
        if(!data.has("exitAt"))data.put("exitAt",port.now());
        data.put("exit",true).put("why",why);phase("Exit requested · "+why);
    }
    void setFlat(String why)throws Exception{
        need(port.net(symbol)==0,"Groww has not confirmed flat");
        data.put("flat",true).put("covered",0).put("confirmed",0).put("flatAt",port.now());
        double gross=sign*(data.optDouble("avgS",0)*data.optLong("fillS")+data.optDouble("avgX",0)*data.optLong("fillX")
                -data.optDouble("average",0)*data.optLong("filled"));
        data.put("gross",gross);phase(why);
    }
    private void entryState()throws Exception{
        if(data.optBoolean("entryFinal"))return;
        var e=lookup("E");
        if(e.filled>data.optLong("filled")){
            data.put("filled",e.filled).put("average",e.average).put("fillAt",port.now());
            StepStop first=new StepStop(e.average,sign>0,tick,.02);
            double prev=data.optDouble("desired",first.stop());
            data.put("desired",sign>0?Math.max(first.stop(),prev):Math.min(first.stop(),prev));
            data.put("covered",0);phase("Protecting confirmed fill");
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
        return bounded(trigger-sign*Math.max(tick,trigger*.003),sign<0);
    }
    void checkNet(long units)throws Exception{
        need(units>=0&&port.net(symbol)==sign*units,"Position differs from recorded fills. Review Groww.");
    }
    void amend(Order s,double trigger,double limit)throws Exception{
        own();
        need(!data.has("amend")&&s.pendingStop()&&s.qty<=remaining()&&
              sign*(trigger-s.trigger)>=-1e-7,"Stop reconciliation needed");
        JSONObject body=new JSONObject().put("groww_order_id",s.id).put("segment","CASH").put("order_type","SL")
            .put("trigger_price",trigger).put("price",limit).put("quantity",remaining());
        data.put("amend",body).put("amendAt",port.now());phase("Verifying stop change");
        var reply=port.post("modify",body,0);
        need(s.id.equals(id(reply)),"Stop change acknowledgement unclear");
    }

    /** Each price is the executable side. Never loosen a confirmed stop after a late fill. */
    boolean mark(Price q)throws Exception{
        if(flat()||remaining()<=0||data.optBoolean("exit")||q==null||!q.usable(port.now())||
           q.stamp<data.optLong("quoteStamp"))return false;
        double price=sign>0?q.bid:q.ask,avg=data.getDouble("average"),desired=data.getDouble("desired");
        double last=data.optDouble("last",avg);
        data.put("last",price).put("quoteStamp",q.stamp);
        if(sign*(price-desired)<-tick*1e-6||Math.abs(price-desired)<tick*1e-6&&
            (data.optInt("locked")==0||sign*(last-desired)>tick*1e-6)){
            requestExit("Stop reached");return true;
        }
        StepStop ladder=new StepStop(avg,sign>0,tick,.02);
        ladder.update(price);
        if(ladder.armed()&&sign*(ladder.stop()-desired)>tick*1e-6){
            data.put("desired",tickPrice(ladder.stop(),sign>0)).put("locked",ladder.lockedBps());
            save();return true;
        }
        return false;
    }
    void reconcile(Price q)throws Exception{
        if(flat())return;
        if(!data.has("sentE")){data.put("flat",true);phase("Interrupted before order dispatch");return;}
        own();
        if("Close studies".equals(Rules.session(port.now()))&&!data.optBoolean("exit"))requestExit("Intraday cutoff");
        entryState();if(flat()||data.optLong("filled")==0)return;
        long filled=data.getLong("filled");
        boolean entryDone=data.optBoolean("entryFinal");
        Order s=data.has("sentS")?lookup("S"):null;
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
                s=lookup("S");
                if(!s.pendingStop()){
                    if(s.rejected()){data.put("risk",true);requestExit("Stop rejected");}
                    else{phase("Waiting for Groww stop confirmation");return;}
                }
            }
        }
        if(s!=null&&s.pendingStop()){
            if(data.has("amend")){
                JSONObject x=data.getJSONObject("amend");
                if(s.qty!=x.getLong("quantity")||Math.abs(s.trigger-x.getDouble("trigger_price"))>1e-6||
                    Math.abs(s.price-x.getDouble("price"))>1e-6){
                    need(port.now()-data.getLong("amendAt")<3500,"Stop change unresolved · check Groww");
                    return;
                }
                data.put("target",s.trigger).put("priceS",s.price).put("qtyS",s.qty);data.remove("amend");save();
            }
            need(s.qty==data.getLong("qtyS")&&Math.abs(s.trigger-data.getDouble("target"))<1e-6&&
                 Math.abs(s.price-data.getDouble("priceS"))<1e-6&&s.qty<=remaining(),"Stop changed outside the app");
            checkNet(remaining());
            if(data.optLong("covered")!=s.qty||Math.abs(data.optDouble("confirmed",0)-s.trigger)>1e-6){
                data.put("covered",s.qty).put("confirmed",s.trigger).put("verifiedAt",port.now());
                phase("Groww stop confirmed");
            }
        }
        if(q!=null)mark(q);
        if(data.optBoolean("exit")&&entryDone){
            if(s!=null&&!s.terminal()&&!s.pendingStop()&&!s.status.equals("OPEN")&&s.filled==0){
                phase("Waiting for stop status");return;
            }
            if(s!=null&&data.has("amend")&&!s.terminal()){phase("Waiting for amendment status");return;}
            Price executable=q!=null&&q.usable(port.now())?q:port.quote(symbol);
            need(executable.usable(port.now()),"No fresh exit quote. Review Groww.");
            if(s!=null&&!s.terminal()){
                checkNet(remaining());
                cancel("S",s);s=lookup("S");
                data.put("closed",s.filled);save();
                if(!s.terminal()){phase("Waiting for stop cancellation");return;}
                if(remaining()==0){setFlat("Broker stop won exit race · flat");return;}
            }
            data.put("covered",0).put("confirmed",0);save();
            checkNet(remaining());
            if(!executable.usable(port.now()))executable=port.quote(symbol);
            need(executable.usable(port.now()),"Refresh the exit quote in Groww");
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
            var changed=lookup("S");
            if(changed.pendingStop()&&changed.qty==remaining()&&Math.abs(changed.trigger-wanted)<1e-6&&
                Math.abs(changed.price-protectiveLimit(wanted))<1e-6){
                checkNet(remaining());data.remove("amend");
                data.put("confirmed",wanted).put("covered",changed.qty).put("verifiedAt",port.now())
                    .put("target",wanted).put("priceS",changed.price).put("qtyS",changed.qty);
                phase("Groww stop confirmed");
            }
        }
    }
}
