package com.multify.intraday;

import android.database.Cursor;
import java.time.LocalDate;
import java.util.*;
import org.json.*;
import static com.multify.intraday.MarketStudy.*;
import static com.multify.intraday.PatternLab.*;
import static com.multify.intraday.DailyZip.*;

/** Daily comparison study. Prospective decisions and reconstructed alerts are never pooled. */
final class PatternExport {
    private record Key(String source,String side,String family,String regime){}
    private record Positive(String id,String symbol,long time,int start,Key key,double net){}
    private record Call(String id,String sym,String source,long at,long post,int cut,int sign){}
    private record Tag(String id,String symbol,int cut,Key key){}
    private static final class Stats {
        int rows,n,wins,zero,matched,eligible,opposite;
        double sum;
        void add(double net){
            rows++;
            if(Double.isFinite(net)){n++;sum+=net;if(net>0)wins++;if(net==0)zero++;}
        }
    }
    private static final class Coverage {
        int total,tagged,unknown,missing;
        final Set<String> seen=new TreeSet<>();
        void add(String name){
            total++;
            if(family(name)){tagged++;seen.add(name);}
            else if(name.equals("INSUFFICIENT"))missing++;
            else unknown++;
        }
    }
    private final DailyZip z;
    private final MarketLogs logs;
    private final String day;
    private final List<Call> calls=new ArrayList<>();
    private final List<Positive> positives=new ArrayList<>();
    private final List<Tag> tags=new ArrayList<>();
    private final Map<Key,Stats> stats=new LinkedHashMap<>();
    private final Map<Key,String> earlier=new HashMap<>();
    private final Map<String,Coverage> coverage=new LinkedHashMap<>();
    private final Map<Integer,Frame> frames=new HashMap<>();
    private final long asof;
    String status="DEFERRED_PRIORITY";
    int forecasts,abstained,matches;
    PatternExport(MarketLogs logs,DailyZip zip,long asof){
        this.logs=logs;z=zip;day=z.day;this.asof=asof;
        for(String s:new String[]{"PAID_BUY","DIRECT_SHORT","POST_EXIT_SHORT"})coverage.put(s,new Coverage());
    }
    private void releases(){
        Map<String,Call> open=new HashMap<>();
        for(JSONObject a:z.alerts){
            if(!LogBook.candidate(a))continue;
            long at=a.optLong("at"),post=a.optLong("post");
            if(post<=0||at>asof||post>at||!day.equals(Rules.day(post))||minute(post)<0||minute(at)>=LENGTH)continue;
            String s=a.optString("symbol"),type=a.optString("type");
            String source;
            if("BOOK_PROFIT".equals(type)){
                Call parent=open.remove(s);
                if(parent==null||parent.sign()!=1||parent.post()>=post)continue;
                source="POST_EXIT_SHORT";
            }else source=type.equals("RELEASE")?"PAID_BUY":"DIRECT_SHORT";
            Call item=new Call(sid(a.optString("id")),s,source,at,post,minute(post),source.equals("PAID_BUY")?1:-1);
            if(!"BOOK_PROFIT".equals(type))open.put(s,item);
            calls.add(item);
        }
    }
    private Stats add(String id,String sym,long time,int start,Key key,double net){
        Stats v=stats.computeIfAbsent(key,k->new Stats());
        v.add(net);
        if(net>0&&!key.source.startsWith("CONTROL_"))positives.add(new Positive(id,sym,time,start,key,net));
        return v;
    }
    private void reconstruct(Call call,String sym,boolean control){
        Series series=z.market.getOrDefault(sym,EMPTY);
        Frame f=frames.computeIfAbsent(call.cut,k->new Frame(day,k,z.market));
        double[] x=features(series,f);
        int start=minute(call.at)+1;
        Key key=new Key((control?"CONTROL_":"")+call.source,call.sign>0?"LONG":"SHORT",pattern(x,call.sign),market(x));
        String id=call.id+(control?"_"+sym:"");
        tags.add(new Tag(id,sym,call.cut,key));
        if(!control)coverage.get(call.source).add(key.family);
        double value=start+HORIZON<=EXIT&&stamp(day,start+HORIZON)<=asof?net(series,start,call.sign):NA;
        add(id,sym,call.at,start,key,value);
    }
    // Only earlier dates enter this descriptive screen. Never export another day's rows or modify a trading rule.
    private void prior(){
        try(Cursor r=logs.book.getReadableDatabase().rawQuery(
            "SELECT side,family,regime,COUNT(*),COUNT(net),SUM(CASE WHEN net>0 THEN 1 ELSE 0 END),SUM(net),COUNT(DISTINCT day) "+
            "FROM probe_v1 WHERE day>=? AND day<? AND side<>0 GROUP BY side,family,regime",
            new String[]{LocalDate.parse(day).minusDays(60).toString(),day})){
            while(r.moveToNext()){
                Key k=new Key("IDLE",r.getInt(0)>0?"LONG":"SHORT",r.getString(1),r.getString(2));
                earlier.put(k,evidence(r.getInt(5),r.getInt(4),r.getInt(3),r.getInt(7),r.getDouble(6)));
            }
        }
    }
    private void prospective()throws Exception{
        z.start("idle_predictions.jsonl");
        try(Cursor rows=logs.book.getReadableDatabase().rawQuery(
            "SELECT sym,cut,at,side,family,regime,inputs,net,scored FROM probe_v1 WHERE day=? AND at<=? ORDER BY at,sym",
            new String[]{day,String.valueOf(asof)})){
            while(rows.moveToNext()){
                String sym=rows.getString(0);int cut=rows.getInt(1),sign=rows.getInt(3);long at=rows.getLong(2);
                String id="I"+cut+"_"+sym;
                Key key=new Key("IDLE",sign==1?"LONG":sign==-1?"SHORT":"ABSTAIN",rows.getString(4),rows.getString(5));
                JSONObject record=new JSONObject(rows.getString(6)).put("key",id).put("stock",sym).put("made_ms",at)
                    .put("cutoff_ms",stamp(day,cut)).put("start_ms",stamp(day,cut+1)).put("side",key.side)
                    .put("pattern",key.family).put("market",key.regime).put("model_version",VERSION);
                z.line(record);
                if(sign==0){abstained++;continue;}
                forecasts++;
                double result=rows.isNull(7)||rows.getLong(8)>asof||asof<stamp(day,cut+1+HORIZON)?NA:rows.getDouble(7);
                Stats group=add(id,sym,at,cut+1,key,result);
                if(asof<at+300000||!record.optBoolean("listener_connected"))continue;
                group.eligible++;
                for(Call call:calls){
                    if(!call.sym.equals(sym)||call.source.equals("POST_EXIT_SHORT")||call.post<=at||call.at>at+300000)continue;
                    if(call.sign==sign){group.matched++;matches++;}else group.opposite++;
                    break;
                }
            }
        }
        z.end();
    }
    void prepare()throws Exception{
        if(!logs.quiet())return;
        releases();
        for(Call item:calls){
            if(!logs.quiet())return;
            reconstruct(item,item.sym,false);
            for(String s:PEERS){
                if(s.equals(item.sym))continue;
                boolean alsoPicked=false;
                for(Call other:calls)if(other.cut==item.cut&&other.sym.equals(s)){alsoPicked=true;break;}
                if(!alsoPicked)reconstruct(item,s,true);
            }
        }
        if(!logs.quiet())return;
        prior();
        if(logs.quiet())status="READY";
    }
    void write()throws Exception{
        if(!logs.quiet()||!status.equals("READY")){
            z.start("strategy_status.txt");z.line(status.equals("ERROR")?"Data unavailable. Retry the same date.":"Deferred for trade priority. Re-export when idle.");z.end();
            if(!status.equals("ERROR"))status="DEFERRED_PRIORITY";
            return;
        }
        prospective();
        z.start("strategy_tags.csv");
        z.csv("sample_key","symbol","cutoff_ist","source","side","pattern","market");
        for(Tag t:tags)z.csv(t.id,t.symbol,ist(stamp(day,t.cut)),t.key.source,t.key.side,t.key.family,t.key.regime);
        z.end();
        z.start("strategy_count.csv");
        z.csv("alert_source","events","matched_patterns","pattern_names","classified_events","other_events","incomplete_inputs","provider_strategy_count");
        for(var entry:coverage.entrySet()){
            Coverage s=entry.getValue();
            z.csv(entry.getKey(),s.total,s.seen.size(),String.join("|",s.seen),s.tagged,s.unknown,s.missing,"UNKNOWN");
        }
        z.end();
        z.start("strategy_scorecard.csv");
        z.csv("source","side","pattern","market","issued","scored","pending_or_missing","net_wins","flat","losses",
            "net_win_pct","wilson95_lower_pct","mean_net_inr","sum_net_inr","prior_60d_screen","observed_windows",
            "same_side_paid_release","opposite_paid_release","no_release_observed");
        for(var e:stats.entrySet()){
            Key k=e.getKey();Stats v=e.getValue();boolean idle=k.source.equals("IDLE");
            z.csv(k.source,k.side,k.family,k.regime,v.rows,v.n,v.rows-v.n,v.wins,v.zero,v.n-v.wins-v.zero,
                100*frac(v.wins,v.n),100*lower(v.wins,v.n),frac(v.sum,v.n),v.n==0?null:Math.round(v.sum*100)/100.,
                idle?earlier.getOrDefault(k,"COLLECTING"):"RETROSPECTIVE",idle?v.eligible:null,
                idle?v.matched:null,idle?v.opposite:null,idle?v.eligible-v.matched-v.opposite:null);
        }
        z.end();
        for(String side:new String[]{"LONG","SHORT"}){
            z.start("positive_"+side.toLowerCase(Locale.ROOT)+".csv");
            z.csv("sample_key","symbol","origin_ist","start_ist","end_ist_exclusive","source","side","pattern","market","modeled_net_inr");
            for(Positive p:positives)if(p.key.side.equals(side))
                z.csv(p.id,p.symbol,ist(p.time),ist(stamp(day,p.start)),ist(stamp(day,p.start+HORIZON)),p.key.source,side,p.key.family,p.key.regime,p.net);
            z.end();
        }
    }
}
