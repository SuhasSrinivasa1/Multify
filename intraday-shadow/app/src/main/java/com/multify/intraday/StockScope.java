package com.multify.intraday;

import java.util.*;
import org.json.*;
import static com.multify.intraday.LiveFlow.need;

/** A stock enters the live path through a fresh alert or an existing app ledger entry.
 * Broker rows can veto that stock. They never nominate a stock or grant ownership. */
final class StockScope {
    private StockScope(){}
    static Set<String> one(String symbol)throws ReadOnly.Fault{
        need(SignalParser.valid(symbol),"Missing Multify stock");
        return Collections.singleton(symbol);
    }
    static String symbol(JSONObject row)throws ReadOnly.Fault{
        Object value=row==null?null:row.opt("trading_symbol");
        need(value instanceof String&&SignalParser.valid((String)value),"Unidentified Groww stock · cannot verify this alert");
        return (String)value;
    }
    static JSONArray select(JSONArray input,Set<String> names)throws Exception{
        JSONArray result=new JSONArray();
        if(names.isEmpty())return result;
        for(int i=0;i<input.length();i++){
            JSONObject row=input.optJSONObject(i);
            if(names.contains(symbol(row)))result.put(row);
        }
        return result;
    }
    static JSONObject resolve(BrokerReads.Reader source,ReadOnly.Route route,JSONObject row)throws Exception{
        boolean regular=route==ReadOnly.Route.ORDERS;
        String field=regular?"groww_order_id":"smart_order_id",id=row.optString(field,"");
        need(id.matches("[a-zA-Z0-9_-]{1,80}")&&!"null".equalsIgnoreCase(id),"Missing Groww order ID");
        boolean oco=route==ReadOnly.Route.ACTIVE_OCO;
        var detail=source.read(regular?ReadOnly.Route.DETAIL:oco?ReadOnly.Route.OCO:ReadOnly.Route.GTT,id);
        need(id.equals(detail.optString(field))&&(regular||(oco?"OCO":"GTT").equals(detail.optString("smart_order_type"))&&
            row.optString("status").equals(detail.optString("status"))),"Order changed during lookup");
        if(!row.isNull("trading_symbol"))need(symbol(row).equals(symbol(detail)),"Order stock changed");
        symbol(detail);return detail;
    }
    /** Page before filtering so a full page of personal orders cannot conceal a conflict.
     * Deny incomplete, changing or repeating multi-page books. The normal case takes one read. */
    static JSONArray orders(BrokerReads.Reader source,ReadOnly.Route route,Set<String> names)throws Exception{
        boolean regular=route==ReadOnly.Route.ORDERS;
        need(regular||route==ReadOnly.Route.ACTIVE_OCO||route==ReadOnly.Route.ACTIVE_GTT,"Invalid stock check");
        int limit=regular?100:50;
        String rows=regular?"order_list":"orders",id=regular?"groww_order_id":"smart_order_id";
        JSONArray matches=new JSONArray();
        if(names.isEmpty())return matches;
        Set<String> seen=new HashSet<>();String first=null;
        for(int page=0;page<=500;page++){
            JSONArray list=source.read(route,page==0?null:Integer.toString(page)).getJSONArray(rows);
            need(list.length()<=limit,"Unexpected Groww page size");
            boolean single=page==0&&list.length()<limit;
            if(page==0)first=list.toString();
            for(int i=0;i<list.length();i++){
                JSONObject row=list.getJSONObject(i);
                if(row.isNull("trading_symbol")||row.optString("trading_symbol").isEmpty())row=resolve(source,route,row);
                String key=row.optString(id,"").trim();
                if(!single||!key.isEmpty())need(!key.isEmpty()&&!"null".equals(key)&&seen.add(key),"Changing or incomplete broker order list");
                if(names.contains(symbol(row))){
                    if(route==ReadOnly.Route.ACTIVE_GTT&&!key.isEmpty()&&row.optJSONObject("order")==null)
                        row=resolve(source,route,row);
                    matches.put(row);
                }
            }
            if(single)return matches;
            if(list.length()<limit){
                need(first.equals(source.read(route,null).getJSONArray(rows).toString()),"Groww orders changed during page checks");
                return matches;
            }
        }
        throw new ReadOnly.Fault("Broker order history incomplete");
    }
}
