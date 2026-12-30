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
        helper.ctx.deleteDatabase("market_log31.db");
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
        var alert=helper.capture(c.db,AndroidChecks.BULL+"\nPRIVATE_FIXTURE",when);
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
        assertEquals(2,meta.getInt("alert_count"));assertEquals(1,meta.getInt("studied_alerts"));
        assertEquals(1,meta.getInt("quote_rows"));assertEquals(1,meta.getInt("broker_checkpoints"));
        assertEquals(50,meta.getJSONArray("features").length());assertEquals(1,meta.getInt("alerts_with_full_session"));
        assertTrue(zip.get("features.csv").contains("\"CLOCK\""));assertTrue(zip.get("features.csv").contains("\"COMPARISON\""));
        String[] row=zip.get("features.csv").split("\n")[1].split(",",-1);
        assertEquals(60,row.length);assertEquals("50",row[9]);assertEquals("175.0",row[12]);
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
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            var intent=Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
            assertEquals(Intent.ACTION_CREATE_DOCUMENT,intent.getAction());assertEquals("application/zip",intent.getType());
            assertTrue(intent.getStringExtra(Intent.EXTRA_TITLE).startsWith("Multify-Logs-"));
            assertFalse(Collector.get(a).real.armed);
        }
    }
}
