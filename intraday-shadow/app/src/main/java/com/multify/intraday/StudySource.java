package com.multify.intraday;

import android.net.Network;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import java.time.*;
import java.util.*;
import org.json.*;
import static com.multify.intraday.MarketStudy.*;

/** Isolated, paced, GET-only research client. No trading locks, session mutation or order retries. */
class StudySource {
    final Collector c;
    private long last,blocked,verifiedAt=-120000,verifiedEpoch=-1;
    private Network verified;
    private final ArrayDeque<Long> calls=new ArrayDeque<>();
    StudySource(Collector c){this.c=c;}
    static final class Unavailable extends IOException {
        final String code;
        Unavailable(String code){this.code=code;}
    }
    static String query(String symbol,String day,int to)throws Exception{
        if(!SignalParser.valid(symbol))throw new Unavailable("SYMBOL");
        String value=URLEncoder.encode(symbol,"UTF-8");
        if(day==null)return "https://api.groww.in/v1/live-data/quote?exchange=NSE&segment=CASH&trading_symbol="+value;
        if(!LocalDate.parse(day).toString().equals(day)||to<1||to>LENGTH)throw new Unavailable("DATE");
        String end=String.format(Locale.ROOT,"%02d:%02d:00",(OPEN+to)/60,(OPEN+to)%60);
        return "https://api.groww.in/v1/historical/candles?exchange=NSE&segment=CASH&groww_symbol=NSE-"+value+
            "&start_time="+day+"%2009:15:00&end_time="+day+"%20"+end+"&candle_interval=1minute";
    }
    boolean ready(){return !c.busy&&c.api.sameNetwork()&&!c.api.accountKey.isEmpty()&&c.now()>=c.api.until;}
    JSONObject fetch(String symbol,String day,int to)throws Exception{
        var data=get(query(symbol,day,to),day!=null,"");
        if(day==null)DepthBook.normalize(data);
        return data;
    }
    JSONObject evidence(String owner,String path,String id,int page)throws Exception{
        if(owner.isEmpty()||!owner.equals(c.api.accountKey)||LiveFlow.inSession(c.now())||c.real.priority()||
            c.signingOut||!ready()||!c.api.valid())throw new Unavailable("PAUSED");
        if(!id.matches("[A-Za-z0-9_-]{1,80}")||page<0||page>=20)throw new Unavailable("BAD_KEY");
        String url=switch(path){
            case "details" -> "order/detail/"+id+"?segment=CASH";
            case "status" -> "order/status/reference/"+id+"?segment=CASH";
            case "fills" -> "order/trades/"+id+"?segment=CASH&page="+page+"&page_size=50";
            case "trigger" -> "order-advance/status/CASH/GTT/internal/"+id;
            case "holdings" -> "holdings/user";
            case "positions" -> "positions/user?segment=CASH";
            default -> throw new Unavailable("ROUTE");
        };
        return get("https://api.groww.in/v1/"+url,true,owner);
    }
    private JSONObject get(String uri,boolean bars,String owner)throws Exception{
        return get(uri,bars,owner,false);
    }
    // Only the idle candle reader can run with entries armed. No account or order endpoint uses it.
    JSONObject idleBars(String symbol,String day,int to)throws Exception{
        if(!c.logs.canProbe()||!Rules.day(c.now()).equals(day)||to!=minute(c.now()))throw new Unavailable("PAUSED");
        return get(query(symbol,day,to),true,"",true);
    }
    private boolean deferred(boolean bars,boolean idle){
        return idle?!c.logs.canProbe():(bars&&c.real.priority());
    }
    private JSONObject get(String uri,boolean bars,String owner,boolean idle)throws Exception{
        if(!ready())throw new Unavailable("OFFLINE");
        if(deferred(bars,idle))throw new Unavailable("LIVE_PRIORITY");
        long t=SystemClock.elapsedRealtime();
        if(t<blocked)throw new Unavailable("COOLDOWN");
        while(!calls.isEmpty()&&calls.peekFirst()<=t-60000)calls.removeFirst();
        boolean concurrent=LiveFlow.inSession(c.now())||c.real.priority()||c.watching>0;
        if(concurrent&&calls.size()>=14)throw new Unavailable("DATA_BUDGET");
        long wait=last+(concurrent?1100:350)-t;
        if(last!=0&&wait>0)Thread.sleep(wait);
        var api=c.api;long epoch=api.epoch;Network net=api.network();
        if(idle&&!c.logs.canProbe())throw new Unavailable("PAUSED");
        if(net==null||!ready())throw new Unavailable("OFFLINE");
        if(!api.currentIp()&&(verifiedEpoch!=epoch||!net.equals(verified)||t-verifiedAt>55000)){
            if(!api.researchAddress(net))throw new Unavailable("IP_UNVERIFIED");
            verified=net;verifiedEpoch=epoch;verifiedAt=t;
        }
        if(!ready()||epoch!=api.epoch||!net.equals(api.network())||deferred(bars,idle))throw new Unavailable("PAUSED");
        if(!owner.isEmpty()&&(!owner.equals(api.accountKey)||c.signingOut||LiveFlow.inSession(c.now())))throw new Unavailable("PAUSED");
        HttpsURLConnection h=(HttpsURLConnection)net.openConnection(new URL(uri));
        try{
            h.setInstanceFollowRedirects(false);h.setUseCaches(false);h.setRequestMethod("GET");
            h.setConnectTimeout(1800);h.setReadTimeout(bars?3500:1800);
            h.setRequestProperty("Accept","application/json");h.setRequestProperty("X-API-VERSION","1.0");
            h.setRequestProperty("Authorization","Bearer "+api.token());
            if(epoch!=api.epoch||!net.equals(api.network())||!ready()||deferred(bars,idle))throw new Unavailable("PAUSED");
            last=SystemClock.elapsedRealtime();calls.addLast(last);
            int status=h.getResponseCode();
            if(status!=200){
                if(status==429||status==401||status==403)blocked=SystemClock.elapsedRealtime()+60000;
                throw new Unavailable("HTTP_"+status);
            }
            JSONObject obj=new JSONObject(ReadOnly.read(h.getInputStream(),524288));
            if(epoch!=api.epoch||!net.equals(api.network())||!"SUCCESS".equalsIgnoreCase(obj.optString("status")))throw new Unavailable("RESPONSE");
            if(!owner.isEmpty()&&(!owner.equals(api.accountKey)||c.signingOut||c.real.priority()))throw new Unavailable("PAUSED");
            if(idle&&!c.logs.canProbe())throw new Unavailable("PAUSED");
            return obj.getJSONObject("payload");
        }finally{h.disconnect();}
    }
    static long time(String raw){
        String v=raw.trim().replace(' ','T');
        if(v.matches("[0-9]{10}|[0-9]{13}"))return FeedWire.millis(Long.parseLong(v));
        try{return OffsetDateTime.parse(v).toInstant().toEpochMilli();}
        catch(Exception e){return LocalDateTime.parse(v).atZone(Rules.IST).toInstant().toEpochMilli();}
    }
    static Series normalize(String day,int end,JSONObject payload)throws Exception{
        if(payload.has("interval_in_minutes")&&payload.getInt("interval_in_minutes")!=1)throw new Unavailable("INTERVAL");
        JSONArray rows=payload.getJSONArray("candles");Series s=new Series();
        long open=stamp(day,0);
        for(int i=0;i<rows.length();i++){
            JSONArray r=rows.getJSONArray(i);
            long dt=time(r.getString(0))-open;
            if(dt<0||dt%60000!=0||dt>=Math.min(end,LENGTH)*60000L)continue;
            Bar bar;
            try{
                bar=new Bar(r.getDouble(1),r.getDouble(2),r.getDouble(3),r.getDouble(4),r.isNull(5)?NA:r.getDouble(5));
            }catch(IllegalArgumentException|JSONException invalid){continue;}
            s.add((int)(dt/60000),bar);
        }
        if(s.count==0)throw new Unavailable("NO_COMPLETE_BARS");
        return s;
    }
}
