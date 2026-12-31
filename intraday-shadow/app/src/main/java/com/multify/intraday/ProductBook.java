package com.multify.intraday;

import org.json.*;
import static com.multify.intraday.LiveFlow.need;

/** Immutable copy of the writer's expectations. A broker read worker never inspects a mutable ledger. */
record ProductBook(long cnc,long mis,String gtt,String stop,String stopRef,double stopAt,double stopLimit,boolean carried) {
    static ProductBook expected(LiveFlow delivery,LiveFlow intraday)throws Exception{
        LiveFlow d=delivery==null||delivery.flat()?null:delivery;
        LiveFlow i=intraday==null||intraday.flat()?null:intraday;
        need((d==null||d.delivery()&&d.protectedNow())&&(i==null||i.sign<0&&i.protectedNow()),
            "Existing stop still pending");
        return new ProductBook(d==null?0:d.remaining(),i==null?0:-i.remaining(),
            d==null?"":d.data.getString("gttId"),i==null?"":i.data.getString("idS"),
            i==null?"":i.ref+"S",i==null?0:i.data.getDouble("confirmed"),
            i==null?0:i.data.getDouble("priceS"),d!=null&&d.data.optBoolean("carried"));
    }
    static long held(JSONArray rows,String symbol)throws Exception{
        long units=0;boolean seen=false;
        for(int i=0;i<rows.length();i++){
            var row=rows.getJSONObject(i);
            if(!symbol.equals(StockScope.symbol(row)))continue;
            need(!seen,"Multiple Groww holding rows");seen=true;
            units=BrokerBook.integer(row,"quantity");
            if(units==0)need(row.optDouble("t1_quantity",0)==0,"Stock conflict · T+1 holding needs review");
        }
        return units;
    }
    void verify(String symbol,JSONArray positions,JSONArray holdings,JSONArray orders,JSONArray oco,JSONArray smart)throws Exception{
        StockScope.one(symbol);
        for(int i=0;i<positions.length();i++){
            var row=positions.getJSONObject(i);
            if(!symbol.equals(StockScope.symbol(row)))continue;
            need(row.getString("product").matches("MIS|CNC")||row.getDouble("quantity")==0,
                "Stock conflict · different product in Groww");
        }
        need(BrokerReads.net(positions,symbol)==mis,"Stock conflict · intraday quantity differs from app fills");
        long delivery=BrokerReads.net(positions,symbol,"CNC"),shares=held(holdings,symbol);
        need(carried?shares==cnc&&delivery==0:delivery==cnc&&(shares==0||cnc>0&&shares==cnc),
            "Stock conflict · check delivery shares or holdings in Groww");
        need(orders.length()<100&&smart.length()<50,"Incomplete broker order list");
        need(oco.length()<50,"Incomplete broker OCO list");
        for(int i=0;i<oco.length();i++)need(!symbol.equals(StockScope.symbol(oco.getJSONObject(i))),
            "Stock conflict · active OCO in Groww");
        boolean found=false;
        for(int i=0;i<orders.length();i++){
            var row=orders.getJSONObject(i);
            if(!symbol.equals(StockScope.symbol(row))||OrderReview.resolved(row))continue;
            need(!stop.isEmpty()&&"TRIGGER_PENDING".equals(row.optString("order_status")),
                "Stock conflict · "+OrderReview.reason(row));
            need(!found&&!stop.isEmpty()&&stop.equals(row.getString("groww_order_id"))&&
                 stopRef.equals(row.getString("order_reference_id"))&&"NSE".equals(row.getString("exchange"))&&
                 "MIS".equals(row.getString("product"))&&"BUY".equals(row.getString("transaction_type"))&&
                 "SL".equals(row.getString("order_type"))&&"TRIGGER_PENDING".equals(row.getString("order_status"))&&
                 BrokerBook.integer(row,"quantity")==-mis&&BrokerBook.integer(row,"filled_quantity")==0&&
                 Math.abs(row.getDouble("trigger_price")-stopAt)<1e-6&&Math.abs(row.getDouble("price")-stopLimit)<1e-6,
                 "Stock conflict · unexpected open order or changed MIS stop");
            found=true;
        }
        need(found==!stop.isEmpty(),"Missing MIS stop in order book");
        found=false;
        for(int i=0;i<smart.length();i++){
            var row=smart.getJSONObject(i);
            if(!symbol.equals(StockScope.symbol(row)))continue;
            need(!found&&!gtt.isEmpty()&&gtt.equals(row.getString("smart_order_id"))&&
                 "ACTIVE".equals(row.getString("status"))&&"CNC".equals(row.getString("product_type"))&&
                 BrokerBook.integer(row,"quantity")==cnc&&"SELL".equals(row.getJSONObject("order").getString("transaction_type")),
                 "Stock conflict · unexpected delivery trigger in Groww");
            found=true;
        }
        need(found==!gtt.isEmpty(),"Missing active delivery GTT");
    }
}
