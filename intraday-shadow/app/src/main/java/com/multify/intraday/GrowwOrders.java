package com.multify.intraday;

import android.net.Network;
import android.os.SystemClock;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** One authenticated production transport. The account and the Android network are pinned
 * for each authorization. The only other calls in the application remain read-only. */
final class GrowwOrders implements LiveFlow.Market {
    private final ReadOnly api;
    final String account;
    final long epoch;
    private final BooleanSupplier entryAllowed;
    private final Network network;
    private long nextWrite;
    GrowwOrders(ReadOnly api,BooleanSupplier entryAllowed)throws Exception{
        this.api=api;account=api.accountKey;epoch=api.epoch;network=api.network();this.entryAllowed=entryAllowed;
        if(account.isEmpty()||network==null||!api.sameNetwork())throw new ReadOnly.Fault("Verify Groww account and network");
    }
    public long now(){return System.currentTimeMillis();}
    public String owner(){return account;}
    public void checkpoint(String encoded){if(api.logs!=null)api.logs.checkpoint(encoded);}
    public boolean same(){
        return api.epoch==epoch&&api.sameNetwork()&&account.equals(api.accountKey)&&network.equals(api.network());
    }
    void check()throws Exception{
        if(!same())throw new ReadOnly.Fault("Groww session or account changed");
        if(!api.currentIp())api.recheckAddress();
        if(!same()||!api.currentIp())throw new ReadOnly.Fault("Verify registered network");
    }
    private JSONObject read(ReadOnly.Route route,String sym)throws Exception{
        check();JSONObject p=api.request(route,api.token(),sym,null);
        if(!same())throw new ReadOnly.Fault("Session changed during read");return p;
    }
    public JSONObject detail(String reference,String id)throws Exception{
        if(id.isEmpty()){
            var status=read(ReadOnly.Route.REFERENCE,reference);
            if(!reference.equals(status.getString("order_reference_id")))throw new IOException();
            id=status.getString("groww_order_id");
        }
        var detail=read(ReadOnly.Route.DETAIL,id);
        if(!id.equals(detail.getString("groww_order_id")))throw new IOException();
        return detail;
    }
    public long net(String symbol)throws Exception{
        JSONArray rows=read(ReadOnly.Route.POSITIONS,null).getJSONArray("positions");
        long units=0;boolean seen=false;
        for(int i=0;i<rows.length();i++){
            var row=rows.getJSONObject(i);
            if(!symbol.equals(row.getString("trading_symbol"))||!"MIS".equals(row.getString("product")))continue;
            double n=row.getDouble("quantity");
            if(seen||!"NSE".equals(row.getString("exchange"))||!Double.isFinite(n)||Math.rint(n)!=n||Math.abs(n)>Integer.MAX_VALUE)
                throw new ReadOnly.Fault("Verify broker position in Groww");
            seen=true;units=(long)n;
        }
        return units;
    }
    static boolean terminal(String status){
        return "EXECUTED".equals(status)||"COMPLETED".equals(status)||"REJECTED".equals(status)||
            "FAILED".equals(status)||"CANCELLED".equals(status);
    }
    void inventory(String sym)throws Exception{
        JSONArray orders=read(ReadOnly.Route.ORDERS,null).getJSONArray("order_list");
        JSONArray oco=read(ReadOnly.Route.ACTIVE_OCO,null).getJSONArray("orders");
        if(orders.length()>=100||oco.length()>=50)throw new ReadOnly.Fault("Incomplete broker order list");
        for(int i=0;i<orders.length();i++){
            JSONObject row=orders.getJSONObject(i);
            if((sym==null||sym.equals(row.getString("trading_symbol")))&&!terminal(row.getString("order_status")))
                throw new ReadOnly.Fault("An existing broker order needs review");
        }
        for(int i=0;i<oco.length();i++)if(sym==null||sym.equals(oco.getJSONObject(i).getString("trading_symbol")))
            throw new ReadOnly.Fault("An existing OCO order needs review");
        if(sym!=null&&net(sym)!=0)throw new ReadOnly.Fault("Existing MIS shares in Groww");
    }
    public LiveFlow.Price quote(String symbol)throws Exception{
        var q=read(ReadOnly.Route.QUOTE,symbol);
        return new LiveFlow.Price(q.getDouble("bid_price"),q.getDouble("offer_price"),
            FeedWire.millis(q.getLong("last_trade_time")),q.getLong("bid_quantity"),q.getLong("offer_quantity"),
            q.getDouble("lower_circuit_limit"),q.getDouble("upper_circuit_limit"));
    }
    public LiveFlow.Plan plan(String sym,boolean shortSide,double cap,double low,double high,long until)throws Exception{
        check();api.master();var ins=api.symbols.get(sym);
        if(ins==null||!ins.intraday()||ins.lot()!=1)throw new ReadOnly.Fault("Groww MIS unavailable for this stock");
        inventory(sym);api.margin(api.token());
        var q=quote(sym);
        return LiveFlow.plan(sym,shortSide,cap,low,high,until,ins.tick(),ins.limit(),q,api.clearCash,api.funds,
            (price,units)->api.required(api.token(),sym,price,units,shortSide),this::now);
    }
    public JSONObject post(String operation,JSONObject body,long deadline)throws Exception{
        String path=switch(operation){
            case "create"->"order/create";
            case "modify"->"order/modify";
            case "cancel"->"order/cancel";
            default->throw new IOException();
        };
        if(!"CASH".equals(body.getString("segment")))throw new IOException();
        if(operation.equals("create")){
            if(!"NSE".equals(body.getString("exchange"))||!"MIS".equals(body.getString("product"))||
                !"DAY".equals(body.getString("validity"))||!SignalParser.valid(body.getString("trading_symbol"))||
                !body.getString("order_reference_id").matches("M[0-9a-f]{16}[ESX]")||
                !body.getString("transaction_type").matches("BUY|SELL"))throw new IOException();
        }else if(!body.getString("groww_order_id").matches("[A-Za-z0-9_-]{1,80}"))throw new IOException();
        if(!operation.equals("cancel")){
            if(!body.getString("order_type").matches("LIMIT|SL")||!(body.getDouble("price")>0)||body.getLong("quantity")<=0)
                throw new IOException();
        }
        long wait=nextWrite-SystemClock.elapsedRealtime();if(wait>0)Thread.sleep(wait);
        check();
        if(now()<api.until)throw new ReadOnly.Fault("Broker rate limit · check orders in Groww");
        String bearer=api.token();
        byte[] raw=body.toString().getBytes(StandardCharsets.UTF_8);
        long began=SystemClock.elapsedRealtime();int httpStatus=-1;
        var c=(HttpsURLConnection)network.openConnection(new URL("https://api.groww.in/v1/"+path));
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setConnectTimeout(2500);c.setReadTimeout(3000);c.setRequestMethod("POST");c.setDoOutput(true);
            c.setFixedLengthStreamingMode(raw.length);
            c.setRequestProperty("Authorization","Bearer "+bearer);c.setRequestProperty("X-API-VERSION","1.0");
            c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Accept","application/json");
            if(!same()||!api.currentIp()||!LiveFlow.inSession(now()))throw new IOException();
            if(deadline>0&&(!entryAllowed.getAsBoolean()||now()>deadline||!Rules.start(now())))
                throw new LiveFlow.NotSent();
            nextWrite=SystemClock.elapsedRealtime()+255;
            try(OutputStream out=c.getOutputStream()){
                if(!same()||!api.currentIp()||!LiveFlow.inSession(now()))throw new IOException();
                if(deadline>0&&(!entryAllowed.getAsBoolean()||now()>deadline||!Rules.start(now())))
                    throw new LiveFlow.NotSent();
                out.write(raw);
            }
            int code=c.getResponseCode();httpStatus=code;
            if(code==429)api.backoff(c.getHeaderField("Retry-After"));
            if(code<200||code>=300)throw new ReadOnly.Fault(ReadOnly.status(code));
            var response=new JSONObject(ReadOnly.read(c.getInputStream(),131072));
            if(!"SUCCESS".equalsIgnoreCase(response.optString("status")))throw new ReadOnly.Fault("Broker response requires verification");
            return response.getJSONObject("payload");
        }finally{
            c.disconnect();
            if(api.logs!=null)try{api.logs.http("ORDER_"+operation,httpStatus,SystemClock.elapsedRealtime()-began);}
                catch(RuntimeException ignored){}
        }
    }
}
