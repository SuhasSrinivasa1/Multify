package com.multify.intraday;
import org.json.*;
import java.util.*;
import android.os.SystemClock;

/** Opt-in, process-scoped account and order checks. This path has no write transport. */
final class BrokerDesk {
    private final Collector collector;
    private final ReadOnly api;
    private final Journal db;
    private record Window(long start,long epoch,int flags){}
    private volatile Window current;
    private final Set<String> seen=new HashSet<>();
    volatile String result="No broker check yet";
    volatile long updated;
    BrokerDesk(Collector c){collector=c;api=c.api;db=c.db;}
    boolean enabled(){
        Window w=current;
        if(w==null)return false;
        if(!available(w))stop("Session, listener or network changed");
        return current!=null;
    }
    private boolean available(Window w){
        return w!=null&&w==current&&SignalListener.connected&&collector.allow()&&
            w.epoch==api.epoch&&api.sameNetwork()&&db.actions().bits()==w.flags&&
            Rules.day(w.start).equals(Rules.day(now()))&&db.error.isEmpty();
    }
    private void show(String text){
        result=text;updated=System.currentTimeMillis();db.revision++;
    }
    synchronized void stop(String reason){
        if(current!=null)show(reason+" • checks off");
        current=null;
    }
    private void need(boolean value,String error)throws ReadOnly.Fault{if(!value)throw new ReadOnly.Fault(error);}
    private BrokerBook audit()throws Exception{
        api.orders="Checking today's orders";
        try{
            String t=api.token();
            JSONArray orders=api.request(ReadOnly.Route.ORDERS,t,null,null).getJSONArray("order_list");
            JSONArray oco=api.request(ReadOnly.Route.ACTIVE_OCO,t,null,null).getJSONArray("orders");
            BrokerBook book=BrokerBook.read(orders,oco);api.orders=book.summary();return book;
        }catch(Exception e){api.orders="Check incomplete";throw e;}
    }
    private void checkInventory()throws Exception{
        need(api.sameNetwork(),"Recheck registered IP under Groww setup");
        api.recheckAddress();api.verify();
        BrokerBook book=audit();
        need(api.currentIp(),"Network changed • sign in again");
        need(api.openMis==0,"Existing MIS position • manage in Groww");
        need(book.quiet(),"Pending orders • review in Groww");
        need(api.clearCash>0&&api.funds>0,"Check clear cash and available MIS funds");
    }
    long now(){return collector.now();}
    private volatile long request;
    synchronized void cancel(String reason){request++;stop(reason);}
    void check(boolean enable){
        if(collector.busy||collector.history.running){show("Finish the current account check or backfill");return;}
        cancel("New check");final long id=request;
        show("Checking address, profile, funds, positions and orders…");
        collector.run(()->{
            try{
                checkInventory();
                if(enable){
                    need(SignalListener.connected,"Enable notification access");
                    need(collector.allow(),"Resume new shadow entries first");
                    Actions a=db.actions();
                    need(a.on(Actions.CLOSE),"Enable matching exits");
                    need((a.on(Actions.BUY)&&!a.on(Actions.COUNTER))||a.on(Actions.DIRECT),"Choose single LONG or bearish releases");
                    api.master();
                    synchronized(this){
                        if(id!=request)return;
                        need(api.currentIp()&&SignalListener.connected&&collector.allow(),"Recheck listener, session and IP");
                        current=new Window(now(),api.epoch,a.bits());
                        show("Waiting for a new alert • read only");
                    }
                }else if(id==request)show("Account reads passed • order permission unverified");
            }catch(Exception e){
                if(id==request)show(reason(e)+" • checks off");throw e;
            }
        });
    }
    static String reason(Exception e){
        return e instanceof ReadOnly.Fault f?f.label:"Check Groww connection or response";
    }
    private String gate(Window w,JSONObject e,boolean fresh){
        if(!available(w))return "Session changed";
        return Ticket.skip(e.optString("type"),fresh,e.optLong("post"),e.optLong("at"),w.start,
            now(),e.optBoolean("paused")||!collector.allow(),
            e.optString("id").equals(collector.newest.get(e.optString("symbol"))),new Actions(w.flags&e.optInt("actions",0)));
    }
    /** Only called for new system notifications after the journal accepted the event. */
    void offer(JSONObject e,boolean fresh){
        Window w=current;
        if(!fresh||w==null)return;
        if(!available(w)){cancel("Check network and session");return;}
        String symbol=e.optString("symbol"),why=gate(w,e,fresh);
        if(!why.isEmpty()){show(symbol+" • "+why);return;}
        String fp=e.optString("fingerprint");
        synchronized(this){if(fp.isEmpty()||!seen.add(fp)){show(symbol+" • Repeat release held");return;}}
        final double budget=db.budget(symbol),hard=(db.actions().simple()?StepStop.HARD:db.pref("hard",1)/100);
        long queued=SystemClock.elapsedRealtime();
        collector.account.execute(()->{
            if(!available(w))return;
            try{
                checkSignal(w,e);
                show(symbol+" • Checking account and quote");
                checkInventory();
                if(w!=current)return;
                checkFresh(w,e);
                ReadOnly.Instrument in=api.symbols.get(symbol);
                need(in!=null&&in.intraday()&&in.lot()>0,"MIS symbol unavailable");
                JSONObject q=api.quote(symbol);
                long trade=q.getLong("last_trade_time");
                if("SHORT_OBSERVATION".equals(e.optString("type")))ShortRule.from(q).require();
                Ticket draft;
                try{
                    draft=Ticket.prepare(symbol,"SHORT_OBSERVATION".equals(e.getString("type")),
                        e.getDouble("low"),e.getDouble("high"),e.getDouble("sl"),budget,api.funds,api.clearCash,hard,
                        q.getDouble("bid_price"),q.getDouble("offer_price"),BrokerBook.integer(q,"bid_quantity"),
                        BrokerBook.integer(q,"offer_quantity"),trade,now(),
                        q.getDouble("lower_circuit_limit"),q.getDouble("upper_circuit_limit"),in.tick(),in.lot(),in.limit());
                }catch(IllegalArgumentException ex){throw new ReadOnly.Fault(ex.getMessage());}
                checkFresh(w,e);
                double required=api.required(api.token(),symbol,draft.limit(),draft.qty(),draft.shortSide());
                long now=now();
                need(draft.sufficient(required),"Required margin exceeds ceiling");
                need(now>=trade&&now-trade<=3000&&SystemClock.elapsedRealtime()-queued<=Ticket.ALERT_AGE,"Quote expired");
                need(budget==db.budget(symbol)&&hard==(db.actions().simple()?StepStop.HARD:db.pref("hard",1)/100),"Settings changed");
                checkFresh(w,e);
                String text=String.format(Locale.ROOT,
                    "%s  •  %s %,d × ₹%.2f\nValue ₹%,.2f   Margin ₹%,.2f\nStop ₹%.2f   Risk ₹%,.2f before gaps and costs\n%d ms from alert receipt · no order sent",
                    symbol,draft.shortSide()?"SELL":"BUY",draft.qty(),draft.limit(),draft.limit()*draft.qty(),required,
                    draft.stop(),draft.hardRisk(),now-e.getLong("at"));
                synchronized(this){if(w==current)show(text);}
            }catch(Exception ex){
                synchronized(this){
                    if(w!=current)return;
                    if(!(ex instanceof ReadOnly.Fault)||!api.sameNetwork()||api.until>System.currentTimeMillis()
                            ||reason(ex).startsWith("403")||reason(ex).startsWith("401")){
                        stop(reason(ex));
                    }else show(symbol+" • "+reason(ex)+" • no order sent");
                }
            }
        });
    }
    private void checkSignal(Window w,JSONObject e)throws Exception{
        String why=gate(w,e,true);need(why.isEmpty(),why);
    }
    private void checkFresh(Window w,JSONObject e)throws Exception{
        checkSignal(w,e);
        need(api.currentIp(),"IP check expired");
    }
}
