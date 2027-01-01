package com.multify.intraday;

import java.util.*;
import org.json.*;
import android.os.SystemClock;

/** Read-only, app-owned orders. Raw account and broker identifiers never leave this method. */
final class FillReview {
    interface Read {JSONObject fetch(String owner,String path,String key,int page)throws Exception;}
    static String key(JSONObject leg,String part){return leg.optString("event")+"."+part;}
    private static void match(boolean test)throws Exception{
        if(!test)throw new StudySource.Unavailable("IDENTITY_OR_SCHEMA");
    }
    static JSONObject check(JSONObject leg,String part,Read read)throws Exception{
        String owner=leg.getString("owner"),sym=leg.getString("symbol"),day=leg.getString("day");
        boolean child=part.equals("S")&&leg.optBoolean("childGtt");
        String ref=leg.getString("ref")+(child?"G":part),id=leg.optString("id"+part);
        String side=leg.optBoolean("short")== (part.equals("E")||part.equals("A"))?"SELL":"BUY";
        if(id.isEmpty()){
            var status=read.fetch(owner,"status",ref,0);
            match(ref.equals(status.getString("order_reference_id")));
            id=status.getString("groww_order_id");
        }
        var detail=read.fetch(owner,"details",id,0);
        match(id.equals(detail.getString("groww_order_id"))&&(ref.equals(detail.optString("order_reference_id"))||
            child&&leg.optBoolean("linkedGttChild")&&detail.isNull("order_reference_id"))&&
            sym.equals(detail.getString("trading_symbol"))&&"NSE".equals(detail.getString("exchange"))&&
            "CASH".equals(detail.getString("segment"))&&leg.optString("product","MIS").equals(detail.getString("product"))&&
            side.equals(detail.getString("transaction_type"))&&
            (part.equals("S")&&!child?"SL":"LIMIT").equals(detail.getString("order_type")));
        long expected=BrokerBook.integer(detail,"filled_quantity"),ordered=BrokerBook.integer(detail,"quantity");
        String state=detail.getString("order_status");
        match(ordered>0&&expected>=0&&expected<=ordered&&ordered<=Integer.MAX_VALUE&&state.matches("[A-Z_]{1,35}"));
        double average=expected>0?detail.getDouble("average_fill_price"):0;
        match(Double.isFinite(average)&&average>=0);
        Set<String> seen=new HashSet<>();long qty=0,first=Long.MAX_VALUE,last=0;
        double amount=0;
        if(expected>0)for(int page=0;page<20;page++){
            JSONArray pageRows=read.fetch(owner,"fills",id,page).getJSONArray("trade_list");
            match(pageRows.length()<=50);
            for(int j=0;j<pageRows.length();j++){
                var fill=pageRows.getJSONObject(j);
                String trade=fill.getString("groww_trade_id");
                match(!trade.isEmpty()&&seen.add(trade)&&id.equals(fill.getString("groww_order_id"))&&
                    sym.equals(fill.getString("trading_symbol"))&&"NSE".equals(fill.getString("exchange"))&&
                    "CASH".equals(fill.getString("segment"))&&leg.optString("product","MIS").equals(fill.getString("product"))&&
                    side.equals(fill.getString("transaction_type"))&&"COMPLETED".equals(fill.getString("trade_status")));
                long at=StudySource.time(fill.getString("trade_date_time"));
                long n=BrokerBook.integer(fill,"quantity");double p=fill.getDouble("price");
                match(n>0&&n<=ordered&&Double.isFinite(p)&&p>0&&day.equals(Rules.day(at)));
                qty+=n;amount+=p*n;first=Math.min(first,at);last=Math.max(last,at);
            }
            if(pageRows.length()<50||qty>=expected)break;
        }
        double vwap=qty==0?0:amount/qty;
        String old=leg.optString("state"+part);
        boolean consistent=state.equals(old)||"CNC".equals(leg.optString("product"))&&
            OrderReview.filledStatus(old)&&OrderReview.filledStatus(state)&&expected==ordered;
        boolean equal=ordered==leg.optLong("qty"+part)&&consistent&&
            expected==leg.optLong("fill"+part)&&qty==expected&&Math.abs(vwap-average)<=.0051&&
            Math.abs(vwap-leg.optDouble("avg"+part,0))<=.0051;
        if(OrderReview.filledStatus(state)&&expected!=ordered)equal=false;
        if("DELIVERY_AWAITED".equals(state)&&!OrderReview.confirmedDelivery(detail))equal=false;
        if(("REJECTED".equals(state)||"FAILED".equals(state))&&expected>0)equal=false;
        var evidence=new JSONObject().put("status",!GrowwOrders.terminal(state)?"OPEN":equal?"MATCH":"MISMATCH")
            .put("broker_status",state).put("order_qty",ordered).put("broker_filled",expected)
            .put("trade_qty",qty).put("broker_avg",average).put("trade_avg",vwap).put("fills",seen.size());
        if(qty>0)evidence.put("first_ms",first).put("last_ms",last);
        return evidence;
    }
    static JSONObject verify(Collector c,String day,List<JSONObject> legs,JSONObject cache,Read read)throws Exception{
        String owner=c.api.accountKey;
        if(owner.isEmpty()||!Rules.day(c.now()).equals(day)||c.now()<MarketStudy.stamp(day,MarketStudy.LENGTH+2)
            ||c.real.priority()||c.signingOut||!c.logs.source.ready())return cache;
        long expires=SystemClock.elapsedRealtime()+55000;
        boolean halt=false;
        Set<String> names=new TreeSet<>();
        for(var leg:legs){
            if(!day.equals(leg.optString("day"))||!owner.equals(leg.optString("owner")))continue;
            names.add(leg.getString("symbol"));
            if("CNC".equals(leg.optString("product"))&&!leg.optBoolean("flat")&&leg.has("gttId")){
                String k=key(leg,"G");
                try{
                    JSONObject row=read.fetch(owner,"trigger",leg.getString("gttId"),0);
                    match(leg.getString("gttId").equals(row.getString("smart_order_id"))&&
                        leg.getString("symbol").equals(row.getString("trading_symbol"))&&
                        "CNC".equals(row.getString("product_type"))&&"GTT".equals(row.getString("smart_order_type"))&&
                        "DOWN".equals(row.getString("trigger_direction"))&&"NSE".equals(row.getString("exchange"))&&
                        "SELL".equals(row.getJSONObject("order").getString("transaction_type")));
                    boolean active="ACTIVE".equals(row.getString("status"))&&DeliveryStop.terms(row,leg.getLong("covered"),
                        leg.getDouble("confirmed"),leg.getDouble("priceS"))&&DeliveryStop.expiry(row.getString("expire_at"))>c.now();
                    cache.put(k,new JSONObject().put("status",active?"MATCH":"MISMATCH").put("broker_status",active?"ACTIVE":"REVIEW")
                        .put("order_qty",BrokerBook.integer(row,"quantity")).put("checked_ms",c.now()).put("revision",leg.optLong("updated")));
                }catch(Exception ex){cache.remove(k);}
            }
            for(String part:new String[]{"E","A","S","X"}){
                if(!leg.has("sent"+part)||leg.optBoolean("carried")&&part.equals("E"))continue;
                String key=key(leg,part);
                var old=cache.optJSONObject(key);
                if(old!=null&&"MATCH".equals(old.optString("status"))&&old.optLong("revision")==leg.optLong("updated"))continue;
                if(halt||c.real.priority()||SystemClock.elapsedRealtime()>expires)break;
                JSONObject evidence;
                try{evidence=check(leg,part,read);}
                catch(Exception e){
                    String why=e instanceof StudySource.Unavailable f?f.code:"UNAVAILABLE";
                    halt=MarketLogs.stopRead(why);
                    evidence=new JSONObject().put("status","UNVERIFIED").put("why",why);
                    if(old!=null&&"MISMATCH".equals(old.optString("status")))continue;
                }
                cache.put(key,evidence.put("checked_ms",c.now()).put("revision",leg.optLong("updated")));
            }
        }
        if(!names.isEmpty()&&!halt&&!c.real.priority()&&SystemClock.elapsedRealtime()<=expires){
            try{
                JSONArray positions=read.fetch(owner,"positions","MIS",0).getJSONArray("positions");
                for(String sym:names){
                    long net=BrokerReads.net(positions,sym);
                    boolean delivery=false,carried=false;
                    for(var leg:legs)if(sym.equals(leg.optString("symbol"))&&"CNC".equals(leg.optString("product"))&&
                        day.equals(leg.optString("day"))&&owner.equals(leg.optString("owner"))){
                        delivery=true;carried|=leg.optBoolean("carried");
                    }
                    if(delivery){
                        long units=carried?ProductBook.held(read.fetch(owner,"holdings","CNC",0).getJSONArray("holdings"),sym):
                            BrokerReads.net(positions,sym,"CNC");
                        cache.put("position."+sym+"/CNC",new JSONObject().put("net",units).put("at",c.now()));
                    }
                    cache.put("position."+sym,new JSONObject().put("net",net).put("at",c.now()));
                }
            }catch(Exception ignored){/* Missing position evidence stays unverified. */}
        }
        return cache;
    }
}
