package com.multify.intraday;

import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.json.*;
import android.content.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import static com.multify.intraday.MarketStudy.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class LogChecks {
    AndroidChecks helper;Collector c;
    final String date="2026-12-30";
    final long when=AndroidChecks.when()+15000;
    final long now=stamp(date,LENGTH+6);
    @Before public void setup()throws Exception{
        helper=new AndroidChecks();helper.init();
        helper.ctx.deleteDatabase("market_log31.db");helper.ctx.deleteDatabase("review35.db");
        helper.ctx.getSharedPreferences("research_fees35",0).edit().clear().commit();
        helper.ctx.getSharedPreferences("live_mis_3",0).edit().clear().commit();
        c=new Collector(helper.ctx,new ReadOnly(helper.ctx),()->now);c.db.init();
    }
    @After public void close(){
        c.logs.close();c.real.lane.shutdownNow();c.lane.shutdownNow();c.reads.shutdownNow();
        c.account.shutdownNow();c.feed.io.shutdownNow();
    }
    static Map<String,String> unzip(byte[] raw)throws Exception{
        Map<String,String> files=new HashMap<>();
        try(ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(raw))){
            for(ZipEntry e;(e=z.getNextEntry())!=null;){
                assertFalse(e.getName().contains("/"));assertNull(files.put(e.getName(),new String(z.readAllBytes(),StandardCharsets.UTF_8)));
            }
        }
        return files;
    }
    Map<String,String> report()throws Exception{
        c.logs.flush();
        var daily=new DailyZip(c.logs,date,LogBook.signals(c.db,date),"TEST");
        var buffer=new ByteArrayOutputStream();daily.write(buffer);return unzip(buffer.toByteArray());
    }
    JSONObject candles(int count)throws Exception{
        JSONArray values=new JSONArray();
        for(int i=0;i<count;i++)values.put(new JSONArray().put(Rules.time(stamp(date,i)).toLocalDateTime().toString())
                .put(100+i).put(102+i).put(99+i).put(101+i).put(200+i));
        return new JSONObject().put("interval_in_minutes",1).put("candles",values);
    }
    @Test public void idleSamplesFreezeBeforeOutcomesAndYieldToPriority()throws Exception{
        close();
        var clock=new java.util.concurrent.atomic.AtomicLong(when);
        c=new Collector(helper.ctx,new ReadOnly(helper.ctx),clock::get);
        var requests=new ArrayList<String>();
        c.logs.source=new StudySource(c){
            boolean ready(){return true;}
            JSONObject idleBars(String symbol,String today,int to)throws Exception{
                requests.add(symbol);
                if(symbol.equals(PEERS[1]))c.real.needsRecovery=true;
                return candles(to+5);
            }
        };
        c.real.armed=true;c.real.starting=true;c.logs.idle.tick();c.real.starting=false;
        c.real.open=List.of(new JSONObject());c.logs.idle.tick();c.real.open=List.of();
        c.real.preflight.add("ABC");c.logs.idle.tick();c.real.preflight.clear();
        c.watching=1;c.logs.idle.tick();c.watching=0;
        c.logs.exporting.set(true);c.logs.idle.tick();c.logs.exporting.set(false);
        assertTrue(requests.isEmpty());
        c.logs.idle.tick();c.logs.idle.tick();c.logs.idle.tick();
        assertEquals(List.of("NIFTY","BANKNIFTY",PEERS[0]),requests);
        var series=c.logs.book.cache(date,PEERS[0]).data();assertEquals(75,series.count);
        var frame=new Frame(date,75,Map.of(INDEX[0],series,INDEX[1],series));
        new IdleStudy(c.logs).freeze(date,PEERS[0],frame,series);
        c.logs.idle.tick();assertTrue(c.real.needsRecovery);
        assertEquals(0,c.logs.book.cache(date,PEERS[1]).data().count);
        c.logs.idle.tick();assertEquals(4,requests.size());
        c.real.needsRecovery=false;
        var full=StudySource.normalize(date,90,candles(90));
        c.logs.idle.settle(date,PEERS[0],full,90,true);
        try(var r=c.logs.book.getReadableDatabase().rawQuery("SELECT side,inputs,net FROM probe_v1",null)){
            assertTrue(r.moveToFirst());assertEquals(1,r.getInt(0));assertTrue(r.isNull(2));
            assertEquals(200,new JSONObject(r.getString(1)).getJSONArray("features").length());assertFalse(r.moveToNext());
        }
        clock.set(stamp(date,81)+100);c.logs.idle.settle(date,PEERS[0],full,81,true);
        c.logs.idle.freeze(date,PEERS[0],new Frame(date,81,Map.of(INDEX[0],full)),full);
        full.bars[80]=new Bar(190,190,1,2,100);c.logs.idle.settle(date,PEERS[0],full,81,true);
        c.real.armed=false;
        var zip=report();
        assertEquals(1,new JSONObject(zip.get("manifest.json")).getInt("idle_predictions"));
        assertEquals(2,zip.get("positive_long.csv").split("\n").length);
        assertEquals(1,zip.get("positive_short.csv").split("\n").length);
        assertTrue(zip.get("idle_predictions.jsonl").contains("CONTINUATION"));
        assertFalse(zip.get("idle_predictions.jsonl").contains("NaN"));
        assertTrue(c.real.ledger.getAll().isEmpty());
        c.logs.alert(new JSONObject().put("at",clock.get()),true,"OFF");
        assertFalse(c.logs.canProbe());clock.addAndGet(46000);assertTrue(c.logs.canProbe());
    }
    @Test public void paidAndExitSignalsStaySeparateAndLossesStayInDenominator()throws Exception{
        helper.capture(c.db,AndroidChecks.BULL,when);
        helper.capture(c.db,AndroidChecks.SELL,when+600000);
        helper.capture(c.db,AndroidChecks.BULL.replace("ABC","XYZ").replace("105","96").replace("97","104"),when+900000);
        helper.capture(c.db,AndroidChecks.SELL.replace("ABC","XYZ"),when+1000000);
        Series s=StudySource.normalize(date,LENGTH,candles(LENGTH));
        for(String symbol:new String[]{"ABC","XYZ","NIFTY"})c.logs.book.put(date,symbol,now,"OK",s);
        var zip=report();String score=zip.get("strategy_scorecard.csv");
        assertTrue(score.contains("DIRECT_SHORT"));assertTrue(score.contains("PAID_BUY"));assertTrue(score.contains("POST_EXIT_SHORT"));
        assertTrue(zip.get("strategy_count.csv").contains("\"POST_EXIT_SHORT\",1,"));
        assertEquals(1,zip.get("positive_short.csv").split("\n").length);
        assertTrue(zip.get("positive_long.csv").contains("ABC"));
        assertTrue(score.contains(",1,1,0,0,0,1,0.0,"));
        assertFalse(zip.get("positive_long.csv").contains("CONTROL_"));
        assertFalse(zip.get("positive_long.csv").contains("XYZ"));
    }
    @Test public void barsUseOnlyClosedMinutesAndSafePaths()throws Exception{
        assertEquals(4,StudySource.normalize(date,4,candles(10)).count);
        var bad=candles(5);bad.getJSONArray("candles").getJSONArray(1).put(3,0);
        var gaps=StudySource.normalize(date,5,bad);assertEquals(4,gaps.count);
        assertFalse(gaps.has(3,3));assertTrue(gaps.has(5,3));
        var a=candles(2);a.getJSONArray("candles").put(a.getJSONArray("candles").get(1));
        try{StudySource.normalize(date,3,a);fail();}catch(IllegalArgumentException expected){}
        assertTrue(StudySource.query("M&M",date,375).endsWith("15:30:00&candle_interval=1minute"));
        assertTrue(StudySource.query("M&M",null,0).endsWith("M%26M"));
        try{StudySource.query("ABC?X=1",date,12);fail();}catch(StudySource.Unavailable expected){}
        assertEquals(stamp(date,0),StudySource.time("2026-12-30T03:45:00Z"));
        assertEquals(stamp(date,0),StudySource.time("2026-12-30 09:15:00"));
    }
    @Test public void dailyExportFiltersDatesAndSecrets()throws Exception{
        c.db.simpleSettings(true,45);
        var alert=helper.capture(c.db,AndroidChecks.BULL,when);
        assertEquals("RELEASE",alert.getString("type"));
        assertEquals(45,alert.getInt("trailStartBps"));c.db.simpleSettings(true,65);
        var malformed=helper.capture(c.db,AndroidChecks.BULL+"\nPRIVATE_FIXTURE",when+1500);
        assertEquals("UNKNOWN",malformed.getString("type"));
        c.logs.alert(alert,true,"OFF");
        helper.capture(c.db,AndroidChecks.SELL,when-86400000);
        helper.capture(c.db,AndroidChecks.BULL,when+1000);
        helper.ctx.getSharedPreferences("local_groww_login",0).edit().putString("saved","PRIVATE_FIXTURE").commit();
        var leg=new JSONObject().put("symbol","ABC").put("day",date).put("event",alert.getString("id"))
            .put("owner","PRIVATE_FIXTURE").put("ref","PRIVATE_FIXTURE").put("idS","PRIVATE_FIXTURE").put("confirmed",98)
            .put("filled",10).put("updated",when+500).put("amend",new JSONObject().put("quantity",10).put("groww_order_id","PRIVATE_FIXTURE"));
        c.real.ledger.edit().putString("leg.PRIVATE_FIXTURE",leg.toString()).commit();
        c.logs.checkpoint(leg.toString());
        var sample=new LiveFlow.Timing("ABC",alert.getString("id"),"TRAIL",when,"STREAM",50,100.50);
        c.logs.timing(sample,"BODY_WRITTEN",when+57,0);
        c.logs.timing(sample,"CONFIRMED",when+187,0);
        JSONObject q=AndroidChecks.quote(when,100,100.05).put("last_price",100.05).put("token","PRIVATE_FIXTURE");
        c.logs.quote("ABC",q,when,"REST");
        Series s=StudySource.normalize(date,LENGTH,candles(LENGTH));
        for(String symbol:LogBook.universe(Arrays.asList(alert)))c.logs.book.put(date,symbol,now,"OK",s);
        var zip=report();
        assertTrue(zip.get("timings.csv").contains("BODY_WRITTEN"));
        assertTrue(zip.get("timings.csv").contains(",57,"));
        assertTrue(zip.get("timings.csv").contains(",187,"));
        assertTrue(zip.containsKey("README.txt"));assertTrue(zip.containsKey("minutes.csv"));
        assertTrue(zip.containsKey("quotes.jsonl"));assertTrue(zip.containsKey("live_positions.jsonl"));
        assertFalse(zip.toString().contains("PRIVATE_FIXTURE"));assertFalse(zip.toString().contains("groww_order_id"));
        var meta=new JSONObject(zip.get("manifest.json"));
        assertEquals(.65,meta.getDouble("trail_activation_pct"),.0001);
        assertTrue(zip.get("signals.csv").contains("trail_start_pct"));
        assertTrue(zip.get("signals.csv").contains(",0.45"));
        assertEquals(3,meta.getInt("alert_count"));assertEquals(1,meta.getInt("studied_alerts"));
        assertEquals(1,meta.getInt("quote_rows"));assertEquals(1,meta.getInt("broker_checkpoints"));
        assertEquals(200,meta.getJSONArray("features").length());assertEquals(1,meta.getInt("alerts_with_full_session"));
        assertTrue(zip.get("features.csv").contains("\"CLOCK\""));assertTrue(zip.get("features.csv").contains("\"COMPARISON\""));
        String[] row=zip.get("features.csv").split("\n")[1].split(",",-1);
        assertEquals(210,row.length);assertEquals("200",row[9]);assertEquals("175.0",row[12]);
        assertTrue(zip.get("outcomes.csv").split("\n")[1].contains("10:31"));
        assertTrue(zip.get("signals.csv").contains("Duplicate update"));assertFalse(zip.get("signals.csv").contains("BOOK_PROFIT"));
        assertTrue(zip.get("activity.jsonl").contains("pending_change"));assertTrue(zip.get("quotes.jsonl").contains("spread_bps"));
    }
    @Test public void offlineRetainsAlertAndMarksMissingData()throws Exception{
        helper.capture(c.db,AndroidChecks.BULL,when);
        assertEquals("OFFLINE_CACHE",c.logs.enrich(date,LogBook.signals(c.db,date),true));
        var zip=report();
        assertTrue(zip.get("signals.csv").contains("ABC"));assertTrue(zip.get("outcomes.csv").contains("MISSING"));
        assertTrue(zip.get("coverage.csv").contains("NOT_FETCHED"));
        assertEquals(0,new JSONObject(zip.get("manifest.json")).getInt("alerts_with_prior_close"));
        assertFalse(zip.toString().contains("NaN"));
    }
    @Test public void brokerPriorityAndRecoveryFromCache()throws Exception{
        var alert=helper.capture(c.db,AndroidChecks.BULL,when);
        var list=Collections.singletonList(alert);var requested=new ArrayList<String>();
        c.logs.source=new StudySource(c){
            boolean ready(){return true;}
            JSONObject fetch(String s,String date,int end)throws Exception{
                requested.add(s);
                if(s.equals("NIFTY"))throw new StudySource.Unavailable("HTTP_404");
                return candles(end);
            }
        };
        c.real.armed=true;
        assertEquals("LIVE_PRIORITY",c.logs.enrich(date,list,true));assertTrue(requested.isEmpty());
        c.real.armed=false;assertEquals("CHECKED",c.logs.enrich(date,list,true));
        assertEquals("ABC",requested.get(0));assertTrue(requested.contains("NIFTYBEES"));
        int n=requested.size();c.logs.enrich(date,list,true);assertEquals(n,requested.size());
        assertTrue(report().get("features.csv").contains("NIFTYBEES"));
        assertFalse(c.real.armed);assertTrue(c.real.ledger.getAll().isEmpty());
    }
    @Test public void quietDayHasIndependentTimeBaselineAndListenerCoverage()throws Exception{
        assertEquals(PEERS.length+INDEX.length,LogBook.universe(Collections.emptyList()).size());
        Series sample=StudySource.normalize(date,30,candles(30));
        c.logs.book.put(date,PEERS[0],now,"PARTIAL",sample);
        c.logs.book.insert(when,"HEALTH",new JSONObject().put("listener_connected",false).put("owner","HIDDEN_VALUE"));
        var zip=report();var meta=new JSONObject(zip.get("manifest.json"));
        assertEquals(0,meta.getInt("studied_alerts"));assertEquals(1,meta.getInt("basket_stocks_with_data"));
        assertEquals(1,meta.getInt("health_samples"));assertEquals(0,meta.getInt("listener_connected_samples"));
        assertTrue(zip.get("features.csv").contains("CLOCK"));assertFalse(zip.get("features.csv").contains("ALERT"));
        assertFalse(zip.get("activity.jsonl").contains("HIDDEN_VALUE"));
        assertTrue(zip.get("outcomes.csv").contains("OK"));assertFalse(c.real.armed);
    }
    @Test public void safeQuotesAndSpreadsheetText()throws Exception{
        var q=AndroidChecks.quote(when,100,101).put("ohlc","{open: 99,high: 101,low: 96,close: 97}")
            .put("bid_quantity",300).put("offer_quantity",100).put("total_buy_quantity",10).put("total_sell_quantity",40);
        var result=LogBook.snapshot("ABC",q,"REST","test");
        assertEquals(.5,result.getDouble("l1_imbalance"),.00001);
        assertEquals(-.6,result.getDouble("book_imbalance"),.00001);
        assertEquals(100.75,result.getDouble("microprice"),.00001);
        assertEquals(99,result.getDouble("ohlc_open"),0);
        assertEquals("\"'=test\"",DailyZip.cell("=test"));
        assertEquals("-5",DailyZip.cell(-5));
    }
    @Test public void offlineSaveCallbackAndReopen()throws Exception{
        var out=new ByteArrayOutputStream();var future=new CompletableFuture<Boolean>();
        c.logs.export(date,()->out,(ok,text)->future.complete(ok));
        assertTrue(future.get(10,TimeUnit.SECONDS));
        assertEquals(0,new JSONObject(unzip(out.toByteArray()).get("manifest.json")).getInt("alert_count"));
        assertFalse(c.logs.exporting.get());
    }
    @Test @Config(sdk=35,qualifiers="w360dp-h800dp-night") public void logsButtonOpensZipPickerWithoutTrading(){
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()){
            var a=controller.get();a.draw();
            assertTrue(helper.label(a.getWindow().getDecorView(),"Logs"));
            var dialog=a.logs();assertTrue(helper.label(dialog.getWindow().getDecorView(),"Choose day"));
            assertTrue(helper.label(dialog.getWindow().getDecorView(),"Daily review"));
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            var intent=Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
            assertEquals(Intent.ACTION_CREATE_DOCUMENT,intent.getAction());assertEquals("application/zip",intent.getType());
            assertTrue(intent.getStringExtra(Intent.EXTRA_TITLE).startsWith("Multify-Logs-"));
            assertFalse(Collector.get(a).real.armed);
        }
    }

    @Test public void perDateTotalsExcludeRepeatedAndFutureRecords()throws Exception{
        var store=c.logs.store;
        store.save("2026-12-29",new JSONObject().put("days",1).put("studied",5),"first");
        store.save("2026-12-29",new JSONObject().put("days",1).put("studied",3),"updated");
        store.save("2026-12-30",new JSONObject().put("days",1).put("studied",10),"today");
        store.save("2026-12-31",new JSONObject().put("days",1).put("studied",90),"future");
        var result=store.cumulative(date,new JSONObject().put("days",1).put("studied",2));
        assertEquals(2,result.getInt("days"));assertEquals(5,result.getInt("studied"));
        assertEquals("updated",store.report("2026-12-29"));
    }
    @Test public void repeatedEligibilityDoesNotOverrideLossLock()throws Exception{
        c.real.ledger.edit().putLong(LiveRisk.key(date),-200001).commit();
        var rows=report();assertTrue(rows.get("daily_review.txt").contains("real daily loss lock"));
        assertTrue(c.real.locked());assertFalse(c.real.armed);assertFalse(c.real.exposed());
    }
    @Test public void studiesAreInOneZipAndRefreshIsIdempotent()throws Exception{
        var row=helper.capture(c.db,AndroidChecks.BULL,when);
        var second=helper.capture(c.db,AndroidChecks.SELL,when+45000);
        c.logs.alert(row,true,"LIVE");c.logs.alert(second,true,"LIVE");
        long signal=when;
        for(int i=0;i<80;i++){
            long time=signal+i*1000;
            var raw=AndroidChecks.quote(time,100,100.05).put("bid_quantity",900).put("offer_quantity",500);
            c.logs.book.insert(time,"QUOTE",LogBook.snapshot("ABC",raw,"STREAM",""));
        }
        var zip=report();assertTrue(zip.keySet().toString(),zip.containsKey("study_summary.json"));
        for(String file:new String[]{"execution_quality","alert_audit","sector_exposure","book_pressure","market_regimes",
            "strategy_replay","broker_reconciliation","daily_costs","paired_comparisons","condition_summary","protection_latency"})
            assertTrue(file,zip.containsKey(file+".csv"));
        assertTrue(zip.get("daily_review.txt").contains("eligible alerts"));
        assertTrue(zip.get("alert_audit.csv").contains("NO_DECISION"));
        assertTrue(zip.get("book_pressure.csv").contains("BID_HEAVY"));
        assertTrue(zip.get("market_regimes.csv").contains("INSUFFICIENT"));
        assertTrue(zip.get("strategy_replay.csv").contains("WAIT_30S"));
        assertTrue(zip.get("strategy_replay.csv").contains("EXIT_ONLY"));
        assertTrue(zip.get("paired_comparisons.csv").contains("THROUGH_SELECTED_DAY"));
        var summary=new JSONObject(report().get("study_summary.json"));
        assertEquals(1,summary.getJSONObject("cumulative_including_today").getInt("days"));
        assertEquals(2,summary.getJSONObject("today").getInt("studied"));
        assertFalse(c.real.armed);assertTrue(c.real.ledger.getAll().isEmpty());
    }
    @Test public void reportCapturesRealDirectionAndNoBrokerSecrets()throws Exception{
        var a=helper.capture(c.db,AndroidChecks.BULL,when);
        String id=a.getString("id");
        var leg=new JSONObject().put("event",id).put("owner","PRIVATE_FIXTURE").put("ref","PRIVATE_FIXTURE")
            .put("idE","PRIVATE_FIXTURE").put("quantity",10).put("qtyE",10).put("fillE",10).put("average",100.10)
            .put("avgE",100.10).put("filled",10).put("limit",100.15).put("sentE",when+40).put("stateE","EXECUTED")
            .put("flat",true).put("flatAt",when+60000).put("fillAt",when+100).put("fillX",10).put("avgX",101)
            .put("updated",when+60000).put("symbol","ABC").put("day",date).put("short",false).put("cap",10000);
        c.real.ledger.edit().putString("leg.secret",leg.toString()).commit();
        c.logs.timing(new LiveFlow.Timing("ABC",id,"BUY",when,"ALERT",0,0),"BODY_WRITTEN",when+60,0);
        c.logs.quote("ABC",AndroidChecks.quote(when,99.95,100).put("ltp","PRIVATE_FIXTURE"),when+10,"REST");
        c.logs.store.setCharges(date,"3.45");
        var zip=report();assertFalse(zip.toString().contains("PRIVATE_FIXTURE"));
        assertTrue(zip.get("execution_quality.csv").contains("100.1"));
        assertTrue(zip.get("broker_reconciliation.csv").contains("UNVERIFIED"));
        assertTrue(zip.get("daily_costs.csv").contains("3.45"));
        assertTrue(zip.get("sector_exposure.csv").contains("UNKNOWN"));
        assertTrue(zip.get("alert_audit.csv").contains("FILLED"));
        assertEquals(9,new JSONObject(zip.get("study_summary.json")).getJSONObject("today").getDouble("gross"),.00001);
        assertFalse(c.real.armed);
    }
    private JSONObject fillRow()throws Exception{
        return new JSONObject().put("groww_order_id","order100").put("order_reference_id","refE")
            .put("trading_symbol","ABC").put("exchange","NSE").put("segment","CASH").put("product","MIS")
            .put("transaction_type","BUY").put("order_type","LIMIT").put("order_status","EXECUTED")
            .put("average_fill_price",100.5).put("filled_quantity",10).put("quantity",10);
    }
    @Test public void replayCrossChecksFillsAndRejectsMismatchedIdentities()throws Exception{
        var leg=new JSONObject().put("symbol","ABC").put("owner","account").put("ref","ref").put("day",date).put("idE","order100")
            .put("qtyE",10).put("fillE",10).put("avgE",100.5).put("stateE","EXECUTED");
        var fills=new JSONArray();
        for(int i=0;i<2;i++)fills.put(fillRow().put("price",100+i).put("quantity",5).put("groww_trade_id","trade"+i)
            .put("trade_status","COMPLETED").put("trade_date_time",DailyZip.ist(when+i*500)));
        FillReview.Read mock=(owner,kind,id,page)->kind.equals("details")?fillRow():new JSONObject().put("trade_list",fills);
        var proof=FillReview.check(leg,"E",mock);
        assertEquals("MATCH",proof.getString("status"));assertEquals(2,proof.getInt("fills"));
        assertEquals(100.5,proof.getDouble("trade_avg"),.00001);assertFalse(proof.toString().contains("order100"));
        leg.put("avgE",101);
        assertEquals("MISMATCH",FillReview.check(leg,"E",mock).getString("status"));
        fills.getJSONObject(1).put("groww_trade_id","trade0");
        try{FillReview.check(leg,"E",mock);fail();}catch(StudySource.Unavailable expected){}
        fills.getJSONObject(1).put("groww_trade_id","trade1").put("trading_symbol","OTHER");
        try{FillReview.check(leg,"E",mock);fail();}catch(StudySource.Unavailable expected){}
    }
    @Test public void industryMappingRejectsBadSchemaAndKeepsUnknownExplicit()throws Exception{
        var table=SectorBook.parse("Company Name,Industry,Symbol,Series,ISIN Code\n\"A, B\",Financial Services,TEST,EQ,ID1\n");
        assertEquals("Financial Services",table.getString("TEST"));
        assertEquals("UNKNOWN",SectorBook.name(new JSONObject(),"ZZZ").name());
        assertEquals("Financial Services",SectorBook.name(new JSONObject(),"SBIN").name());
        try{SectorBook.parse("Symbol,Name\nABC,ABC");fail();}catch(IOException expected){}
    }
    @Test public void passiveStandbyCompletesDatedStudyAndClearsPendingMark()throws Exception{
        helper.capture(c.db,AndroidChecks.BULL,when);
        var field=Standby.class.getDeclaredField("consent");field.setAccessible(true);field.set(c.real.standby,"test");
        assertTrue(c.real.operating());assertFalse(c.real.priority());
        var dates=ReviewWorker.dates(helper.ctx);dates.edit().putBoolean(date,true).commit();
        c.logs.afterClose(date).get(10,TimeUnit.SECONDS);
        assertFalse(c.logs.store.report(date).isEmpty());assertFalse(dates.contains(date));
        assertFalse(c.real.armed);assertTrue(c.real.standby.enabled());
    }
    @Test public void offlineWorkerSavesReviewWithoutTradingPermission()throws Exception{
        helper.capture(c.db,AndroidChecks.BULL,when);
        assertTrue(c.logs.afterClose(date).get(10,TimeUnit.SECONDS));
        assertTrue(c.logs.store.report(date).contains("Review with gaps"));
        assertFalse(c.real.armed);assertTrue(c.real.ledger.getAll().isEmpty());
        assertTrue(ReviewWorker.request(date,now,when).getTags().contains(ReviewWorker.TAG));
        try{c.logs.store.setCharges(date,"-1.0");fail();}catch(IllegalArgumentException expected){}
        try{c.logs.store.setCharges(date,"1.003");fail();}catch(IllegalArgumentException expected){}
        c.logs.store.setCharges(date,"100.03");assertEquals(10003,c.logs.store.charges(date));
        c.logs.store.setCharges(date,"");assertEquals(-1,c.logs.store.charges(date));
    }
    @Test public void timingAndRejectionCategoriesStaySeparate()throws Exception{
        assertEquals("RULE_SKIP",DayReview.classify("Observed","LIVE",DayRisk.SKIP,null,null));
        assertEquals("REJECTED",DayReview.classify("Observed","LIVE","",new JSONObject().put("stateE","REJECTED"),null));
        assertEquals("PARTIAL_FILL",DayReview.classify("Observed","LIVE","",new JSONObject().put("quantity",5).put("filled",3),null));
        assertEquals("NOT_ARMED",DayReview.classify("Observed","OFF","",null,null));
        assertEquals("SIMULATION",DayReview.classify("Observed","SIMULATION","",null,null));
        assertEquals("EXCLUDED",DayReview.classify("Stale signal","LIVE","",null,null));
        assertEquals(10,DayReview.adverse(99.9,100,true),.0001);
        assertEquals(10,DayReview.adverse(100.1,100,false),.0001);
        assertEquals("TECHNICAL_REVIEW",DayReview.classify("Observed","LIVE","Order status uncertain",null,null));
    }

}
