package com.multify.intraday;

import org.json.*;
import java.time.*;
import java.math.BigDecimal;
import static com.multify.intraday.LiveFlow.need;

/** Groww GTT survives the session. DAY is the child limit's duration. A trigger is never a fill. */
final class DeliveryStop {
    private static String decimal(double v){return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();}
    static JSONObject body(LiveFlow f,boolean create)throws Exception{
        double trigger=f.data.getDouble("desired"),limit=f.protectiveLimit(trigger);
        var order=new JSONObject().put("order_type","LIMIT").put("transaction_type","SELL").put("price",decimal(limit));
        var b=new JSONObject().put("smart_order_type","GTT").put("segment","CASH").put("quantity",f.remaining())
            .put("trigger_direction","DOWN").put("trigger_price",decimal(trigger)).put("order",order);
        if(create)b.put("reference_id",f.ref+"G").put("trading_symbol",f.symbol).put("product_type","CNC")
            .put("exchange","NSE").put("duration","DAY");
        else b.put("smart_order_id",f.data.getString("gttId"));
        validateBody(b,create);return b;
    }
    static void validateBody(JSONObject b,boolean create)throws Exception{
        var child=b.getJSONObject("order");
        double t=b.getDouble("trigger_price"),p=child.getDouble("price");
        need("GTT".equals(b.getString("smart_order_type"))&&"CASH".equals(b.getString("segment"))&&
             "DOWN".equals(b.getString("trigger_direction"))&&"SELL".equals(child.getString("transaction_type"))&&
             "LIMIT".equals(child.getString("order_type"))&&p>0&&p<t&&Double.isFinite(t)&&BrokerBook.integer(b,"quantity")>0,
             "Invalid GTT sell terms");
        if(create)need("NSE".equals(b.getString("exchange"))&&"DAY".equals(b.getString("duration"))&&
            "CNC".equals(b.getString("product_type"))&&SignalParser.valid(b.getString("trading_symbol"))&&
            b.getString("reference_id").matches("M[0-9a-f]{16}G"),"Invalid GTT identity");
    }
    static long expiry(String iso)throws Exception{
        try{return OffsetDateTime.parse(iso).toInstant().toEpochMilli();}
        catch(java.time.format.DateTimeParseException e){return LocalDateTime.parse(iso).atZone(Rules.IST).toInstant().toEpochMilli();}
    }
    static boolean terms(JSONObject row,long qty,double trigger,double price)throws Exception{
        return BrokerBook.integer(row,"quantity")==qty&&Math.abs(row.getDouble("trigger_price")-trigger)<1e-6&&
               Math.abs(row.getJSONObject("order").getDouble("price")-price)<1e-6;
    }
    static void verify(LiveFlow f,JSONObject row)throws Exception{verify(f,row,f.net());}
    static void verify(LiveFlow f,JSONObject row,long units)throws Exception{
        var d=f.data;
        String id=d.getString("gttId");
        identity(f,row,id);
        if("TRIGGERED".equals(row.optString("status"))){
            GttRecovery.child(f,row,units);
            return;
        }
        active(f,row,units);
    }
    static void identity(LiveFlow f,JSONObject row,String id)throws Exception{
        need(id.equals(row.getString("smart_order_id"))&&"GTT".equals(row.getString("smart_order_type"))&&
            f.symbol.equals(row.getString("trading_symbol"))&&"CNC".equals(row.getString("product_type"))&&
            "NSE".equals(row.getString("exchange"))&&"CASH".equals(row.optString("segment","CASH"))&&
            "DAY".equals(row.getString("duration"))&&"SELL".equals(row.getJSONObject("order").getString("transaction_type"))&&
            "DOWN".equals(row.getString("trigger_direction"))&&"LIMIT".equals(row.getJSONObject("order").getString("order_type"))&&
            (row.isNull("reference_id")||(f.ref+"G").equals(row.optString("reference_id"))),"GTT identity mismatch");
    }
    private static void active(LiveFlow f,JSONObject row,long units)throws Exception{
        var d=f.data;
        need(!d.optBoolean("childGtt")&&!"TRIGGERED".equals(d.optString("gttState")),"GTT status reversed · verify Groww");
        String state=row.getString("status");
        if(!"ACTIVE".equals(state)){
            d.put("covered",0).put("confirmed",0).put("gttState",state).put("risk",true);
            f.phase("GTT inactive · verify child order and holdings");
            need(false,"GTT no longer active · verify child order in Groww");
        }
        long expires=expiry(row.getString("expire_at"));
        need(expires>Rules.time(f.port.now()).toLocalDate().plusDays(1).atStartOfDay(Rules.IST).toInstant().toEpochMilli(),
            "Delivery GTT expires soon · renew protection in Groww");
        boolean pending=d.has("gttIntent");
        boolean confirmed=terms(row,d.optLong("covered"),d.optDouble("confirmed",0),d.optDouble("priceS",0));
        if(pending){
            var intent=d.getJSONObject("gttIntent");
            need(terms(row,intent.getLong("quantity"),intent.getDouble("trigger_price"),intent.getJSONObject("order").getDouble("price")),
                confirmed?"GTT change still pending · original protection retained":"GTT terms unresolved");
        }else need(confirmed,"GTT changed outside app");
        need(units==f.remaining(),"Delivery shares differ from app fills");
        if(!pending&&d.optLong("gttExpiry")==expires)return;
        d.put("gttQty",BrokerBook.integer(row,"quantity")).put("covered",BrokerBook.integer(row,"quantity")).put("confirmed",row.getDouble("trigger_price"))
            .put("gttState","ACTIVE").put("gttExpiry",expires).put("verifiedAt",f.port.now())
            .put("priceS",row.getJSONObject("order").getDouble("price"));
        d.remove("gttIntent");d.remove("amend");
        f.phase("Groww GTT active · delivery");
        f.confirmed(f.timing(d.optInt("locked")>0?"TRAIL":"INITIAL_STOP"));
    }
    static void carry(LiveFlow f,JSONObject q,String day)throws Exception{
        var d=f.data;
        double lower=q.optDouble("lower_circuit_limit"),upper=q.optDouble("upper_circuit_limit");

        need(f.delivery()&&f.protectedNow()&&day.compareTo(f.day)>0&&lower>0&&upper>lower&&Double.isFinite(upper),
             "Check overnight GTT and delivery price bands");
        d.put("lower",lower).put("upper",upper);
        beginDay(f,q,day);
    }
    static void beginDay(LiveFlow f,JSONObject q,String day)throws Exception{
        var d=f.data;
        double close=q.optDouble("last_price")-q.optDouble("day_change");
        need(f.delivery()&&day.compareTo(f.day)>0&&Double.isFinite(close)&&close>0,"Daily reference price unavailable");
        if(!d.has("entryDay"))d.put("entryDay",f.day);
        d.put("day",day).put("carried",true);
        d.remove("dayBase");d.remove("quoteStamp");d.remove("last");
        d.put("dayBase",close);
    }
    static void protect(LiveFlow f)throws Exception{
        var d=f.data;boolean create=!d.has("gttId");
        need(!d.has("gttIntent")&&!d.has("cancelS")&&f.remaining()>0,"Check unconfirmed GTT in Groww");
        double t=d.getDouble("desired");
        need(t>=d.optDouble("confirmed",0)&&t>d.getDouble("lower")&&t<d.getDouble("upper"),"GTT outside delivery price band");
        f.own();f.checkNet(f.remaining());
        JSONObject b=body(f,create);
        d.put("gttIntent",b).put("gttAt",f.port.now()).put("amend",new JSONObject().put("quantity",f.remaining())
           .put("price",f.protectiveLimit(t)).put("trigger_price",t));
        f.phase(create?"Requesting overnight GTT":"Verifying GTT change");
        var reply=f.port.tracked(create?"gttCreate":"gttModify",b,0,f.timing(create?"INITIAL_STOP":"TRAIL"));
        String id=reply.getString("smart_order_id");
        need(id.matches("[A-Za-z0-9_-]{1,80}")&&!"null".equals(id)&&"GTT".equals(reply.getString("smart_order_type"))&&
            (create||d.getString("gttId").equals(id)),"Check GTT acknowledgement");
        d.put("gttId",id);f.save();
        verify(f,f.port.trigger(id));
    }
    static void reconcile(LiveFlow f,LiveFlow.Price q)throws Exception{
        var d=f.data;
        if(d.has("sentX")){
            var x=f.lookup("X");d.put("closed",x.filled());
            if(x.terminal()&&f.remaining()==0){f.setFlat("Delivery exit filled");return;}
            if(x.terminal()||f.port.now()-d.getLong("sentX")>4000){
                d.put("risk",true);f.phase("Incomplete CNC sale · check Groww");
            }
            return;
        }
        GttRecovery.attach(f);
        if(!d.has("gttId")){
            need(!d.has("gttIntent"),"GTT creation unconfirmed · verify Groww immediately");
            protect(f);
        }else if(!d.optBoolean("gttCancelled")){
            String id=d.getString("gttId");JSONObject state=f.port.trigger(id);
            if(d.has("cancelS")&&"CANCELLED".equals(state.optString("status"))&&id.equals(state.optString("smart_order_id"))){
                d.put("gttCancelled",true).put("covered",0).put("confirmed",0).put("gttState","CANCELLED");f.save();
            }else verify(f,state);
        }
        if(f.flat())return;
        if(q!=null)f.mark(q);
        if(f.drain!=null&&!d.optBoolean("exit"))f.drain.refresh(f);
        if(!d.optBoolean("exit")){
            if(d.getLong("covered")!=f.remaining()||d.getDouble("desired")>d.getDouble("confirmed")+f.tick*.5)protect(f);
            return;
        }
        if(!d.optBoolean("entryFinal"))return;
        // The GTT may have started its own child order. Only confirmed cancellation permits a separate exit.
        LiveFlow.Price quote=q!=null&&q.usable(f.port.now())?q:f.port.quote(f.symbol);
        need(quote.usable(f.port.now()),"Stale delivery exit quote · check Groww");
        if(!d.optBoolean("gttCancelled")){
            need(!d.has("cancelS"),"GTT cancellation unresolved · verify Groww");
            String id=d.getString("gttId");
            f.own();f.checkNet(f.remaining());d.put("cancelS",f.port.now());f.save();
            var ack=f.port.tracked("gttCancel",new JSONObject().put("segment","CASH").put("smart_order_id",id),0,f.timing("CANCEL_STOP"));
            need(id.equals(ack.getString("smart_order_id"))&&"CANCELLED".equals(ack.getString("status")),"GTT cancellation not confirmed");
            var status=f.port.trigger(id);
            need(id.equals(status.getString("smart_order_id"))&&"CANCELLED".equals(status.getString("status")),"GTT may have triggered");
            d.put("gttCancelled",true).put("gttState","CANCELLED").put("covered",0).put("confirmed",0);f.save();
        }
        f.checkNet(f.remaining());
        if(!quote.usable(f.port.now()))quote=f.port.quote(f.symbol);
        need(quote.usable(f.port.now()),"Delivery sale needs price · check Groww");
        double limit=f.bounded(quote.bid()-Math.max(f.tick,quote.bid()*.003),false);
        need(limit<=quote.bid(),"Outside delivery exit band");
        f.send("X",f.remaining(),limit,0,0);
        var x=f.lookup("X");d.put("closed",x.filled());
        if(x.terminal()&&f.remaining()==0)f.setFlat("Delivery exit filled");
        else f.phase("Delivery exit awaiting confirmation");
    }
}
