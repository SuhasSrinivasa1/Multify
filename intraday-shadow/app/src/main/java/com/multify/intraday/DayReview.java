package com.multify.intraday;

import android.database.*;
import java.util.*;
import org.json.*;
import static com.multify.intraday.MarketStudy.*;
import static com.multify.intraday.ReviewReplay.*;

/** Analysis of journal snapshots only. No path to a broker writer or a trading setting. */
final class DayReview {
    final MarketLogs logs;final Collector c;final ReviewStore store;final String day;final long now;
    final List<JSONObject> alerts,live=new ArrayList<>();
    final Map<String,Series> bars=new HashMap<>();
    final Map<String,String> modes=new HashMap<>();
    final Map<String,JSONObject> entries=new HashMap<>(),adds=new HashMap<>(),sells=new HashMap<>();
    final Map<String,List<Book>> tape=new HashMap<>();
    final Map<String,Long> clocks=new HashMap<>();
    final Map<String,List<JSONObject>> exposure=new HashMap<>();
    final Map<String,Table> files=new LinkedHashMap<>();
    final Map<String,Integer> reasons=new TreeMap<>();
    final List<String> followUp=new ArrayList<>();
    final JSONObject stats=new JSONObject(),comparisons=new JSONObject(),groups=new JSONObject();
    JSONObject evidence,sectors,cumulative;
    final List<Long> captureTimes=new ArrayList<>(),sendTimes=new ArrayList<>(),fillTimes=new ArrayList<>(),trailTimes=new ArrayList<>();
    String lastBrokerCheck="",firstBlock="";
    int studied,quotesSeen,preQuotes,explained,missed,unresolved,matched,unverified,mismatches,settled,open,observedHealth,offlineHealth,missingMinutes,unknownGroups,approaches;
    int concurrent;long maxGap,priorHealth;double estimatedCharges,gross,adverseINR,peakSector;
    String biggest="",report,headline;boolean completeDay,partial;
    static final class Table {
        final String[] header;final List<Object[]> rows=new ArrayList<>();
        Table(String labels){header=labels.split(" ");}
        void add(Object... fields){
            if(fields.length!=header.length)throw new IllegalArgumentException("Invalid "+header[0]+" report");
            rows.add(fields);
        }
    }
    Table table(String name,String header){var t=new Table(header);files.put(name+".csv",t);return t;}
    final Table quality=table("execution_quality","event_key symbol role transaction ref_low ref_high exit_indication active_side_price active_ms quote_lag_ms quote_before_write limit_or_trigger average_fill filled_amount_qty posted_to_phone_ms phone_to_write_ms phone_to_fill_observed_ms adverse_vs_active_bps adverse_vs_active_inr adverse_vs_limit_bps adverse_vs_range_bps broker_first_fill_ms broker_last_fill_ms");
    final Table missedTable=table("alert_audit","event_key symbol alert mode captured_state classification reason next_check outcome_5m_pct");
    final Table sectorsTable=table("sector_exposure","observed_ist origin group source concurrent_stocks group_stocks group_long_inr group_short_inr total_gross_inr share_pct");
    final Table books=table("book_pressure","event_key symbol side first_fresh_ist source age_ms bid ask bid_qty ask_qty spread_bps l1_imbalance depth5_imbalance total_imbalance pressure change_5s change_15s change_30s");
    final Table regimes=table("market_regimes","event_key symbol side sector sector_source data_through_exclusive_ist label nifty_source nifty_5m_pct bank_source bank_5m_pct sample_breadth_pct peers stock_5m_pct excess_5m_pp stock_volatility_10m_pct prior_atr14_pct direction_5m_pct");
    final Table cases=table("strategy_replay","event_key symbol opportunity variant status price_source uncertain_path entry_ms entry_price qty activate_pct stop_pct exit_ms exit_price estimated_cost estimated_net paired_delta_inr");
    final Table checks=table("broker_reconciliation","event_key symbol part ledger_status ledger_order_qty ledger_filled ledger_average broker_status broker_order_qty broker_filled broker_average trades trades_qty trades_average first_fill_ms last_fill_ms checked_ms status evidence");
    final Table totals=table("daily_costs","day closed_legs pending_legs gross_closed_inr estimated_fees_inr estimated_net_inr entered_fees_inr fee_difference_inr net_after_entered_fees_inr orders_matched unverified discrepancies");
    final Table variants=table("paired_comparisons","period opportunity variant comparison_days pairs entry_count filtered_count net_inr reference_net_inr difference_inr");
    final Table conditions=table("condition_summary","period opportunity regime pressure sample_days observations mean_five_minute_directional_pct favourable_count");
    final Table trails=table("protection_latency","event_key symbol direction filled_qty average_entry initial_cover_ms first_trail_request_ms first_trail_verified_ms first_trail_delay_ms requested_stop confirmed_stop exit_reason trail_start_pct");
    DayReview(MarketLogs logs,String day,List<JSONObject> alerts)throws Exception{
        this.logs=logs;this.day=day;c=logs.c;store=logs.store;now=c.now();this.alerts=alerts;
        completeDay=now>=stamp(day,LENGTH+2)&&Rules.start(stamp(day,0));
        for(var item:c.real.ledger.getAll().entrySet())if(item.getKey().startsWith("leg.")||item.getKey().startsWith("history."+day+".")){
            JSONObject row=new JSONObject((String)item.getValue());
            if(!day.equals(row.optString("day")))continue;
            live.add(row);
            String key=row.optString("event");entries.put(key,row);
            if(row.has("sellEvent"))sells.put(row.optString("sellEvent"),row);
            if(row.has("addEvent"))adds.put(row.optString("addEvent"),row);
            exposure.put(key,new ArrayList<>());
        }
        live.sort(Comparator.comparingLong(x->x.optLong("start")));
        for(var a:alerts)if(LogBook.candidate(a))tape.putIfAbsent(a.optString("symbol"),new ArrayList<>());
    }
    static String id(String raw){return DailyZip.sid(raw);}
    static String fmt(String f,Object... v){return String.format(Locale.ROOT,f,v);}
    static Object valid(double n){return Double.isFinite(n)&&n>0?n:null;}
    static Object time(long at){return at>0?at:null;}
    static Object duration(long end,long start){return start>0&&end>=start?end-start:null;}
    static double adverse(double price,double reference,boolean sell){
        return price>0&&reference>0?(sell?-1:1)*10000*(price/reference-1):NA;
    }
    static void inc(JSONObject obj,String key,double n)throws Exception{obj.put(key,obj.optDouble(key,0)+n);}
    static JSONObject bucket(JSONObject all,String key)throws Exception{
        JSONObject item=all.optJSONObject(key);
        if(item==null){item=new JSONObject().put("days",1);all.put(key,item);}
        return item;
    }
    long clock(String key,String action,String stage){return clocks.getOrDefault(key+"/"+action+"/"+stage,0L);}
    private void collect()throws Exception{
        var names=LogBook.universe(alerts);Collections.addAll(names,PROXY);
        for(String s:names)bars.put(s,logs.book.cache(day,s).data());
        long first=stamp(day,0),last=Math.min(now,stamp(day,LENGTH));
        priorHealth=first;
        try(Cursor cur=logs.book.events(day)){
            while(cur.moveToNext()){
                long at=cur.getLong(1);if(at>now)continue;
                String kind=cur.getString(2);
                if(kind.equals("SYSTEM")){
                    var info=new JSONObject(cur.getString(3));
                    if("ORDER_CHECK".equals(info.optString("category"))){
                        lastBrokerCheck=info.optString("message");firstBlock="";
                    }else if(firstBlock.isEmpty()&&"ORDER_BLOCK".equals(info.optString("category")))firstBlock=info.optString("message");
                    continue;
                }
                if(!kind.equals("QUOTE")&&!kind.equals("BROKER")&&!kind.equals("CONTEXT")&&!kind.equals("TIMING")&&!kind.equals("HEALTH"))continue;
                JSONObject x=new JSONObject(cur.getString(3));String key=x.optString("event");
                switch(kind){
                    case "CONTEXT" -> modes.put(key,x.optString("mode"));
                    case "HEALTH" -> {
                        if(at<first||at>last)continue;
                        observedHealth++;if(!x.optBoolean("listener_connected"))offlineHealth++;
                        maxGap=Math.max(maxGap,at-priorHealth);priorHealth=at;
                    }
                    case "TIMING" -> {
                        String action=x.optString("action"),stage=x.optString("stage");
                        clocks.merge(key+"/"+action+"/"+stage,at,Math::min);
                        if(action.equals("TRAIL")&&stage.equals("CONFIRMED")&&x.optInt("bps")>0)
                            clocks.merge(key+"/trail/first",at,Math::min);
                    }
                    case "BROKER" -> {
                        var rows=exposure.get(key);
                        if(rows!=null&&x.optLong("filled")>0)rows.add(x);
                    }
                    case "QUOTE" -> {
                        var qs=tape.get(x.optString("symbol"));if(qs==null)continue;
                        long trade=FeedWire.priceStamp(x);
                        var rule=ShortRule.from(x);
                        var b=new Book(at,x.optDouble("bid_price"),x.optDouble("offer_price"),x.optLong("bid_quantity"),
                            x.optLong("offer_quantity"),rule.allowed(),x.optDouble("l1_imbalance"),x.optDouble("depth_imbalance"),
                            x.optDouble("book_imbalance"),rule.percent(),trade>0?at-trade:-1,x.optString("source"));
                        if(b.usable())qs.add(b);
                    }
                }
            }
        }
        maxGap=Math.max(maxGap,last-priorHealth);
        for(var t:tape.values())t.sort(Comparator.comparingLong(Book::at));
    }
    void run(boolean online)throws Exception{
        evidence=store.snapshot(day,"broker");
        sectors=store.snapshot(day,"sectors");
        if(online&&completeDay&&!LiveFlow.inSession(now)&&!c.real.priority()){
            evidence=FillReview.verify(c,day,live,evidence,logs.source::evidence);
            store.snapshot(day,"broker",evidence);
            if(!alerts.isEmpty()||!live.isEmpty())logs.store.sectors.refresh(c,day);
        }
        if(sectors.length()==0||day.equals(Rules.day(now))){
            var cached=store.sectors.snapshot(day);
            if(cached.length()>0){sectors=cached;store.snapshot(day,"sectors",sectors);}
        }
        collect();reconcile();exposures();analyse();
        stats.put("days",1).put("studied",studied).put("fresh",quotesSeen).put("before_write",preQuotes)
            .put("unresolved",unresolved).put("technical",missed).put("settled",settled).put("gross",gross)
            .put("estimated_cost",estimatedCharges).put("matched",matched).put("mismatches",mismatches)
            .put("unverified",unverified).put("pairs",comparisons).put("conditions",groups);
        cumulative=store.cumulative(day,stats);
        aggregate(stats,"DAY");aggregate(cumulative,"THROUGH_SELECTED_DAY");
        describe();
        if(completeDay&&(observedHealth>0||!alerts.isEmpty()||!live.isEmpty()||bars.values().stream().anyMatch(x->x.count>0)))
            store.save(day,stats,report);
    }
    JSONObject proof(JSONObject leg,String part){
        JSONObject x=evidence.optJSONObject(FillReview.key(leg,part));
        return x==null||x.optLong("revision")!=leg.optLong("updated")?new JSONObject():x;
    }
    private void reconcile()throws Exception{
        Map<String,Long> net=new TreeMap<>();
        for(var leg:live){
            String key=leg.optString("event"),sym=leg.optString("symbol");
            boolean shortSide=leg.optBoolean("short");long qty=leg.optLong("filled");
            long s=leg.optLong("fillS"),x=leg.optLong("fillX");
            double avg=leg.optDouble("average",0),stop=leg.optDouble("avgS",0)*s,exit=leg.optDouble("avgX",0)*x;
            boolean cnc="CNC".equals(leg.optString("product"));
            if(cnc&&!leg.optBoolean("flat")){
                var g=proof(leg,"G");String result=g.optString("status","UNVERIFIED");
                if(result.equals("MATCH"))matched++;else if(result.equals("MISMATCH"))mismatches++;else unverified++;
                checks.add(id(key),sym,"GTT",leg.opt("gttState"),leg.opt("covered"),null,null,g.opt("broker_status"),
                    g.opt("order_qty"),null,null,null,null,null,null,null,g.opt("checked_ms"),result,"CNC sell trigger");
            }
            if(leg.has("sentE"))net.merge(cnc?sym+"/CNC":sym,(shortSide?-1L:1L)*(qty-s-x),Long::sum);
            for(String part:new String[]{"E","A","S","X"}){
                if(!leg.has("sent"+part)||leg.optBoolean("carried")&&part.equals("E"))continue;
                var p=proof(leg,part);
                String status=p.optString("status","UNVERIFIED");
                if(status.equals("MATCH"))matched++;
                else if(status.equals("UNVERIFIED"))unverified++;else mismatches++;
                checks.add(id(part.equals("A")?leg.optString("addEvent"):key),sym,part,leg.opt("state"+part),leg.opt("qty"+part),leg.opt("fill"+part),leg.opt("avg"+part),
                    p.opt("broker_status"),p.opt("order_qty"),p.opt("broker_filled"),p.opt("broker_avg"),p.opt("fills"),p.opt("trade_qty"),
                    p.opt("trade_avg"),p.opt("first_ms"),p.opt("last_ms"),p.opt("checked_ms"),status,p.optString("why",""));
            }
            if(qty>0){
                long first=leg.optLong("firstTrailAt"),verified=clock(key,"trail","first");
                if(first>0&&verified>=first)trailTimes.add(verified-first);
                trails.add(id(key),sym,shortSide?"SHORT":"LONG",qty,avg,duration(clock(key,"INITIAL_STOP","CONFIRMED"),
                    clock(key,shortSide?"SHORT":"BUY","CONFIRMED")),time(first),time(verified),duration(verified,first),
                    leg.opt("desired"),leg.opt("confirmed"),leg.opt("why"),leg.optInt("trailStartBps",StepStop.ARM)/100.);
            }
            if(!leg.optBoolean("flat")||leg.optBoolean("archived")||s+x!=qty||(qty>0&&(avg<=0||stop+exit<=0))){open++;continue;}
            if(qty<=0)continue;
            double basis=leg.optBoolean("carried")?leg.getDouble("dayBase"):avg;
            gross+=(shortSide?-1:1)*(stop+exit-basis*qty);
            estimatedCharges+=Rules.charges(shortSide?stop+exit:avg*qty,shortSide?avg*qty:stop+exit)
                +Math.max(0,Rules.fee(stop)+Rules.fee(exit)-Rules.fee(stop+exit))*1.18;
            settled++;
        }
        for(var item:net.entrySet()){
            var p=evidence.optJSONObject("position."+item.getKey());
            boolean cnc=item.getKey().endsWith("/CNC");
            String result=p==null?"UNVERIFIED":p.optLong("net")!=item.getValue()?"MISMATCH":item.getValue()==0?"FLAT":cnc?"HELD":"MISMATCH";
            if(result.equals("UNVERIFIED"))unverified++;else if(result.equals("MISMATCH"))mismatches++;
            checks.add("",item.getKey().replace("/CNC",""),cnc?"NET_CNC":"NET","",null,item.getValue(),null,null,null,p==null?null:p.opt("net"),null,null,null,null,
                null,null,p==null?null:p.opt("at"),result,cnc?"NSE CNC at review":"NSE MIS at review");
        }
        long charges=store.charges(day);boolean eligible=charges>=0&&settled>0&&open==0&&mismatches==0&&unverified==0;
        totals.add(day,settled,open,gross,estimatedCharges,gross-estimatedCharges,charges>=0?charges/100.:null,
            eligible?charges/100.-estimatedCharges:null,eligible?gross-charges/100.:null,matched,unverified,mismatches);
    }

    record Exposure(long at,String key,String sym,boolean sell,double amount,String origin){}
    private void exposures(){
        List<Exposure> timeline=new ArrayList<>();
        for(var leg:live){
            String key=leg.optString("event"),sym=leg.optString("symbol");
            var list=exposure.get(key);
            if(list.isEmpty()&&leg.optLong("filled")>0&&leg.optLong("fillAt")>0)
                timeline.add(new Exposure(leg.optLong("fillAt"),key,sym,leg.optBoolean("short"),
                    leg.optLong("filled")*leg.optDouble("average",0),"LIVE_FINAL_FILL_PROXY"));
            list.add(leg);
            for(JSONObject r:list){
                long n=Math.max(0,r.optLong("filled")-r.optLong("fillS")-r.optLong("fillX"));
                long at=r.optBoolean("flat")?r.optLong("flatAt",r.optLong("updated")):r.optLong("updated",r.optLong("fillAt"));
                if(at>0)timeline.add(new Exposure(at,key,sym,r.optBoolean("short"),r.optBoolean("flat")?0:n*r.optDouble("average",0),"LIVE"));
            }
        }
        slices(timeline,true);timeline.clear();
        synchronized(c.db){
            int i=0;
            for(var p:c.db.engine(true).positions()){
                if(!day.equals(Rules.day(p.enteredAt)))continue;
                String key="P"+i++;
                timeline.add(new Exposure(p.enteredAt,key,p.symbol,!p.isLong(),p.qty*p.entry,"SIMULATED"));
                if(p.closed()&&p.exitedAt()>0)timeline.add(new Exposure(p.exitedAt(),key,p.symbol,!p.isLong(),0,"SIMULATED"));
            }
        }
        slices(timeline,false);
    }
    private void slices(List<Exposure> events,boolean real){
        Map<String,Exposure> active=new LinkedHashMap<>();
        events.sort(Comparator.comparingLong(Exposure::at));
        for(var e:events){
            Exposure old=active.get(e.key);
            if(e.amount<=0){if(active.remove(e.key)==null)continue;}
            else if(old!=null&&old.amount==e.amount)continue;
            else active.put(e.key,e);
            Set<String> all=new HashSet<>();Map<SectorBook.Label,Set<String>> unique=new LinkedHashMap<>();
            Map<SectorBook.Label,double[]> sums=new LinkedHashMap<>();double total=0;
            for(var leg:active.values()){
                var group=SectorBook.name(sectors,leg.sym);
                unique.computeIfAbsent(group,k->new HashSet<>()).add(leg.sym);
                sums.computeIfAbsent(group,k->new double[2])[leg.sell?1:0]+=leg.amount;
                total+=leg.amount;all.add(leg.sym);
            }
            if(real)concurrent=Math.max(concurrent,all.size());
            for(var line:sums.entrySet()){
                var k=line.getKey();double[] v=line.getValue();double pct=100*(v[0]+v[1])/total;
                int count=unique.get(k).size();
                if(real&&count>=2&&!k.name().equals("UNKNOWN")&&pct>peakSector){peakSector=pct;biggest=k.name();}
                sectorsTable.add(DailyZip.ist(e.at),e.origin,k.name(),k.source(),all.size(),count,v[0],v[1],total,pct);
            }
        }
    }
    private String decision(JSONObject a){
        String key=a.optString("id");
        var action=c.db.action(key);
        String fallback=action==null?"":action.optString("result",action.optString("reason",action.optString("op")));
        return c.real.ledger.getString("outcome."+key,fallback);
    }
    static String classify(String state,String mode,String why,JSONObject entry,JSONObject sell){
        if(!"Observed".equals(state))return "EXCLUDED";
        if(entry!=null){
            long n=entry.optLong("filled");
            if(n>0)return n<entry.optLong("quantity")?"PARTIAL_FILL":"FILLED";
            if("REJECTED".equals(entry.optString("stateE"))||"FAILED".equals(entry.optString("stateE")))return "REJECTED";
            if(entry.optBoolean("flat"))return entry.has("sentE")?"NO_FILL":"DISARMED";
            return "PENDING";
        }
        if(sell!=null&&!sell.optBoolean("flat"))return "PENDING_EXIT";
        if(!"LIVE".equals(mode))return "SIMULATION".equals(mode)?"SIMULATION":mode.isEmpty()?"MODE_UNKNOWN":"NOT_ARMED";
        String w=why.toLowerCase(Locale.ROOT);
        if(w.matches(".*(stock conflict|risk|duplicate|already managing|no matching|outside|exceeds|depth|affordable|off|paused|short ·|margin|superseded|newer|no eligible|no short|allocation|budget|spread|moved|veto|no new live|filled · flat).*"))return sell==null?"RULE_SKIP":"EXIT_ONLY";
        if(w.matches(".*(network|expired|timeout|http|failed|interrupted|pending|unavailable|unprotected|uncertain|stale|login|session changed|verify|before new risk|no fresh).*"))return "TECHNICAL_REVIEW";
        if(sell!=null&&sell.optBoolean("flat"))return "EXIT_ONLY";
        if(w.isEmpty())return "NO_DECISION";
        return "REVIEW_SKIP";
    }
    static String next(String verdict){
        return switch(verdict){
            case "REJECTED","PARTIAL_FILL","NO_FILL","PENDING","PENDING_EXIT" -> "Compare Groww status, fills and remaining shares";
            case "NO_DECISION","TECHNICAL_REVIEW","REVIEW_SKIP","MODE_UNKNOWN" -> "Inspect listener, session, timing and broker checks";
            case "RULE_SKIP","EXIT_ONLY","DISARMED" -> "Check the rule and compare subsequent movement";
            case "NOT_ARMED","SIMULATION" -> "No real entry expected";
            case "FILLED" -> "Review slippage and protection";
            default -> "Outside the eligible alert set";
        };
    }
    void execution(JSONObject a,JSONObject leg,String part,boolean sell,String role,List<Book> tape){
        String key=a.optString("id"),root=leg.optString("event"),sym=a.optString("symbol");
        boolean add=part.equals("A"),entry=part.equals("E")||add;
        String action=add?"ADD_SHORT":entry?sell?"SHORT":"BUY":part.equals("S")?"INITIAL_STOP":"EXIT";
        long at=a.optLong("at"),write=clock(key,action,"BODY_WRITTEN");
        if(write==0)write=clock(root,action,"BODY_WRITTEN");
        long observed=entry?clock(key,action,"CONFIRMED"):leg.optLong("flatAt");
        if(observed==0&&entry)observed=leg.optLong(add?"addFillAt":"fillAt");
        long qty=leg.optLong("fill"+part,entry?leg.optLong("filled"):0);
        double avg=leg.optDouble("avg"+part,entry?leg.optDouble("average",0):0);
        double price=entry?leg.optDouble(add?"addLimit":"limit"):leg.optDouble("price"+part);
        long origin=entry||"BOOK_PROFIT".equals(a.optString("type"))?at:leg.optLong("exitAt");
        Book q=origin>0?first(tape,origin,origin+2000):null;
        boolean before=q!=null&&write>0&&q.at()<=write;
        double active=q==null?NA:q.entry(sell);
        double lo=a.optDouble("low"),hi=a.optDouble("high"),indication=a.optDouble("exit");
        double ref=lo>0&&hi>=lo?(sell?lo:hi):indication;
        var proof=proof(leg,part);
        if(entry&&write>=at){sendTimes.add(write-at);if(before&&qty>0&&avg>0)preQuotes++;}
        if(entry&&qty>0&&observed>=at)fillTimes.add(observed-at);
        if(before&&entry&&qty>0&&avg>0)adverseINR+=(sell?-1:1)*(avg-active)*qty;
        quality.add(id(key),sym,role,sell?"SELL":"BUY",valid(lo),valid(hi),valid(indication),active,q==null?null:q.at(),
            q==null?null:q.at()-origin,before,valid(price),valid(avg),qty,duration(at,a.optLong("post")),duration(write,origin),
            duration(observed,origin),before?adverse(avg,active,sell):NA,before&&qty>0?(sell?-1:1)*(avg-active)*qty:NA,
            adverse(avg,price,sell),entry||"BOOK_PROFIT".equals(a.optString("type"))?adverse(avg,ref,sell):NA,
            proof.opt("first_ms"),proof.opt("last_ms"));
    }
    static String regime(Frame f){
        if(!Double.isFinite(f.ret5+f.breadth))return "INSUFFICIENT";
        if(f.ret5>=.1&&f.breadth>=60)return "UP";
        if(f.ret5<=-.1&&f.breadth<=40)return "DOWN";
        return "MIXED";
    }
    static String pressure(Book b){
        return b==null||!Double.isFinite(b.l1())?"UNAVAILABLE":b.l1()>=.15?"BID_HEAVY":b.l1()<=-.15?"ASK_HEAVY":"BALANCED";
    }
    static double change(List<Book> qs,long at,Book base,int seconds){
        if(base==null)return NA;
        var q=first(qs,at+seconds*1000L,at+seconds*1000L+2000);
        return q==null?NA:pct(q.bid()+q.ask(),base.bid()+base.ask());
    }
    void analyse()throws Exception{
        Map<String,JSONObject> prior=new HashMap<>(),parent=new HashMap<>(),exitByEntry=new HashMap<>();
        for(var a:alerts)if(LogBook.candidate(a)){
            String s=a.optString("symbol");
            if("BOOK_PROFIT".equals(a.optString("type"))){
                var p=prior.remove(s);
                if(p!=null){parent.put(a.optString("id"),p);exitByEntry.put(p.optString("id"),a);}
            }else prior.put(s,a);
        }
        for(var a:alerts){
            String key=a.optString("id"),sym=a.optString("symbol"),type=a.optString("type"),state=a.optString("state");
            String mode=modes.getOrDefault(key,""),why=decision(a);
            var leg=entries.get(key);var original=sells.get(key);
            var extra=adds.get(key);var counter=entries.get(key+"-MIS");
            boolean kept=original!=null&&"CNC".equals(original.optString("product"));
            String verdict=classify(state,mode,why,leg,kept?null:original);
            if(extra!=null)verdict=extra.optLong("fillA")>0?
                (extra.optLong("fillA")==extra.optLong("qtyA")?"FILLED":"PARTIAL_FILL"):
                extra.optBoolean("addFinal")?"NO_FILL":"PENDING";
            boolean eligible=LogBook.candidate(a);long at=a.optLong("at"),posted=a.optLong("post");
            int t=minute(Math.min(posted,at)),nextMinute=minute(at)+1;
            var s=bars.getOrDefault(sym,EMPTY);
            boolean book="BOOK_PROFIT".equals(type),direct="SHORT_OBSERVATION".equals(type);
            boolean paired=book&&parent.containsKey(key)&&"RELEASE".equals(parent.get(key).optString("type"));
            boolean bearish=direct||book&&paired;
            String side=direct?"DIRECT_SHORT":book?paired?"POST_SELL_SHORT":"EXIT":"LONG";
            Outcome outcome=eligible&&(!book||paired)?forward(s,nextMinute,5):null;
            double move=outcome==null?NA:outcome.gain()*(bearish?-1:1);
            missedTable.add(id(key),sym,type,mode,state,verdict,why,next(verdict),move);
            if(!eligible)continue;
            if(followUp.size()<6&&(verdict.equals("NO_DECISION")||verdict.equals("PENDING")||verdict.equals("PENDING_EXIT")||
                verdict.equals("REJECTED")||verdict.equals("PARTIAL_FILL")||verdict.equals("NO_FILL")||
                verdict.equals("TECHNICAL_REVIEW")||verdict.equals("REVIEW_SKIP")))
                followUp.add(sym+" · "+verdict.replace('_',' ')+" · "+next(verdict));
            studied++;
            if(s.count<LENGTH)missingMinutes++;
            if(at>=posted&&posted>0)captureTimes.add(at-posted);
            reasons.merge(verdict,1,Integer::sum);
            switch(verdict){
                case "NO_DECISION","PENDING","PENDING_EXIT","MODE_UNKNOWN" -> unresolved++;
                case "TECHNICAL_REVIEW","REVIEW_SKIP","REJECTED","NO_FILL" -> missed++;
                case "RULE_SKIP","EXIT_ONLY","DISARMED" -> explained++;
            }
            var qs=tape.get(sym);
            if(extra!=null)execution(a,extra,"A",true,"MIS_ADD",qs);
            if(counter!=null)execution(a,counter,"E",true,"MIS_ON_BUY",qs);
            if(leg!=null)execution(a,leg,"E",leg.optBoolean("short"),leg.optBoolean("fromSell")?"REVERSAL":"ENTRY",qs);
            var closed=book?(kept?null:original):leg;
            if(closed!=null){
                if(!book&&closed.optLong("fillS")>0)execution(a,closed,"S",!closed.optBoolean("short"),"PROTECTIVE_FILL",qs);
                if(closed.has("sentX")&&(book||!closed.has("sellEvent")||"CNC".equals(closed.optString("product"))))
                    execution(a,closed,"X",!closed.optBoolean("short"),"CLOSE",qs);
            }
            if(posted<=0||!day.equals(Rules.day(posted))||t<0||t>=LENGTH||minute(at)>=LENGTH)continue;
            var f=new Frame(day,t,bars);double[] x=features(s,f);
            var group=SectorBook.name(sectors,sym);if(group.name().equals("UNKNOWN"))unknownGroups++;
            String environment=regime(f);
            regimes.add(id(key),sym,side,group.name(),group.source(),DailyZip.ist(stamp(day,t)),environment,f.index,f.ret5,f.bank,f.bank5,
                f.breadth,f.peers,x[12],x[44],x[27],x[26],move);
            var q=first(qs,at,at+2000);
            if(q!=null)quotesSeen++;
            var press=pressure(q);
            books.add(id(key),sym,side,q==null?null:DailyZip.ist(q.at()),q==null?null:q.source(),q==null?null:q.age(),
                q==null?null:q.bid(),q==null?null:q.ask(),q==null?null:q.bids(),q==null?null:q.offers(),q==null?null:q.spread(),
                q==null?null:q.l1(),q==null?null:q.depth(),q==null?null:q.total(),press,change(qs,at,q,5),change(qs,at,q,15),change(qs,at,q,30));
            if(Double.isFinite(move)){
                var g=bucket(groups,side+"|"+environment+"|"+press);
                inc(g,"n",1);inc(g,"sum",move);inc(g,"favourable",move>0?1:0);
            }
            if(book&&!paired)continue;
            long target=at;
            if(book&&original!=null&&!kept){
                if(!original.optBoolean("flat")||original.optLong("flatAt")==0||original.optLong("filled")==0||
                    original.optBoolean("short")||original.optBoolean("risk")){skip(key,sym,side,"NO_CONFIRMED_FLAT");continue;}
                target=Math.max(at,original.optLong("flatAt"));
            }
            if(!Rules.start(posted)||!Rules.start(at)||at<posted||target-posted>Ticket.ALERT_AGE){
                skip(key,sym,side,"OUTSIDE_LIVE_WINDOW");continue;
            }
            long cutoff=stamp(day,EXIT);
            var stop=exitByEntry.get(key);
            long until=stop==null?cutoff:Math.min(cutoff,stop.optLong("at",cutoff));
            double cap=leg!=null?leg.optDouble("cap",0):a.optDouble("study_cap",0);
            if(cap<=0){skip(key,sym,side,"NO_CAPTURED_BUDGET");continue;}
            double tick=leg!=null?leg.optDouble("tick",0):a.optDouble("study_tick",0);
            var setup=new Setup(target,until,until<cutoff,bearish,cap,tick,
                book?0:a.optDouble("low",0),book?0:a.optDouble("high",0),x[26],x[12],x[44],
                q!=null&&(!Double.isFinite(q.dayPct())||q.permittedShort())&&
                (original==null||!original.has("sellVetoPct"))&&!why.contains(ShortRule.LIMIT),qs,s,
                (leg==null?a:leg).optInt("trailStartBps",StepStop.ARM));
            replay(key,sym,side,setup,book);
        }
    }

    void skip(String key,String sym,String side,String why){
        cases.add(id(key),sym,side,"CURRENT",why,"",null,null,null,null,null,null,null,null,null,null,null);
    }
    void replay(String key,String sym,String side,Setup setup,boolean book)throws Exception{
        Result base=simulate(setup,"CURRENT");
        for(String name:CASES){
            Result test=name.equals("CURRENT")?base:simulate(setup,name);
            boolean filter=test.status().equals("FILTERED");
            boolean paired=base.usable()&&(test.usable()||filter);
            double diff=paired?(filter?0:test.net())-base.net():NA;
            cases.add(id(key),sym,side,name,test.status(),test.basis(),test.ambiguous(),time(test.entryAt()),test.price(),
                time(test.quantity()),test.armPct(),test.hardPct(),time(test.exitAt()),test.exit(),test.fees(),test.net(),diff);
            if(paired){
                if(test==base)approaches++;
                pair(side,name,base.net(),filter?0:test.net(),filter);
            }
        }
        if(book){
            cases.add(id(key),sym,side,"EXIT_ONLY","NO_NEW_SHORT","INCREMENTAL",false,null,null,null,null,null,null,null,0,0,
                base.usable()?-base.net():null);
            if(base.usable())pair(side,"EXIT_ONLY",base.net(),0,true);
        }
    }
    void pair(String side,String name,double original,double alternative,boolean filtered)throws Exception{
        var item=bucket(comparisons,side+"|"+name);
        inc(item,"n",1);inc(item,"taken",filtered?0:1);inc(item,"reference",original);inc(item,"net",alternative);
    }
    static Set<String> keys(JSONObject data){
        Set<String> all=new TreeSet<>();Iterator<String> it=data.keys();while(it.hasNext())all.add(it.next());return all;
    }
    void aggregate(JSONObject data,String period)throws Exception{
        var rows=data.getJSONObject("pairs");
        for(String k:keys(rows)){
            var g=rows.getJSONObject(k);var labels=k.split("\\|");
            variants.add(period,labels[0],labels[1],g.getInt("days"),g.getInt("n"),g.getInt("taken"),g.getInt("n")-g.getInt("taken"),
                g.getDouble("net"),g.getDouble("reference"),g.getDouble("net")-g.getDouble("reference"));
        }
        rows=data.getJSONObject("conditions");
        for(String k:keys(rows)){
            var g=rows.getJSONObject(k);var parts=k.split("\\|");
            conditions.add(period,parts[0],parts[1],parts[2],g.getInt("days"),g.getInt("n"),g.getDouble("sum")/g.getInt("n"),g.getInt("favourable"));
        }
    }
    static String latency(List<Long> delays){
        if(delays.isEmpty())return "No verified timing";
        Collections.sort(delays);int n=delays.size();
        double median=(delays.get(n/2)+delays.get((n-1)/2))/2.;
        return fmt("%.0f ms median, %d ms p95 (%d)",median,delays.get((int)Math.ceil(n*.95)-1),n);
    }
    void describe()throws Exception{
        partial=missingMinutes>0||quotesSeen<studied||unresolved>0||unverified>0||mismatches>0||open>0||
            offlineHealth>0||maxGap>600000||unknownGroups>0||logs.dropped.get()>0;
        headline=!completeDay?"Interim review":mismatches+open>0?"Check Groww":partial?"Review with gaps":"Daily review";
        StringBuilder text=new StringBuilder(headline+" · "+day+" IST\n");
        text.append(fmt("%d eligible alerts · %d closed live trades · %d pending or unresolved in this app\n",studied,settled,open+unresolved));
        if(!lastBrokerCheck.isEmpty())text.append("Last Multify stock check · ").append(lastBrokerCheck).append("\n");
        if(!firstBlock.isEmpty())text.append("First order to review at that check · ").append(firstBlock).append("\n");
        if(c.real.loss.locked(day))text.append("The ₹2,000 real daily loss lock triggered. Verify all app positions in Groww.\n");
        if(c.db.prefs.contains("paperLoss."+day))text.append("The simulation daily loss lock triggered.\n");
        if(mismatches+open>0)text.append("Check positions, pending orders and stops directly in Groww now.\n");
        if(settled>0){
            text.append(fmt("Closed gross ₹%.2f · estimated costs ₹%.2f · estimated net ₹%.2f\n",gross,estimatedCharges,gross-estimatedCharges));
            long fees=store.charges(day);
            if(fees>=0&&unverified+open+mismatches==0)text.append(fmt("Net using entered charges ₹%.2f\n",gross-fees/100.));
            else text.append(fees<0?"Check charges against your contract note.\n":"Verify broker records before applying entered charges.\n");
        }
        text.append("\nExecution\n");
        text.append("Android post to receipt · ").append(latency(captureTimes)).append('\n');
        text.append("Receipt to entry sent · ").append(latency(sendTimes)).append('\n');
        text.append("Receipt to first observed fill · ").append(latency(fillTimes)).append('\n');
        text.append("First trail to confirmation · ").append(latency(trailTimes)).append('\n');
        if(preQuotes>0)text.append(fmt("Entry cost vs first quote before submission ₹%+.2f across %d observations. Positive is worse.\n",adverseINR,preQuotes));
        text.append("\nAlert review\n").append(fmt("%d explained skips or exits · %d execution issues to review · %d uncertain\n",explained,missed,unresolved));
        if(!reasons.isEmpty())text.append(reasons.toString().replace("{","").replace("}","").replace("_"," ").replace("=","  ")).append('\n');
        for(String issue:followUp)text.append(issue).append('\n');
        if(missed+unresolved>0)text.append("Check alert_audit.csv and timings.csv for the affected stocks. Never replay a missed order automatically.\n");
        text.append(fmt("%d listener samples · %d disconnected · longest gap %.1f min\n",observedHealth,offlineHealth,maxGap/60000.));
        if(maxGap>600000||offlineHealth>0)text.append("Coverage uncertain. Compare against Multify's notification history.\n");
        text.append("\nPositions and market\n").append(fmt("Peak simultaneous live stocks %d\n",concurrent));
        if(peakSector>0)text.append(fmt("Peak shared sector %s at %.1f%% of gross entry value\n",biggest,peakSector));
        text.append(fmt("%d unmapped alerts · %d of %d with fresh depth · %d with incomplete bars\n",unknownGroups,quotesSeen,studied,missingMinutes));
        text.append(fmt("%d app orders matched · %d checks unavailable · %d mismatches or open orders\n",matched,unverified,mismatches));
        if(unverified>0)text.append("Use the original Groww account on the registered network and save the ZIP again after close.\n");
        text.append("\nStrategy comparison\n").append(fmt("%d baseline replays with usable paths today. Values are hypothetical.\n",approaches));
        text.append(fmt("Across %d reviewed sessions · %d alerts · %d real trades closed\n",
            cumulative.optInt("days"),cumulative.optInt("studied"),cumulative.optInt("settled")));
        var pairs=cumulative.getJSONObject("pairs");int lines=0;
        for(String key:keys(pairs)){
            if(key.endsWith("|CURRENT"))continue;
            JSONObject p=pairs.getJSONObject(key);
            text.append(fmt("%s  %d pairs on %d days · ₹%+.2f vs baseline\n",key.replace("|"," · ").replace("_"," "),
                p.getInt("n"),p.getInt("days"),p.getDouble("net")-p.getDouble("reference")));
            lines++;
        }
        if(lines==0)text.append("Insufficient matched observations. Keep recording fresh quotes.\n");
        var samples=cumulative.getJSONObject("conditions");
        if(samples.length()>0)text.append("\nFive-minute movement by market and order book\n");
        for(String key:keys(samples)){
            JSONObject g=samples.getJSONObject(key);
            text.append(fmt("%s  %+.2f%% over %d samples on %d days\n",key.replace("|"," · ").replace("_"," "),
                g.getDouble("sum")/g.getInt("n"),g.getInt("n"),g.getInt("days")));
        }
        text.append("\nReview repeated patterns on later, unseen days. The study never changes orders or live settings.");
        report=text.toString();
    }
    void write(DailyZip out)throws Exception{
        out.start("daily_review.txt");out.line(report);out.end();
        out.start("study_summary.json");out.line(new JSONObject().put("through_ist",day).put("status",headline)
            .put("today",stats).put("cumulative_including_today",cumulative).toString(2));out.end();
        for(var e:files.entrySet()){
            out.start(e.getKey());var t=e.getValue();out.line(String.join(",",t.header));
            for(var row:t.rows)out.csv(row);
            out.end();
        }
    }
}
