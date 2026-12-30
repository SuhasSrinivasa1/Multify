package com.multify.intraday;
import java.time.*;
import java.util.*;
import org.json.*;

/** One authenticated CASH candle request per missing symbol-day, only on explicit request. */
final class History {
    private final Journal db;private final ReadOnly broker;
    private final Collector collector;
    volatile String message="No backfill requested";
    volatile boolean running;
    final Queue<JSONObject> todo=new ArrayDeque<>();
    History(Collector c){collector=c;db=c.db;broker=c.api;}
    static String id(String s,String date){return "minute-"+date+"-"+s;}
    static int time(String hhmm){return LocalTime.parse(hhmm).toSecondOfDay()/60;}
    static JSONObject normalize(String sym,String date,String entry,String exit,JSONArray rows)throws Exception{
        int m=time(entry),x=time(exit);
        TreeMap<Integer,JSONArray> bars=new TreeMap<>();
        for(int i=0;i<rows.length();i++){
            JSONArray row=rows.getJSONArray(i);String raw=row.getString(0).replace(' ','T');
            ZonedDateTime dt;
            try{dt=OffsetDateTime.parse(raw).atZoneSameInstant(Rules.IST);}
            catch(Exception e){dt=LocalDateTime.parse(raw).atZone(Rules.IST);}
            int k=dt.getHour()*60+dt.getMinute();
            if(!dt.toLocalDate().toString().equals(date)||dt.getSecond()!=0||k<555||k>=930)continue;
            double o=row.getDouble(1),h=row.getDouble(2),l=row.getDouble(3),c=row.getDouble(4);long v=row.getLong(5);
            if(!Double.isFinite(o+h+l+c)||l<=0||Math.min(o,c)<l||Math.max(o,c)>h||v<0||bars.containsKey(k))throw new IllegalArgumentException();
            bars.put(k,new JSONArray().put(k).put(o).put(h).put(l).put(c).put(v));
        }
        if(bars.isEmpty())throw new ReadOnly.Fault("No archived bars returned");
        JSONObject data=new JSONObject().put("kind","HISTORY").put("symbol",sym).put("date",date)
                .put("id",id(sym,date)).put("at",System.currentTimeMillis()).put("bars",new JSONArray(bars.values()));
        int valid=0;double hi=0,lo=Double.MAX_VALUE;
        for(var e:bars.entrySet()){
            JSONArray b=e.getValue();if(b.getLong(5)==0)continue;
            if(e.getKey()>m&&e.getKey()<x){hi=Math.max(hi,b.getDouble(2));lo=Math.min(lo,b.getDouble(3));valid++;}
            if(e.getKey()==m+1||e.getKey()==x+1)data.put(e.getKey()==m+1?"first":"after",(b.getDouble(4)/b.getDouble(1)-1)*100);
        }
        if(valid>0)data.put("hi",hi).put("lo",lo);
        return data.put("inside",valid);
    }
    void start(JSONObject report){
        if(running)return;running=true;
        collector.lane.execute(()->{
            try{
                todo.clear();JSONArray calls=report.getJSONArray("calls");
                for(int i=0;i<calls.length();i++){
                    JSONObject r=calls.getJSONObject(i);
                    if(!r.optBoolean("missing"))continue;
                    String s=r.getString("symbol"),d=r.getString("date");
                    LocalDate day=LocalDate.parse(d);
                    if(!SignalParser.valid(s)||!day.isBefore(LocalDate.now(Rules.IST))||day.getDayOfWeek().getValue()>5||Rules.holidays.contains(d)||db.has(id(s,d)))continue;
                    time(r.getString("entry"));time(r.getString("exit"));
                    todo.add(r);
                }
                next();
            }catch(Exception e){running=false;message="Cannot read research input";db.revision++;}
        });
    }
    void next(){
        long now=System.currentTimeMillis();
        try{
            if(!running||todo.isEmpty()){message=running?"No pending requests":"Paused";running=false;return;}
            if(!broker.valid())throw new ReadOnly.Fault("Connect Groww first");
            if(collector.enabled()||Rules.time(now).getDayOfWeek().getValue()<=5&&Rules.time(now).getHour()>=9&&Rules.time(now).getHour()<16)
                throw new ReadOnly.Fault("Outside market hours only • stop sampling first");
            JSONObject r=todo.remove();String s=r.getString("symbol"),day=r.getString("date");
            if(!db.has(id(s,day))){
                JSONObject payload=broker.request(ReadOnly.Route.HISTORY,broker.token(),s+"@"+day,null);
                JSONObject row=normalize(s,day,r.getString("entry"),r.getString("exit"),payload.getJSONArray("candles"));
                db.save(row);
            }
            message=todo.size()+" pending • "+s+" checked";collector.lane.schedule(this::next,1200,java.util.concurrent.TimeUnit.MILLISECONDS);
        }catch(Exception e){running=false;collector.fault("",e);message="Paused • "+broker.last;}
        finally{db.revision++;}
    }
}
