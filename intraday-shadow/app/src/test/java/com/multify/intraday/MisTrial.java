package com.multify.intraday;

import android.content.SharedPreferences;
import org.json.JSONObject;
import java.io.IOException;

/**
 * Integration source set only. Order contract for controlled Groww broker trials.
 * No production transport. A Wire returns unwrapped SUCCESS payloads or throws.
 * One fresh private store per account/day. An entry key is the canonical campaign reference.
 * A test approval does not confer authorization for any production account.
 */
final class MisTrial {
    interface Wire {
        JSONObject call(String path,JSONObject post)throws Exception;
        long net(String symbol)throws Exception;
    }
    record Snapshot(String id,String status,long qty,long filled,long remaining,double price,double trigger){
        boolean terminal(){return status.equals("EXECUTED")||status.equals("COMPLETED")||status.equals("CANCELLED");}
    }
    private final Wire wire;
    private final SharedPreferences log;
    private final String ref;
    private final Ticket ticket;
    private final String in,out;
    private final int sign;
    private static void require(boolean value)throws IOException{
        if(!value)throw new IOException("Hold and reconcile");
    }
    MisTrial(Wire wire,SharedPreferences log,Ticket plan,String campaign)throws Exception{
        require(campaign.matches("[A-Za-z0-9]{8,17}")&&SignalParser.valid(plan.symbol())&&plan.qty()>0&&
            Double.isFinite(plan.limit()+plan.stop())&&plan.limit()>0&&plan.stop()>0&&
            (plan.shortSide()?plan.stop()>plan.limit():plan.stop()<plan.limit()));
        this.ref=campaign;this.log=log;this.wire=wire;ticket=plan;
        in=plan.shortSide()?"SELL":"BUY";out=plan.shortSide()?"BUY":"SELL";sign=plan.shortSide()?-1:1;
    }
    private static String identity(JSONObject payload)throws Exception{
        String id=payload.getString("groww_order_id");
        require(id.matches("[A-Za-z0-9_-]{1,80}")&&!id.equalsIgnoreCase("null"));return id;
    }
    private String get(String key){return log.getString(ref+"."+key,"");}
    private void remember(String key,String value)throws Exception{
        require(log.edit().putString(ref+"."+key,value).commit());
    }
    private JSONObject create(String suffix,long qty,double price,double trigger)throws Exception{
        return new JSONObject().put("trading_symbol",ticket.symbol()).put("quantity",qty)
            .put("transaction_type",suffix.equals("E")?in:out).put("order_reference_id",ref+suffix)
            .put("product","MIS").put("segment","CASH").put("exchange","NSE").put("validity","DAY")
            .put("order_type",suffix.equals("S")?"SL":"LIMIT").put("price",price).put("trigger_price",trigger);
    }
    private void once(String action,String path,JSONObject body)throws Exception{
        String key="intent."+action;
        synchronized(log){
            String prior=get(key);
            if(!prior.isEmpty()){require(prior.equals(body.toString()));return;}
            remember(key,body.toString());
        }
        // No retry of a mutating request. Missing IDs and lost responses require a read.
        JSONObject reply=wire.call("order/"+path,body);
        if(path.equals("create")){
            if(!reply.isNull("groww_order_id"))remember("id."+action,identity(reply));
        }else require(body.getString("groww_order_id").equals(identity(reply)));
    }
    Snapshot lookup(String suffix)throws Exception{
        require(suffix.matches("[ESX]")&&!get("intent."+suffix).isEmpty());
        String id=get("id."+suffix);
        if(id.isEmpty()){
            var found=wire.call("order/status/reference/"+ref+suffix+"?segment=CASH",null);
            require((ref+suffix).equals(found.getString("order_reference_id")));
            id=identity(found);remember("id."+suffix,id);
        }
        JSONObject d=wire.call("order/detail/"+id+"?segment=CASH",null);
        require(id.equals(identity(d))&&ticket.symbol().equals(d.getString("trading_symbol"))&&
            (ref+suffix).equals(d.getString("order_reference_id"))&&"CASH".equals(d.getString("segment"))&&
            "NSE".equals(d.getString("exchange"))&&"MIS".equals(d.getString("product"))&&
            (suffix.equals("S")?"SL":"LIMIT").equals(d.getString("order_type"))&&
            (suffix.equals("E")?in:out).equals(d.getString("transaction_type")));
        long qty=BrokerBook.integer(d,"quantity"),filled=BrokerBook.integer(d,"filled_quantity");
        long remaining=BrokerBook.integer(d,"remaining_quantity");
        String state=d.getString("order_status");
        require(qty>0&&qty<=ticket.qty()&&filled<=qty&&remaining<=qty-filled);
        if(suffix.equals("E"))require(qty==ticket.qty());
        if(state.equals("EXECUTED")||state.equals("COMPLETED"))require(filled==qty&&remaining==0);
        if(filled>0)require(d.getDouble("average_fill_price")>0);
        return new Snapshot(id,state,qty,filled,remaining,d.getDouble("price"),d.optDouble("trigger_price",0));
    }
    synchronized Snapshot enter(double requirement)throws Exception{
        if(get("intent.E").isEmpty()){
            require(ticket.sufficient(requirement)&&wire.net(ticket.symbol())==0);
            once("E","create",create("E",ticket.qty(),ticket.limit(),0));
        }
        return lookup("E");
    }
    private void stopTerms(double trigger,double price)throws Exception{
        require(Double.isFinite(trigger+price)&&price>0&&trigger>0&&sign*(trigger-price)>=0&&sign*(trigger-ticket.stop())>=-1e-7);
    }
    private Snapshot coverage(double trigger,double price,long filled)throws Exception{
        var stop=lookup("S");
        require(stop.status.equals("TRIGGER_PENDING")&&stop.filled==0&&stop.qty==filled&&stop.remaining==filled&&
            Math.abs(stop.trigger-trigger)<1e-7&&Math.abs(stop.price-price)<1e-7&&wire.net(ticket.symbol())==sign*filled);
        return stop;
    }
    synchronized Snapshot protect(double trigger,double price)throws Exception{
        stopTerms(trigger,price);
        require(get("intent.cancel").isEmpty()&&get("intent.X").isEmpty());
        Snapshot entry=lookup("E");
        require(entry.filled>0&&wire.net(ticket.symbol())==sign*entry.filled);
        if(get("intent.S").isEmpty()){
            once("S","create",create("S",entry.filled,price,trigger));
        }else{
            Snapshot stop=lookup("S");
            require(stop.status.equals("TRIGGER_PENDING")&&stop.filled==0&&stop.qty<=entry.filled&&
                stop.remaining==stop.qty&&sign*(trigger-stop.trigger)>=-1e-7);
            String pending=get("pending");
            if(!pending.isEmpty()){
                JSONObject last=new JSONObject(get("intent."+pending));
                require(stop.qty==last.getLong("quantity")&&Math.abs(stop.trigger-last.getDouble("trigger_price"))<1e-7&&
                    Math.abs(stop.price-last.getDouble("price"))<1e-7);
                remember("pending","");
            }
            if(stop.qty!=entry.filled||Math.abs(stop.trigger-trigger)>1e-7){
                String key="modify."+entry.filled+"."+trigger;
                JSONObject amend=new JSONObject().put("segment","CASH").put("groww_order_id",stop.id)
                    .put("order_type","SL").put("quantity",entry.filled).put("price",price).put("trigger_price",trigger);
                remember("pending",key);once(key,"modify",amend);
            }
        }
        var confirmed=coverage(trigger,price,entry.filled);
        remember("pending","");return confirmed;
    }
    synchronized String book(double limit)throws Exception{
        require(Double.isFinite(limit)&&limit>0&&get("pending").isEmpty());
        var entry=lookup("E");require(entry.terminal()&&entry.filled>0);
        var stop=lookup("S");
        if(stop.status.equals("TRIGGER_PENDING")&&get("intent.cancel").isEmpty()){
            require(stop.qty==entry.filled&&stop.remaining==entry.filled&&wire.net(ticket.symbol())==sign*entry.filled);
            once("cancel","cancel",new JSONObject().put("segment","CASH").put("groww_order_id",stop.id));
            stop=lookup("S");
        }
        require(stop.terminal()&&stop.filled<=entry.filled);
        long left=entry.filled-stop.filled;
        if(left==0){require(wire.net(ticket.symbol())==0&&get("intent.X").isEmpty());return "FLAT";}
        require(stop.status.equals("CANCELLED")&&!get("intent.cancel").isEmpty());
        if(get("intent.X").isEmpty()){
            require(wire.net(ticket.symbol())==sign*left);
            once("X","create",create("X",left,limit,0));
        }
        var exit=lookup("X");
        require(exit.qty==left&&exit.terminal()&&exit.filled==left&&wire.net(ticket.symbol())==0);
        return "FLAT";
    }
}
