package com.multify.intraday;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.*;
import org.json.*;
import static com.multify.intraday.MarketStudy.*;

/** Separate SQLite database. No session credentials, raw responses or Groww IDs. */
final class LogBook extends SQLiteOpenHelper {
    LogBook(Context ctx){super(ctx.getApplicationContext(),"market_log31.db",null,1);setWriteAheadLoggingEnabled(true);}
    public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE event(seq INTEGER PRIMARY KEY,at INTEGER NOT NULL,kind TEXT NOT NULL,body TEXT NOT NULL)");
        db.execSQL("CREATE INDEX by_time ON event(at)");
        db.execSQL("CREATE TABLE daily(day TEXT,sym TEXT,at INTEGER,status TEXT,body TEXT,PRIMARY KEY(day,sym))");
    }
    @Override public void onOpen(SQLiteDatabase db){
        super.onOpen(db);
        if(!db.isReadOnly()){
            db.execSQL("CREATE TABLE IF NOT EXISTS probe_v1(day TEXT,sym TEXT,cut INTEGER,at INTEGER,side INTEGER,family TEXT,regime TEXT,inputs TEXT,net REAL,scored INTEGER,PRIMARY KEY(day,sym,cut))");
            db.execSQL("CREATE INDEX IF NOT EXISTS probe_due ON probe_v1(day,sym,net)");
        }
    }
    public void onUpgrade(SQLiteDatabase db,int a,int b){throw new IllegalStateException();}
    void insert(long at,String kind,JSONObject body){
        getWritableDatabase().execSQL("INSERT INTO event(at,kind,body) VALUES(?,?,?)",new Object[]{at,kind,body.toString()});
    }
    static final String TRADE="symbol product signal addEvent addAt addFillAt addDayPct addMargin addLimit addQty sentA qtyA fillA avgA stateA cancelA addFinal childGtt triggeredPrice gttQty gttState gttExpiry carried dayBase entryDay short day event sellEvent fromSell quantity tick cap margin limit lower upper start updated phase why sentE sentS sentX stateE stateS stateX qtyE qtyS qtyX priceE priceS priceX avgE avgS avgX fillE fillS fillX filled closed average fillAt entryFinal cancelRemainder covered confirmed desired target locked trailStartBps last quoteStamp verifiedAt cancelE cancelS amendAt exit exitAt flat flatAt gross risk archived entryDayPct sellVetoPct shortChecked riskPaise roomPaise receivedAt sellAt firstTrailAt stepAt stepSource amendOrigin amendSource amendStep";
    static final String SNAPSHOT="depth_fallback last_price book_time last_trade_time last_trade_quantity bid_price offer_price bid_quantity offer_quantity average_price volume day_change day_change_perc total_buy_quantity total_sell_quantity lower_circuit_limit upper_circuit_limit week_52_high week_52_low market_cap";
    static JSONObject select(JSONObject src,String fields)throws Exception{
        JSONObject out=new JSONObject();
        for(String k:fields.split(" ")){
            Object value=src.opt(k);
            if(value instanceof Number||value instanceof Boolean||value instanceof String)out.put(k,value);
        }
        return out;
    }
    static JSONObject trade(JSONObject src)throws Exception{
        JSONObject o=select(src,TRADE);
        var amendment=src.optJSONObject("amend");
        if(amendment!=null)o.put("pending_change",select(amendment,"quantity trigger_price price"));
        return o;
    }
    private static void number(JSONObject out,String key,double val)throws Exception{
        if(Double.isFinite(val))out.put(key,val);
    }
    static JSONObject snapshot(String s,JSONObject src,String origin,String event)throws Exception{
        JSONObject out=new JSONObject().put("symbol",s).put("source",origin);
        if(!event.isEmpty())out.put("event",event);
        for(String k:SNAPSHOT.split(" "))number(out,k,src.optDouble(k,NA));
        if(src.optLong("last_trade_time")>0)out.put("last_trade_time",FeedWire.millis(src.optLong("last_trade_time")));
        var ohlc=src.optJSONObject("ohlc");
        if(ohlc==null&&src.opt("ohlc") instanceof String v)try{ohlc=new JSONObject(v);}catch(Exception ignored){}
        if(ohlc!=null)for(String k:new String[]{"open","high","low","close"})number(out,"ohlc_"+k,ohlc.optDouble(k,NA));
        double bid=src.optDouble("bid_price",NA),ask=src.optDouble("offer_price",NA);
        double a=src.optDouble("bid_quantity",NA),b=src.optDouble("offer_quantity",NA);
        if(bid>0&&ask>=bid){
            number(out,"mid",(bid+ask)/2);
            number(out,"spread_bps",20000*(ask-bid)/(bid+ask));
            number(out,"microprice",frac(ask*a+bid*b,a+b));
        }
        number(out,"l1_imbalance",frac(a-b,a+b));
        a=src.optDouble("total_buy_quantity",NA);b=src.optDouble("total_sell_quantity",NA);
        number(out,"book_imbalance",frac(a-b,a+b));
        double price=src.optDouble("last_price",NA);
        for(String k:new String[]{"average_price","week_52_high","week_52_low","upper_circuit_limit","lower_circuit_limit"})
            if(price>0)number(out,"vs_"+k+"_pct",pct(price,src.optDouble(k,NA)));
        var depth=src.optJSONObject("depth");
        if(depth!=null)for(String key:new String[]{"buy","sell"}){
            var levels=depth.optJSONArray(key);if(levels==null||levels.length()==0)continue;
            double volume=0;int n=0;
            for(int i=0;i<Math.min(5,levels.length());i++){
                JSONObject l=levels.optJSONObject(i);if(l==null)continue;
                double q=l.optDouble("quantity",NA);
                if(l.optDouble("price",0)>0&&q>=0){volume+=q;n++;}
            }
            if(n>0)out.put(key+"_levels",n).put(key+"_top5",volume);
        }
        a=out.optDouble("buy_top5",NA);b=out.optDouble("sell_top5",NA);
        number(out,"depth_imbalance",frac(a-b,a+b));
        return out;
    }
    record Cache(Series data,long at,String status){}
    Cache cache(String day,String sym)throws Exception{
        Series s=new Series();
        try(Cursor cursor=getReadableDatabase().rawQuery("SELECT at,status,body FROM daily WHERE day=? AND sym=?",new String[]{day,sym})){
            if(!cursor.moveToFirst())return new Cache(s,0,"NOT_FETCHED");
            var rows=new JSONArray(cursor.getString(2));
            for(int i=0;i<rows.length();i++){
                var r=rows.getJSONArray(i);
                s.add(r.getInt(0),new Bar(r.getDouble(1),r.getDouble(2),r.getDouble(3),r.getDouble(4),r.isNull(5)?NA:r.getDouble(5)));
            }
            return new Cache(s,cursor.getLong(0),cursor.getString(1));
        }
    }
    void put(String day,String sym,long at,String status,Series s)throws Exception{
        JSONArray rows=new JSONArray();
        for(int k=0;k<LENGTH;k++)if(s.bars[k]!=null){
            var b=s.bars[k];
            rows.put(new JSONArray().put(k).put(b.o()).put(b.h()).put(b.l()).put(b.c())
                .put(Double.isFinite(b.v())?Double.valueOf(b.v()):JSONObject.NULL));
        }
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO daily(day,sym,at,status,body) VALUES(?,?,?,?,?)",new Object[]{day,sym,at,status,rows.toString()});
    }
    static String[] bounds(String day){return new String[]{""+stamp(day,-OPEN),""+stamp(day,1440-OPEN)};}
    Cursor events(String day){return getReadableDatabase().rawQuery("SELECT seq,at,kind,body FROM event WHERE at>=? AND at<? ORDER BY seq",bounds(day));}
    static List<JSONObject> signals(Journal db,String day)throws Exception{
        List<JSONObject> alerts=new ArrayList<>();
        try(Cursor r=db.getReadableDatabase().rawQuery("SELECT body FROM journal WHERE at>=? AND at<? AND kind='SIGNAL' ORDER BY at,rowid",bounds(day))){
            while(r.moveToNext())alerts.add(new JSONObject(r.getString(0)));
        }
        return alerts;
    }
    static boolean candidate(JSONObject a){
        if(!SignalParser.valid(a.optString("symbol"))||!"Observed".equals(a.optString("state")))return false;
        return switch(a.optString("type")){case "RELEASE","SHORT_OBSERVATION","BOOK_PROFIT"->true; default->false;};
    }
    static LinkedHashSet<String> universe(List<JSONObject> alerts){
        var names=new LinkedHashSet<String>();
        for(JSONObject a:alerts)if(candidate(a))names.add(a.optString("symbol"));
        Collections.addAll(names,INDEX);Collections.addAll(names,PEERS);
        return names;
    }
}
