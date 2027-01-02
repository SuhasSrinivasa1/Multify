package com.multify.intraday;

import android.database.Cursor;
import java.util.*;
import java.time.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import org.json.*;
import static com.multify.intraday.MarketStudy.*;

/** Export only the selected IST day. Never serialize the preferences, database or Android notification. */
final class DailyZip {
    private final MarketLogs logs;
    private final Collector c;
    final String day,status;
    boolean reviewOnline;
    String reviewStatus="Review unavailable";
    final List<JSONObject> alerts;
    final Map<String,Series> market=new LinkedHashMap<>();
    private final Map<String,String> modes=new HashMap<>();
    private final Map<String,Set<Integer>> picks=new HashMap<>();
    private final List<Point> points=new ArrayList<>();
    private final Map<Integer,Frame> frames=new HashMap<>();
    private final long asof;
    int count,complete,usable,live,quotes,sys,changes,samples,sim,available,health,connected,peersWithData;
    ZipOutputStream zip;BufferedWriter writer;
    record Point(String key,String id,String group,String symbol,int cutoff,int first){}
    DailyZip(MarketLogs logs,String day,List<JSONObject> alerts,String status){
        this.logs=logs;this.day=day;this.alerts=alerts;this.status=status;c=logs.c;asof=c.now();
    }
    String summary(){
        if(count==0)return "ZIP saved · "+reviewStatus+" · no eligible calls · "+peersWithData+" basket stocks with data";
        return "ZIP saved · "+reviewStatus+" · "+alerts.size()+" alerts · "+complete+" of "+count+" calls have full-day minute data"+
            (complete<count?". Reconnect after close and save again for missing prices.":"");
    }
    void start(String name)throws Exception{
        zip.putNextEntry(new ZipEntry(name));writer=new BufferedWriter(new OutputStreamWriter(zip,StandardCharsets.UTF_8));
    }
    void end()throws Exception{writer.flush();zip.closeEntry();}
    void line(Object v)throws Exception{writer.write(v.toString());writer.write('\n');}
    static String cell(Object v){
        if(v==null||v==JSONObject.NULL)return "";
        if(v instanceof Number n)return Double.isFinite(n.doubleValue())?n.toString():"";
        String s=v.toString().replace('\r',' ').replace('\n',' ').replace('\t',' ');
        if(!s.trim().isEmpty()&&"=+-@".indexOf(s.trim().charAt(0))>=0)s="'"+s;
        return "\""+s.replace("\"","\"\"")+"\"";
    }
    void csv(Object... fields)throws Exception{
        boolean first=true;
        for(Object f:fields){if(!first)writer.write(',');writer.write(cell(f));first=false;}
        writer.write('\n');
    }
    static String ist(long t){return Rules.time(t).toOffsetDateTime().toString();}
    static String sid(String id){return id.isEmpty()?"":"E"+id;}
    void audit()throws Exception{
        start("activity.jsonl");
        try(Cursor cursor=logs.book.events(day)){
            while(cursor.moveToNext()){
                String type=cursor.getString(2);long at=cursor.getLong(1);
                if(at>asof)continue;
                JSONObject data=new JSONObject(cursor.getString(3));
                if(type.equals("QUOTE")){quotes++;continue;}
                if(type.equals("CONTEXT"))modes.put(data.optString("event"),data.optString("mode"));
                if(type.equals("BROKER")){changes++;data=LogBook.trade(data.has("pending_change")?data.put("amend",data.opt("pending_change")):data);}
                else if(type.equals("HEALTH")){
                    data=LogBook.select(data,"listener_connected groww_session_on_network mode diagnostic_drops feed_state feed_retries");
                    health++;if(data.optBoolean("listener_connected"))connected++;
                }
                else if(type.equals("SYSTEM"))data=LogBook.select(data,"category message");
                else if(type.equals("HTTP"))data=LogBook.select(data,"operation status duration_ms");
                else if(type.equals("CONTEXT"))data=LogBook.select(data,"event mode fresh");
                else continue;
                data.put("log_seq",cursor.getLong(0)).put("at",at).put("kind",type);
                line(data);sys++;
            }
        }
        end();
        start("timings.csv");
        csv("event_key","symbol","action","stage","source","step_bps","trigger","origin_ms","phone_ms","elapsed_ms","http_status");
        try(Cursor cursor=logs.book.events(day)){
            while(cursor.moveToNext()){
                long at=cursor.getLong(1);
                if(at>asof||!"TIMING".equals(cursor.getString(2)))continue;
                JSONObject d=new JSONObject(cursor.getString(3));
                csv(sid(d.optString("event")),d.opt("symbol"),d.opt("action"),d.opt("stage"),d.opt("source"),
                    d.opt("bps"),d.opt("trigger"),d.opt("origin"),at,d.opt("elapsed_ms"),d.opt("http"));
            }
        }
        end();
        start("quotes.jsonl");
        try(Cursor cursor=logs.book.events(day)){
            while(cursor.moveToNext()){
                if(!"QUOTE".equals(cursor.getString(2))||cursor.getLong(1)>asof)continue;
                var row=new JSONObject(cursor.getString(3));
                JSONObject clean=LogBook.select(row,"symbol source event "+LogBook.SNAPSHOT+
                    " ohlc_open ohlc_high ohlc_low ohlc_close mid spread_bps microprice l1_imbalance book_imbalance buy_levels sell_levels buy_top5 sell_top5 depth_imbalance"+
                    " vs_average_price_pct vs_week_52_high_pct vs_week_52_low_pct vs_upper_circuit_limit_pct vs_lower_circuit_limit_pct");
                long at=cursor.getLong(1);clean.put("at",at);
                long stamp=FeedWire.priceStamp(clean);
                if(stamp>0)clean.put("quote_age_ms",at-stamp);
                line(clean);
            }
        }
        end();
        start("decisions.jsonl");
        try(Cursor cursor=c.db.getReadableDatabase().rawQuery("SELECT body FROM journal WHERE at>=? AND at<? "+
                "AND kind IN ('OBS','FAULT','SAMPLE','LIVE') ORDER BY rowid",LogBook.bounds(day))){
            while(cursor.moveToNext()){
                JSONObject r=new JSONObject(cursor.getString(0));
                if(r.optLong("at")>asof)continue;
                line(LogBook.select(r,"kind id link at symbol op result reason retryUntil parent actions budget arm trail hard tick allow lastTrade networkMs signalAge bid ask bidQty askQty ltp volume"));
                samples++;
            }
        }
        end();
    }
    void signals()throws Exception{
        start("signals.csv");
        csv("event_key","post_ist","received_ist","post_ms","received_ms","lag_ms","symbol","alert","state","mode","low","high","target","suggested_stop","exit_indication","decision","decision_ms","delay_ms","actions","eligible_for_study","trail_start_pct");
        for(var e:alerts){
            String id=e.optString("id"),sym=e.optString("symbol"),kind=e.optString("type");
            long at=e.optLong("at"),post=e.optLong("post");var outcome=c.db.action(id);
            String decision="";long decided=0;
            if(outcome!=null){
                decision=outcome.optString("result",outcome.optString("reason",outcome.optString("op")));
                decided=outcome.optLong("at");
                if("LIVE".equals(outcome.optString("kind"))){
                    decision=c.real.ledger.getString("outcome."+id,decision);
                    decided=c.real.ledger.getLong("decision."+id,decided);
                }
            }
            boolean study=LogBook.candidate(e)&&post>0&&day.equals(Rules.day(post))&&minute(Math.min(at,post))>=0&&minute(at)<LENGTH;
            if(study){
                int t=minute(Math.min(at,post)),first=minute(at)+1;
                points.add(new Point(sid(id),id,"ALERT",sym,t,first));
                if(!kind.equals("BOOK_PROFIT"))picks.computeIfAbsent(sym,k->new HashSet<>()).add(t);
                for(String p:PEERS)if(!sym.equals(p))points.add(new Point(sid(id)+"_"+p,id,"COMPARISON",p,t,first));
                count++;
            }
            csv(sid(id),post>0?ist(post):"",ist(at),post,at,e.opt("lag"),sym,kind,e.opt("state"),modes.get(id),
                positive(e,"low"),positive(e,"high"),positive(e,"target"),positive(e,"sl"),positive(e,"exit"),
                decision,decided>0?decided:null,decided>0?decided-at:null,e.opt("actions"),study,e.optInt("trailStartBps",StepStop.ARM)/100.);
        }
        end();
    }
    static Object positive(JSONObject a,String k){return a.optDouble(k,0)>0?a.opt(k):null;}
    void positions()throws Exception{
        start("live_positions.jsonl");
        for(var it:c.real.ledger.getAll().entrySet())if(it.getKey().startsWith("leg.")||it.getKey().startsWith("history."+day+".")){
            var x=new JSONObject((String)it.getValue());
            if(day.equals(x.optString("day"))){line(LogBook.trade(x));live++;}
        }
        end();
        start("simulated_positions.csv");
        csv("campaign","symbol","side","leg","qty","entry_ms","entry","stop","trail_active","first_trail_ms","exit_ms","exit","reason","mfe_pct","mae_pct","gross","estimated_net","trail_start_pct");
        List<ShadowEngine.Position> rows;
        synchronized(c.db){rows=new ArrayList<>(c.db.engine(true).positions());}
        for(var p:rows)if(day.equals(Rules.day(p.enteredAt))){
            boolean done=p.closed()&&p.reason()!=ShadowEngine.Exit.UNRESOLVED;
            csv(p.campaign,p.symbol,p.side,p.leg,p.qty,p.enteredAt,p.entry,p.stop(),p.armed(),p.activation>0?p.activation:null,
                p.exitedAt()>0?p.exitedAt():null,done?p.exitPrice():null,p.reason(),p.mfe*100,p.mae*100,done?p.gross():null,done?p.net():null,p.ladder==null?p.plan.arm()*100:p.ladder.startBps/100.);
            sim++;
        }
        end();
    }
    void bars()throws Exception{
        start("coverage.csv");csv("symbol","requested_as","bars","session_bars","last_request_ist","status","first_ist","last_ist");
        var work=LogBook.universe(alerts);
        for(String s:PROXY)if(logs.book.cache(day,s).at()>0)work.add(s);
        for(String symbol:work){
            var prev=logs.book.cache(day,symbol);Series s=prev.data();market.put(symbol,s);
            int first=LENGTH,last=-1;
            for(int i=0;i<LENGTH;i++)if(s.bars[i]!=null){first=Math.min(first,i);last=i;}
            String source=Arrays.asList(INDEX).contains(symbol)?"INDEX":Arrays.asList(PROXY).contains(symbol)?"ETF":
                Arrays.asList(PEERS).contains(symbol)?"BASKET":"SIGNAL";
            if(source.equals("BASKET")&&s.count>0)peersWithData++;
            csv(symbol,source,s.count,LENGTH,prev.at()>0?ist(prev.at()):"",prev.status(),
                first<LENGTH?ist(stamp(day,first)):"",last>=0?ist(stamp(day,last)):"");
        }
        end();
        start("minutes.csv");csv("symbol","open_ist","open_ms","open","high","low","close","volume");
        for(var row:market.entrySet())for(int k=0;k<LENGTH;k++){
            Bar b=row.getValue().bars[k];if(b==null)continue;
            long at=stamp(day,k);csv(row.getKey(),ist(at),at,b.o(),b.h(),b.l(),b.c(),b.v());
        }
        end();
    }
    void observations()throws Exception{
        if(count>0||peersWithData>0){
            LinkedHashSet<String> names=new LinkedHashSet<>(Arrays.asList(PEERS));
            for(var p:points)if(p.group.equals("ALERT"))names.add(p.symbol);
            for(int t=0;t<EXIT&&stamp(day,t)<=asof;t+=15)for(String sym:names)
                points.add(new Point("T"+t+"_"+sym,"","CLOCK",sym,t,t+1));
        }
        start("features.csv");
        line("sample_key,event_key,group,symbol,cutoff_ist,nifty_source,bank_source,basket_size,release_same_minute,available_fields,"+String.join(",",NAMES));
        for(var p:points){
            Frame m=frames.computeIfAbsent(p.cutoff,k->new Frame(day,k,market));
            Series s=market.getOrDefault(p.symbol,EMPTY);double[] x=features(s,m);
            if(p.group.equals("ALERT")){
                if(s.count==LENGTH)complete++;
                if(Double.isFinite(x[2]))usable++;
            }
            int n=0;for(double f:x)if(Double.isFinite(f))n++;
            Object[] fields=new Object[10+x.length];Object[] keys={p.key,sid(p.id),p.group,p.symbol,ist(stamp(day,p.cutoff)),m.index,m.bank,
                m.peers,picks.getOrDefault(p.symbol,Collections.emptySet()).contains(p.cutoff),n};
            System.arraycopy(keys,0,fields,0,keys.length);
            for(int i=0;i<x.length;i++)fields[10+i]=x[i];
            csv(fields);
        }
        end();
        start("outcomes.csv");
        csv("sample_key","symbol","start_ist","horizon","minutes","status","reference_open","last_close","long_pct","short_pct","long_mfe_pct","long_mae_pct","short_mfe_pct","short_mae_pct");
        for(var p:points){
            Series s=market.getOrDefault(p.symbol,EMPTY);
            for(int n:new int[]{1,3,5,10,15,30,60,-1}){
                int length=n<0?EXIT-p.first:n;
                if(length<1||p.first+length>LENGTH)continue;
                Outcome y=forward(s,p.first,length);
                if(y!=null)available++;
                csv(p.key,p.symbol,ist(stamp(day,p.first)),n<0?"TO_1510":n+"M",length,y==null?"MISSING":"OK",
                    y==null?null:y.open(),y==null?null:y.last(),y==null?null:y.gain(),y==null?null:-y.gain(),
                    y==null?null:y.high(),y==null?null:y.low(),y==null?null:-y.low(),y==null?null:-y.high());
            }
        }
        end();
    }

    void write(OutputStream target)throws Exception{
        try(ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(target))){
            zip=z;zip.setLevel(3);
            audit();signals();positions();bars();observations();
            var lab=new PatternExport(logs,this,asof);
            try{lab.prepare();}catch(Exception ex){lab.status="ERROR";logs.dropped.incrementAndGet();}
            lab.write();
            DayReview review=null;
            try{
                review=new DayReview(logs,day,alerts);
                review.run(reviewOnline);reviewStatus=review.headline;
            }catch(Exception failed){review=null;}
            if(review!=null)review.write(this);
            else{start("daily_review.txt");line("Study incomplete. Retry after close. Original logs included.");end();}
            start("manifest.json");
            line(new JSONObject().put("format","multify-log-3.9.1").put("date_ist",day).put("timezone","Asia/Kolkata")
                .put("pattern_model",PatternLab.VERSION).put("strategy_study",lab.status)
                .put("idle_predictions",lab.forecasts).put("idle_abstentions",lab.abstained).put("observed_paid_matches",lab.matches)
                .put("target_net_win_pct",80).put("verified_provider_strategy_count",JSONObject.NULL)
                .put("feature_count",NAMES.length).put("review_status",reviewStatus).put("export_started",ist(asof)).put("history_check",status).put("alert_count",alerts.size())
                .put("studied_alerts",count).put("alerts_with_prior_close",usable).put("alerts_with_full_session",complete)
                .put("sample_rows",points.size()).put("features",new JSONArray(Arrays.asList(NAMES)))
                .put("basket",new JSONArray(Arrays.asList(PEERS))).put("measured_horizons",available)
                .put("health_samples",health).put("listener_connected_samples",connected).put("basket_stocks_with_data",peersWithData)
                .put("activity_rows",sys).put("live_legs",live).put("broker_checkpoints",changes)
                .put("simulated_legs",sim).put("quote_rows",quotes).put("decision_rows",samples)
                .put("diagnostic_drops_since_launch",logs.dropped.get())
                .put("long_product","CNC").put("delivery_protection","GTT").put("short_product","MIS")
                .put("full_budget_per_order",true).put("max_short_entries_per_release",1)
                .put("short_on_buy",false).put("short_on_sell_at_export",c.db.actions().on(Actions.POST))
                .put("daily_loss_limit_inr",2000).put("daily_full_size_only",true)
                .put("real_daily_lock",c.real.loss.locked(day)).put("paper_daily_lock",c.db.prefs.contains("paperLoss."+day))
                .put("real_lock_net_paise",c.real.ledger.contains(LiveRisk.key(day))?c.real.ledger.getLong(LiveRisk.key(day),0):JSONObject.NULL)
                .put("max_short_day_gain_pct",3).put("stop_pct",2).put("trail_activation_pct",c.db.trailStartBps()/100.).put("trail_setting_as_of","export").put("step_pct",0.10).toString(2));
            end();start("README.txt");line(GUIDE);end();
        }
    }
    static final String GUIDE="""
        Multify 3.9.1 daily research log
        Times are IST or Unix milliseconds. Use date_ist and sample_key to join and deduplicate repeated exports.
        These files contain prices, quantities and trade results. Share only where appropriate.

        Start with daily_review.txt and study_summary.json. The latter includes anonymous totals through this date.
        execution_quality.csv uses the first fresh ask for BUY and bid for SELL within 2 seconds of receipt.
        Compare against the worse edge of an entry range. Positive slippage is adverse. A late quote cannot measure entry cost.
        A limit is an instruction price. Phone confirmation and Groww trade timestamps are different observations.
        protection_latency.csv reports first stop and trail timing when confirmed on the phone.
        alert_audit.csv separates rule skips, uncertain outcomes, technical issues and disabled or simulated sessions.
        A silent or disconnected phone cannot identify alerts never delivered. Check the original notification history.
        sector_exposure.csv reconstructs gross concurrent entry value from available checkpoints and distinguishes paper trades.
        Groups are dated Nifty industry labels where available. Indicative fallbacks are labelled. UNKNOWN means incomplete coverage.
        book_pressure.csv uses the first available post-alert depth and later midpoint changes. Pressure uses +/-0.15 L1 imbalance.
        market_regimes.csv uses earlier complete bars. UP requires Nifty +0.10% over 5 minutes and 60% positive sample breadth.
        DOWN uses -0.10% and 40%. The rest are MIXED or INSUFFICIENT. These labels are descriptive only.
        strategy_replay.csv treats each opportunity independently. CURRENT uses the recorded first step, a 2% initial stop and 0.10% increments.
        trail_start_pct on each signal or position is the first profit step. Broker trailStartBps is in basis points.
        The manifest shows the setting at export. Older positions without a recorded start use 0.30%.
        WAIT needs a usable quote within two seconds of the target. Longer waits are research only, outside the live alert deadline.
        Momentum uses the same direction for the Nifty five-minute change and the stock excess return. Book pressure uses L1.
        ATR_STOP uses 1.5 times prior 14-minute ATR as a percentage, bounded from 0.5% to 2%. Trail variants change activation only.
        EXIT_ONLY skips the incremental post-SELL short. Without live flat evidence paper comparisons assume an immediate exit.
        Entries require an executable side, sufficient displayed size and the alert price range guard. Shorts require a verified day move.
        Models use observed quotes and completed minute bars. Missing data, ambiguous paths and filters have distinct labels.
        No actual fills, exchange queue, slippage on stop limits, available margin or portfolio daily lock are simulated.
        paired_comparisons.csv excludes missing or ambiguous paths. A filtered trade contributes zero on a matched baseline.
        condition_summary.csv shows subsequent five-minute directional movement before fees. Use separate days for validation.
        broker_reconciliation.csv reads order details and fills for app orders. NET checks NSE MIS and NET_CNC checks delivery separately. GTT checks trigger terms, never assumes a sale.
        daily_costs.csv shows estimated charges separately from an optional user-entered contract note total for app trades only.
        A matching order never verifies taxes or fees. Inspect open or unmatched records in Groww.
        Refresh replaces a local day. Historical exports use only earlier sessions and the selected date.

        signals.csv includes all captured Multify notifications, including skipped, stale, repeated and recovered alerts.
        RELEASE can only open a delivery long. A protective GTT sell is an exit.
        SHORT_OBSERVATION is a bearish SELL. Matching BOOK_PROFIT can open an MIS short for a delivery trade or cover a direct short.
        Analyse those three groups separately. Delay is time to the recorded decision, which can follow several checks.
        Prices and suggested stops in the original alert are separate from the execution rules.
        The CSV event_key is E followed by the local signal ID. JSONL event and link use the bare local ID.
        Decisions use event-, skip-, post- and pass- prefixes. Campaigns use the entry decision ID.
        timings.csv measures phone time from the alert, recorded fill, exit decision or executable price update.
        REQUEST starts transport. BODY_WRITTEN marks local submission. RESPONSE records the HTTP result.
        CONFIRMED marks an observed fill, a verified stop or a verified flat position. An entry fill can be partial.
        For TRAIL, step_bps 50 means +0.50%. Look at STREAM and fallback REST separately.
        A coalesced jump uses the newest step time. firstTrailAt on the broker record preserves the first crossing.
        ORDER_CHECK covers Multify stocks only. ORDER_BLOCK records conflicts for those stocks.
        STOCK_SKIP records a conflict before entry. Unrelated personal orders and holdings are excluded.
        activity.jsonl contains mode, warnings, HTTP timing and broker checkpoints. sentE/A/S/X are intent times. E is the first entry and A identifies additions to legacy positions.
        E means entry, S protection, X exit. A request alone never proves a fill. Timestamps are phone observations.
        SHORT_BLOCK records skipped real shorts. entryDayPct is the day move at entry when available.
        New shorts require a known day change of +3% or less. Compare skipped signals in outcomes.csv.
        desired and confirmed stops may differ. The current state is in live_positions.jsonl.
        Confirm closed results only for flat, non-archived positions with filled shares. Gross excludes fees.
        decisions.jsonl contains the simulation journal, decisions, diagnostics and quote observations.
        simulated_positions.csv is separate from the real ledger. Estimated net uses the app's existing fee model.
        quotes.jsonl contains numeric market snapshots, sampled up to once a second per source and symbol.
        STREAM_AUTH records only the response layout and whether an order topic was usable.
        STREAM_CHECK is a read-only test. HANDSHAKE_OK verifies the connection. FRESH_DEPTH verifies one stock.
        STREAM_STAGE identifies a rejected response, quiet book, socket failure or fresh update. FEED records changes.
        PRICE_CHECK records data age and elapsed account time. PREFLIGHT_REFRESH restarts reads under the original alert expiry.
        book_time is the streamed bid and ask timestamp. last_trade_time comes from the REST trade record.
        REST and STREAM are observed data. ALERT_READ is a supplemental request. Compare at with post_ms.
        Quotes received later, including depth, may reflect reaction to the recommendation. Exclude them from a pre-alert model.
        HEALTH records sample the Android listener and session about every five minutes while the process can run.
        Missing or disconnected samples indicate uncertain coverage. Zero captured calls cannot prove no calls were issued.
        A quiet day can still have CLOCK comparison data. Never infer an absence of recommendations from these rows.
        No raw notification text, session values, account number, broker order IDs or static IP are included.

        Background study v1 is read-only. Its scores and predictions never affect live orders.
        It uses the fixed basket and symbols already observed in eligible paid alerts. No full-market coverage is implied.
        With a verified session the worker rotates requests one at a time while the process runs. It defers for active
        app trades, preflight, recovery, new notifications, other priority tasks and missing session data. Check
        activity.jsonl for IDLE_STUDY. Re-export after close when idle if the study was deferred.
        idle_predictions.jsonl freezes the timestamp, 200 inputs in manifest order, source indices, regime, pattern and
        side before entry. Null means unavailable. Slots for the same symbol are at least ten minutes apart.
        For a long, BREAKOUT closes above the previous 15-bar high. CONTINUATION has a five-minute return >=0.20%,
        price above day VWAP and location in the upper 35% of the range. REVERSAL has <=-0.20% over five minutes
        and a positive last minute. PULLBACK is above VWAP with a negative five-minute and positive one-minute return.
        DIVERGENCE beats a falling Nifty by >=0.15 percentage points over five minutes. Shorts mirror these tests.
        First match in this order wins per side. Conflicting sides, missing core inputs and no match mean abstain.
        Regime uses the index five-minute move (UP >=0.10%, DOWN <=-0.10%, otherwise SIDEWAYS) and basket breadth
        (BROAD >=60%, WEAK <=40%, MIXED in between, NO_BREADTH for fewer than six stocks).
        strategy_tags.csv labels reconstructed alerts and controls using pre-post bars, linked by features.csv key.
        strategy_count.csv counts distinct hypotheses matched per source. Multify's actual model count remains unknown.
        PAID_BUY and DIRECT_SHORT describe fresh releases. POST_EXIT_SHORT models a short after a matching long's
        Book Profit. CONTROL rows exclude other calls in the same minute. Keep each source and side separate.
        positive_long.csv and positive_short.csv contain only strictly positive modeled results, excluding controls.
        A prediction or receipt starts at the next full minute open. Exit at the fifth close by 15:10 IST.
        The measurement assumes INR 20,000, whole shares, adverse 5 bps per side and estimated intraday charges.
        This is a fixed comparison, independent of delivery costs, stops, saved budget or actual execution.
        strategy_scorecard.csv includes every directional trial, with unresolved, flat and losing counts.
        Net win rate divides wins by all scored cases. Samples can be correlated. Wilson intervals are descriptive.
        The prior 60 calendar days screen uses earlier idle checks only, by pattern, regime and side. It needs
        50 scored trials over 10 days, no missing outcomes, positive total net and a 95% Wilson lower bound >=80%.
        This is a research target. No selection rule is promoted. Listener-on forecasts with five elapsed minutes
        are compared to the first fresh paid release posted after prediction and received within five minutes.
        An unobserved alert is unknown. Listener continuity is not guaranteed. These counts measure agreement
        with captured calls separately from profitability. ABSTAIN rows never count as profitable predictions.

        minutes.csv contains available NSE minute OHLCV with bar opening timestamps. coverage.csv shows gaps.
        features.csv contains exactly 200 measurement columns following the first 10 identity and quality columns.
        Fields 51 to 170 use 3, 5, 10, 15, 20 and 30-minute stock windows. Changes use the preceding close.
        Upside and downside RMS use the positive and negative parts of minute close returns. True ranges use
        the previous close. Wick and absolute body distances use each open. Mean gap is absolute open vs prior close.
        Signed volume uses candle direction. HHI sums squared minute volume shares. Late volume is the last floor(n/2)
        bars. Value uses typical price times volume. Drawdown and rebound use running closes from the first open.
        Runs count consecutive green or red bars. Fields 171 to 200 use 3, 10 and 30-minute benchmarks and relative
        measures. Basket rank is the percent below the stock plus half the percent tied, with at least six peers.
        ALERT is the notified stock. COMPARISON is another stock from the fixed 12-name basket at the same time.
        CLOCK is a 15-minute grid for the basket and that day's alerted names. For an unbiased time baseline use only the
        fixed basket. The day's alerted symbols are selected after the fact. A control is not a verified non-recommendation.
        release_same_minute flags overlaps with a recorded bullish or bearish release. Never treat it as a predictor.
        Basket breadth describes this sample only. For overlapping events deduplicate by symbol and time or group by alert.
        Use separate trading days for training and testing. Check missed alerts, coverage, actual costs and slippage.
        Observational associations cannot establish Multify's private formula or predict future profitability.

        Features use only completed 1-minute bars ending by the earlier of notification post and receipt, rounded down.
        Historical candles can be revised. They reconstruct context and do not prove the data was available to the phone then.
        Blank values mean insufficient bars, missing values or a zero denominator. No interpolation or cross-day carry.
        The first column is minutes since 09:15. ISO weekdays start at Monday = 1. Prices are INR. Volume is in shares.
        Returns are percent changes from the first open to the last close of each contiguous window.
        Distances are 100 times (last close / reference minus one). Ranges use high / low minus one.
        Day location ranges from zero at the low to 100 at the high. VWAP uses volume-weighted typical price (H+L+C)/3.
        Volume ratios compare the latest minute or latest five-minute mean to a disjoint prior mean.
        Green bars close above open. SMA uses closes. EMA starts with the first session close and requires the named span.
        RSI14 and ATR14 use simple means of the last 14 changes and true ranges. ATR is a percent of last close.
        Volatility is population deviation of 10 one-minute returns. Body and wick lengths are percentages of bar range.
        Prior 15 excludes the latest bar. Open 15 uses the first completed 15 minutes. Efficiency is signed net change
        divided by absolute close-to-close movement over five bars, starting from the first open, times 100.
        Index and bank source columns label actual tickers. NIFTYBEES and BANKBEES are ETF proxies if index data is missing.
        Excess returns and dispersion are percentage points. Basket statistics require at least six available peers.

        outcomes.csv is exclusively future data. Join by sample_key only after building features.
        The reference price is the next full minute open strictly after receipt or the grid time. Each end uses bar close.
        Long and short returns and favorable/adverse excursions are gross hypothetical percentages without costs,
        order constraints or guarantees. TO_1510 ends at 15:10 IST. Missing bars or unconfirmed positive volume invalidate a horizon.
        Minute highs and lows cannot prove the order of stop and trail hits. Use actual broker records for execution.
        The file is an export-time snapshot. Save again after close for complete data if connected to Groww.
        """;
}
