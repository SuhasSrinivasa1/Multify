package com.multify.intraday;

import java.util.*;
import org.json.*;
import static com.multify.intraday.LiveFlow.need;

/** Read-only recovery. Neither a symbol nor the number of shares proves ownership. */
final class GttRecovery {
    static JSONObject find(BrokerReads.Reader reader,String ref,String symbol,long sent)throws Exception{
        need(ref.matches("M[0-9a-f]{16}G")&&sent>0,"Invalid saved GTT reference");
        String day=Rules.day(sent);
        Set<String> seen=new HashSet<>();JSONObject candidate=null;
        for(int page=0;page<=500;page++){
            var rows=reader.read(ReadOnly.Route.GTT_HISTORY,day+"/"+page).getJSONArray("orders");
            need(rows.length()<=50,"Invalid GTT history");
            for(int i=0;i<rows.length();i++){
                var row=rows.getJSONObject(i);
                String id=row.getString("smart_order_id");
                need(id.matches("[A-Za-z0-9_-]{1,80}")&&!"null".equalsIgnoreCase(id)&&seen.add(id),"Changing GTT history");
                if(!row.isNull("trading_symbol")&&!symbol.equals(row.optString("trading_symbol")))continue;
                if(!row.isNull("reference_id")&&!ref.equals(row.optString("reference_id")))continue;
                var status=reader.read(ReadOnly.Route.GTT,id);
                need(id.equals(status.getString("smart_order_id")),"GTT detail changed");
                if(!ref.equals(status.optString("reference_id",row.optString("reference_id"))))continue;
                need(candidate==null&&symbol.equals(status.getString("trading_symbol")),"Ambiguous GTT reference");
                candidate=status;
            }
            if(rows.length()<50)return candidate;
        }
        throw new ReadOnly.Fault("Incomplete GTT history");
    }
    static void attach(LiveFlow f)throws Exception{
        var d=f.data;
        if(d.has("gttId")||!d.has("gttIntent"))return;
        var intent=d.getJSONObject("gttIntent");
        String reference=f.ref+"G";
        need(reference.equals(intent.getString("reference_id"))&&f.symbol.equals(intent.getString("trading_symbol")),
            "GTT creation identity missing");
        var row=f.port.recoverTrigger(reference,f.symbol,d.getLong("gttAt"));
        need(row!=null,"GTT creation unconfirmed · verify Groww immediately");
        String id=row.getString("smart_order_id");
        need(id.matches("[A-Za-z0-9_-]{1,80}")&&!"null".equalsIgnoreCase(id),"Invalid GTT reference match");
        DeliveryStop.identity(f,row,id);
        need(DeliveryStop.terms(row,intent.getLong("quantity"),intent.getDouble("trigger_price"),
            intent.getJSONObject("order").getDouble("price")),"Recovered GTT terms differ");
        d.put("gttId",id);f.phase("Recovered Groww GTT · verifying coverage");
    }
    /** A triggered GTT produces a limit SELL, not a regular MIS stop. An unresolved
     * child is never grounds for an independent sale, including after a restart. */
    static void child(LiveFlow f,JSONObject row,long net)throws Exception{
        var d=f.data;
        d.put("gttState","TRIGGERED").put("covered",0).put("risk",true);
        f.phase("GTT triggered · checking delivery sell fills");
        var intent=d.optJSONObject("gttIntent");
        boolean known=DeliveryStop.terms(row,d.optLong("gttQty",d.optLong("qtyS")),d.optDouble("triggeredPrice",d.optDouble("confirmed",0)),d.optDouble("priceS",0));
        if(intent!=null)known|=DeliveryStop.terms(row,intent.getLong("quantity"),intent.getDouble("trigger_price"),intent.getJSONObject("order").getDouble("price"));
        need(known,"Triggered GTT terms differ · verify Groww");
        String reference=f.ref+"G",old=d.optString("idS","");
        String linked=row.getJSONObject("order").optString("groww_order_id","");
        if(!linked.isEmpty())need(linked.matches("[A-Za-z0-9_-]{1,80}")&&!"null".equalsIgnoreCase(linked)&&
            (old.isEmpty()||old.equals(linked)),"GTT sell ID changed");
        JSONObject sale;
        try{sale=f.port.detail(reference,old.isEmpty()?linked:old);}
        catch(Exception unresolved){throw new ReadOnly.Fault("GTT sell unconfirmed · verify fills in Groww");}
        String id=LiveFlow.id(sale);
        need((old.isEmpty()||old.equals(id))&&(linked.isEmpty()||linked.equals(id))&&
            (reference.equals(sale.optString("order_reference_id"))||
                id.equals(linked)&&sale.isNull("order_reference_id"))&&
            f.symbol.equals(sale.getString("trading_symbol"))&&"SELL".equals(sale.getString("transaction_type"))&&
            "NSE".equals(sale.getString("exchange"))&&"CASH".equals(sale.getString("segment"))&&
            "CNC".equals(sale.getString("product"))&&"LIMIT".equals(sale.getString("order_type")),
            "Unknown GTT sell · verify Groww");
        long qty=BrokerBook.integer(sale,"quantity"),filled=BrokerBook.integer(sale,"filled_quantity"),
            left=BrokerBook.integer(sale,"remaining_quantity");
        double avg=filled==0?0:sale.getDouble("average_fill_price"),limit=row.getJSONObject("order").getDouble("price");
        String state=sale.getString("order_status");
        need(qty==BrokerBook.integer(row,"quantity")&&qty>0&&qty<=d.getLong("filled")&&
            Math.abs(limit-sale.getDouble("price"))<1e-6&&filled<=qty&&filled>=d.optLong("fillS")&&left<=qty-filled&&
            (filled==0||Double.isFinite(avg)&&avg>0&&avg+1e-6>=limit)&&
            (!OrderReview.filledStatus(state)||filled==qty&&left==0)&&
            (!state.matches("FAILED|REJECTED")||filled==0),"Invalid GTT sell fills");
        d.put("childGtt",true).put("linkedGttChild",id.equals(linked)).put("idS",id).put("qtyS",qty).put("stateS",state).put("sentS",d.optLong("gttAt"))
            .put("fillS",filled).put("avgS",avg).put("priceS",limit).put("closed",filled).put("confirmed",0);
        d.put("gttQty",qty).put("triggeredPrice",row.getDouble("trigger_price"));
        d.remove("amend");d.remove("gttIntent");
        f.phase("GTT sell · "+filled+" of "+qty+" filled · "+state);
        need(d.optBoolean("entryFinal")&&OrderReview.filledStatus(state)&&net==0&&f.remaining()==0&&OrderReview.confirmedDelivery(sale),
             "Delivery sell unresolved · check remaining shares in Groww");
        f.setFlat("Groww GTT sell filled · flat");d.remove("risk");f.save();
    }
}
