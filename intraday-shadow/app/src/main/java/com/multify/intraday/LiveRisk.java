package com.multify.intraday;

import android.content.SharedPreferences;
import java.util.*;
import org.json.JSONObject;

/** The live writer owns the cache. Key by journal reference so a reversal retains the prior exit. */
final class LiveRisk {
    final SharedPreferences ledger;
    private final Map<String,JSONObject> rows=new LinkedHashMap<>();
    private String loaded="",account="";
    private volatile String blocked="";
    record View(String day,String account,DayRisk risk){}
    volatile View view;
    LiveRisk(SharedPreferences ledger){this.ledger=ledger;}
    static String key(String day){return "liveLoss."+day;}
    boolean locked(String day){return day.equals(blocked)||ledger.contains(key(day));}
    boolean trip(String day,double net){
        blocked=day;
        return ledger.edit().putLong(key(day),Math.round(net*100)).commit();
    }
    void reset(){loaded="";view=null;}
    private void load(String owner,String day)throws Exception{
        if(day.equals(loaded)&&owner.equals(account))return;
        loaded="";rows.clear();
        for(var item:ledger.getAll().entrySet())if(item.getKey().startsWith("leg.")){
            JSONObject row=new JSONObject((String)item.getValue());
            if(owner.equals(row.getString("owner"))&&day.equals(row.getString("day"))&&!row.optBoolean("archived"))
                rows.put(item.getKey(),row);
        }
        account=owner;loaded=day;
    }
    DayRisk total(String owner,String day,long now,Collection<LiveFlow> legs){
        DayRisk r=new DayRisk();
        try{
            load(owner,day);
            for(LiveFlow f:legs)if(day.equals(f.day)&&owner.equals(f.data.getString("owner")))rows.put(f.key,f.data);
            for(JSONObject row:rows.values()){
                long qty=row.optLong("filled"),s=row.optLong("fillS"),x=row.optLong("fillX");
                if(qty==0&&s==0&&x==0){
                    if(row.optLong("fillE")>0)r.incomplete=true;
                    continue;
                }
                boolean sell=row.getBoolean("short");
                double avg=row.getDouble("average"),limit=row.optDouble("priceS",0);
                if(row.optBoolean("flat")&&s+x!=qty||row.optLong("fillE",qty)+row.optLong("fillA")!=qty)r.incomplete=true;
                if(qty>s+x&&limit<=0)limit=DayRisk.initial(avg,row.getDouble("tick"),sell);
                long last=row.optLong("quoteStamp",row.optLong("fillAt"));
                if(row.optLong("fillA")>0){
                    double first=row.optLong("fillE")*row.optDouble("avgE"),extra=row.optLong("fillA")*row.optDouble("avgA");
                    r.reserve(Math.max(0,Rules.fee(first)+Rules.fee(extra)-Rules.fee(first+extra))*1.18);
                }
                if("CNC".equals(row.optString("product")))r.reserve(qty*avg*.0022+25);
                // An overnight gain cannot fund another day's losses. Mark from yesterday's close.
                if(row.optBoolean("carried")){
                    avg=row.optDouble("dayBase",Double.NaN);
                    if(!Double.isFinite(avg)||avg<=0){r.incomplete=true;continue;}
                }
                r.add(sell,qty,avg,s,row.optDouble("avgS",0),x,row.optDouble("avgX",0),
                    row.optDouble("last",avg),limit,now>=last&&now-last<=3000);
            }
        }catch(Exception invalid){r.incomplete=true;}
        view=new View(day,owner,r);
        return r;
    }
}
