package com.multify.intraday;
import java.util.*;
import org.json.*;

/** Only compares broker snapshots. It cannot claim, cancel or protect another application's position. */
final class BrokerMonitor {
    record Check(int open,int missing,int partial,int dangling){
        boolean alert(){return missing>0||partial>0||dangling>0;}
        String label(){
            if(missing>0)return "Groww · "+missing+" positions without a matching pending stop. Check Groww.";
            if(dangling>0)return "Groww · Check unmatched pending stops.";
            if(partial>0)return "Groww · Partial fill. Review orders and stops.";
            return open>0?"Groww · "+open+" open MIS · Check stops in Groww.":"";
        }
    }
    static Check review(JSONArray positions,JSONArray orders)throws Exception{
        if(orders.length()>=100)throw new ReadOnly.Fault("Incomplete Groww order list");
        Map<String,Long> net=new HashMap<>(),stops=new HashMap<>();
        Set<String> ids=new HashSet<>();int partial=0,dangling=0,missing=0;
        for(int i=0;i<positions.length();i++){
            JSONObject p=positions.getJSONObject(i);
            if(!"MIS".equals(p.getString("product")))continue;
            double n=p.getDouble("quantity");if(n==0)continue;
            String s=p.getString("trading_symbol");
            if(!SignalParser.valid(s)||!Double.isFinite(n)||Math.abs(n)>Integer.MAX_VALUE||n!=Math.rint(n)||
                net.put(p.getString("exchange")+"/"+s,(long)n)!=null)throw new ReadOnly.Fault("Ambiguous Groww position");
        }
        for(int i=0;i<orders.length();i++){
            JSONObject p=orders.getJSONObject(i);
            if(!"MIS".equals(p.getString("product")))continue;
            String id=p.getString("groww_order_id");
            if(id.isEmpty()||"null".equalsIgnoreCase(id)||!ids.add(id))throw new ReadOnly.Fault("Check Groww order IDs");
            long qty=BrokerBook.integer(p,"quantity"),filled=BrokerBook.integer(p,"filled_quantity");
            if(qty<=0||filled>qty)throw new ReadOnly.Fault("Check Groww fills");
            if(filled>0&&filled<qty&&p.optLong("remaining_quantity",qty-filled)>0)partial++;
            if(!"TRIGGER_PENDING".equals(p.getString("order_status")))continue;
            if(!"SL".equals(p.optString("order_type"))&&!"SL_M".equals(p.optString("order_type")))continue;
            String key=p.getString("exchange")+"/"+p.getString("trading_symbol");
            long side=net.getOrDefault(key,0L);
            if(side==0||!"CASH".equals(p.optString("segment"))||
                !(side>0?"SELL":"BUY").equals(p.optString("transaction_type"))||filled!=0||
                BrokerBook.integer(p,"remaining_quantity")!=qty||!(p.optDouble("trigger_price",0)>0)){
                dangling++;continue;
            }
            stops.put(key,stops.getOrDefault(key,0L)+qty);
        }
        for(var p:net.entrySet())if(stops.getOrDefault(p.getKey(),0L)!=Math.abs(p.getValue()))missing++;
        return new Check(net.size(),missing,partial,dangling);
    }
    private BrokerMonitor(){}
}
