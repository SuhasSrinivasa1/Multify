package com.multify.intraday;

import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import org.json.*;
import java.util.*;

/** One replaceable analysis per IST date, separate from the live ledger. */
final class ReviewStore extends SQLiteOpenHelper {
    final SectorBook sectors;
    final SharedPreferences settings;
    ReviewStore(Context ctx){
        super(ctx.getApplicationContext(),"review35.db",null,1);setWriteAheadLoggingEnabled(true);
        sectors=new SectorBook(ctx);settings=ctx.getSharedPreferences("research_fees35",0);
    }
    public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE review(day TEXT PRIMARY KEY, summary TEXT NOT NULL, report TEXT NOT NULL)");
        db.execSQL("CREATE TABLE snapshot(day TEXT, part TEXT, body TEXT NOT NULL,PRIMARY KEY(day,part))");
    }
    public void onUpgrade(SQLiteDatabase db,int before,int after){throw new IllegalStateException();}
    void snapshot(String day,String part,JSONObject row){
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO snapshot VALUES(?,?,?)",new Object[]{day,part,row.toString()});
    }
    JSONObject snapshot(String day,String part)throws Exception{
        try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM snapshot WHERE day=? AND part=?",new String[]{day,part})){
            return c.moveToFirst()?new JSONObject(c.getString(0)):new JSONObject();
        }
    }
    String report(String day){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT report FROM review WHERE day=?",new String[]{day})){
            return c.moveToFirst()?c.getString(0):"";
        }
    }
    void save(String day,JSONObject stats,String text){
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO review VALUES(?,?,?)",new Object[]{day,stats.toString(),text});
    }
    JSONObject cumulative(String day,JSONObject stats)throws Exception{
        JSONObject totals=new JSONObject();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT summary FROM review WHERE day<? ORDER BY day",new String[]{day})){
            while(c.moveToNext())merge(totals,new JSONObject(c.getString(0)));
        }
        merge(totals,stats);return totals;
    }
    static void merge(JSONObject a,JSONObject b)throws Exception{
        for(Iterator<String> it=b.keys();it.hasNext();){
            String key=it.next();Object v=b.get(key);
            if(v instanceof JSONObject item){
                JSONObject group=a.optJSONObject(key);if(group==null){group=new JSONObject();a.put(key,group);}
                merge(group,item);
            }else if(v instanceof Number n)a.put(key,a.optDouble(key,0)+n.doubleValue());
        }
    }
    long charges(String day){return settings.getLong("charges."+day,-1);}
    void setCharges(String day,String amount)throws Exception{
        if(!java.time.LocalDate.parse(day).toString().equals(day))throw new IllegalArgumentException();
        var e=settings.edit();
        if(amount.trim().isEmpty())e.remove("charges."+day);
        else{
            if(!amount.matches("[0-9]{1,8}(\\.[0-9]{1,2})?"))throw new IllegalArgumentException();
            e.putLong("charges."+day,new java.math.BigDecimal(amount).movePointRight(2).longValueExact());
        }
        if(!e.commit())throw new java.io.IOException();
    }
}
