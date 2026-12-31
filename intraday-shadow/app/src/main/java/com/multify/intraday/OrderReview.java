package com.multify.intraday;

import java.util.*;
import org.json.*;

/** Account history is broader than app trades. Keep only the fields needed to explain a block. */
final class OrderReview {
    static boolean filledStatus(String status){
        return "EXECUTED".equals(status)||"COMPLETED".equals(status)||"DELIVERY_AWAITED".equals(status);
    }
    static boolean terminal(String status){
        return filledStatus(status)||"REJECTED".equals(status)||"FAILED".equals(status)||"CANCELLED".equals(status);
    }
    static boolean confirmedDelivery(JSONObject row){
        try{
            long qty=BrokerBook.integer(row,"quantity");
            return "CNC".equals(row.optString("product"))&&"CASH".equals(row.optString("segment"))&&
                SignalParser.valid(row.optString("trading_symbol"))&&row.optString("transaction_type").matches("BUY|SELL")&&
                qty>0&&BrokerBook.integer(row,"filled_quantity")==qty&&BrokerBook.integer(row,"remaining_quantity")==0;
        }catch(Exception e){return false;}
    }
    static boolean resolved(JSONObject row){
        String status=row.optString("order_status","");
        if("DELIVERY_AWAITED".equals(status))return confirmedDelivery(row);
        if(!terminal(status))return false;
        try{
            if(filledStatus(status)){
                long qty=BrokerBook.integer(row,"quantity");
                return qty>0&&BrokerBook.integer(row,"filled_quantity")==qty&&BrokerBook.integer(row,"remaining_quantity")==0;
            }
            long qty=BrokerBook.integer(row,"quantity"),filled=BrokerBook.integer(row,"filled_quantity");
            return qty>0&&filled<=qty&&("CANCELLED".equals(status)||filled==0);
        }catch(Exception e){return false;}
    }
    private static String units(JSONObject row,String field){
        try{return Long.toString(BrokerBook.integer(row,field));}catch(Exception e){return "?";}
    }
    static String symbol(JSONObject row){
        String sym=row.optString("trading_symbol","");
        return SignalParser.valid(sym)?sym:"Unidentified stock";
    }
    static String reason(JSONObject row){
        String status=row.optString("order_status","");
        if(!terminal(status)&&!status.matches("NEW|OPEN|ACKED|APPROVED|PENDING|TRIGGER_PENDING|CANCELLATION_REQUESTED|MODIFICATION_REQUESTED|PARTIALLY_FILLED|PARKED|DISPATCHED"))status="UNKNOWN";
        String product=row.optString("product","");
        String side=row.optString("transaction_type","");
        String label=symbol(row)+(product.matches("CNC|MIS|MTF")?" "+product:"")+
            (side.matches("BUY|SELL")?" "+side:"");
        return label+" · "+status+" · filled "+units(row,"filled_quantity")+"/"+units(row,"quantity")+
            " · remaining "+units(row,"remaining_quantity")+
            (terminal(status)?" · inconsistent or missing details":"");
    }
    record Report(int orders,int delivery,int activeOco,List<String> blocked){
        boolean clear(){return blocked.isEmpty();}
        String summary(){
            return "Multify cash orders "+orders+" · filled awaiting delivery "+delivery+
                " · active OCO "+activeOco+" · review "+blocked.size();
        }
        String warning(){
            return clear()?"":blocked.get(0)+(blocked.size()>1?" · and "+(blocked.size()-1)+" more":"");
        }
        void requireClear()throws ReadOnly.Fault{
            if(!clear())throw new ReadOnly.Fault("Review Groww orders · "+warning());
        }
        void log(MarketLogs logs){
            if(logs==null)return;
            logs.status("ORDER_CHECK",summary());
            for(String item:blocked)logs.status("ORDER_BLOCK",item);
        }
        String display(){
            if(clear())return summary()+"\n\nNo blocking cash orders found. Real trading still requires the other activation checks.";
            return summary()+"\n\n"+String.join("\n\n",blocked)+"\n\nCheck these orders in Groww. Keep protective orders in place.";
        }
    }
    static Report inspect(JSONArray orders,JSONArray oco,String sym)throws Exception{
        LiveFlow.need(orders.length()<100&&oco.length()<50,"Incomplete broker order list");
        var blocked=new ArrayList<String>();int delivery=0,checked=0,active=0;
        for(int i=0;i<orders.length();i++){
            JSONObject row=orders.optJSONObject(i);
            if(row==null){blocked.add("Unreadable cash order");continue;}
            if(sym!=null&&!sym.equals(row.optString("trading_symbol"))&&SignalParser.valid(row.optString("trading_symbol")))continue;
            checked++;
            if(!resolved(row))blocked.add(reason(row));
            else if("DELIVERY_AWAITED".equals(row.optString("order_status")))delivery++;
        }
        for(int i=0;i<oco.length();i++){
            var row=oco.optJSONObject(i);
            if(row==null){blocked.add("Unidentified active OCO");continue;}
            if(sym==null||sym.equals(row.optString("trading_symbol"))||!SignalParser.valid(row.optString("trading_symbol")))
                {active++;blocked.add(symbol(row)+" · active OCO");}
        }
        return new Report(checked,delivery,active,Collections.unmodifiableList(blocked));
    }
    static Report read(BrokerReads.Reader source,String sym,MarketLogs logs)throws Exception{
        Set<String> names=StockScope.one(sym);
        var orders=BrokerReads.submit(BrokerReads.ACCOUNT,()->StockScope.orders(source,ReadOnly.Route.ORDERS,names));
        var oco=BrokerReads.submit(BrokerReads.ACCOUNT,()->StockScope.orders(source,ReadOnly.Route.ACTIVE_OCO,names));
        Report report=inspect(BrokerReads.get(orders),BrokerReads.get(oco),sym);
        report.log(logs);return report;
    }
    static final String NONE="No Multify equity releases today. Personal orders in other stocks do not block activation.";
    static String review(BrokerReads.Reader source,Set<String> names,MarketLogs logs)throws Exception{
        if(names.isEmpty()){
            if(logs!=null)logs.status("ORDER_CHECK",NONE);
            return NONE;
        }
        var inventory=BrokerReads.inventory(source,names);
        var positions=StockScope.select(source.read(ReadOnly.Route.POSITIONS,null).getJSONArray("positions"),names);
        List<String> conflicts=new ArrayList<>();
        ProductBook flat=ProductBook.expected(null,null);
        for(String name:names){
            try{inventory.verify(name,positions,flat);}
            catch(ReadOnly.Fault ex){
                if(!ex.label.startsWith("Stock conflict ·"))throw ex;
                conflicts.add(name+" · "+ex.label);
            }
        }
        String summary="Multify stocks today "+names.size()+" · conflicts "+conflicts.size();
        if(logs!=null){
            logs.status("ORDER_CHECK",summary);
            for(String item:conflicts)logs.status("ORDER_BLOCK",item);
        }
        return summary+(conflicts.isEmpty()?"\n\nNo conflicts found for today’s releases.":
            "\n\n"+String.join("\n\n",conflicts)+"\n\nOnly the affected stock is skipped. Keep protective orders in place.")+
            "\n\nThe app checks each stock again before entry.";
    }
    /** Explicit troubleshooting action. No order writer, live authorization or automatic retry. */
    static String preview(ReadOnly api,Set<String> names)throws Exception{
        if(names.isEmpty())return review(null,names,api.logs);
        var network=api.network();long epoch=api.epoch;
        String owner=api.accountKey;
        LiveFlow.need(network!=null&&api.sameNetwork()&&!owner.isEmpty(),"Connect Groww on the verified network");
        if(!api.currentIp())api.recheckAddress();
        LiveFlow.need(network.equals(api.network())&&epoch==api.epoch&&owner.equals(api.accountKey)&&api.currentIp(),
            "Groww session changed · check connection");
        String report=review((route,key)->api.request(route,api.token(),key,null,network,epoch,false),names,api.logs);
        LiveFlow.need(network.equals(api.network())&&epoch==api.epoch&&owner.equals(api.accountKey)&&api.sameNetwork(),
            "Groww session changed · check connection");
        return report;
    }
}
