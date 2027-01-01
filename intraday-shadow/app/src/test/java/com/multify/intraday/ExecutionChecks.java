package com.multify.intraday;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.json.*;
import java.util.*;
import okio.ByteString;
import static com.multify.intraday.AndroidChecks.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class ExecutionChecks {
    final AndroidChecks helper=new AndroidChecks();
    Collector c;Journal db;long t;
    @Before public void start()throws Exception{
        helper.init();c=Collector.get(helper.ctx);db=c.db;t=when();
    }
    @After public void cleanup(){
        c.lane.shutdownNow();c.reads.shutdownNow();c.account.shutdownNow();c.feed.io.shutdownNow();
    }
    void process(JSONObject event,long dt,double price,int bids)throws Exception{
        c.process("ABC",event,CASH,quote(t+dt,price,price+.05).put("bid_quantity",bids),t+dt,t+dt+4);
    }
    JSONObject opened()throws Exception{
        c.process("ABC",helper.capture(db,BULL,t),CASH,quote(t,100,100),t+1,t+3);
        return helper.capture(db,SELL,t+50);
    }
    @Test public void eligible99When100Bid()throws Exception{
        JSONObject sell=opened();process(sell,70,101,100);
        var ps=db.engine(true).positions();
        assertEquals(2,ps.size());assertEquals(99,ps.get(1).qty);
        assertTrue(ps.get(0).armed());assertFalse(ps.get(0).closed());
        assertTrue(db.action(sell.getString("id")).getString("result").contains("Short opened"));
        process(sell,100,101,500);assertEquals(2,ps.size());
    }
    @Test public void depthAfterEarlyCloseDoesNotDoubleRisk()throws Exception{
        JSONObject sell=opened();process(sell,100,100.25,99);
        var ps=db.engine(true).positions();
        assertEquals(2,ps.size());assertTrue(ps.get(0).closed());assertEquals(99,ps.get(1).qty);
    }
    @Test public void shortRetryIsSeparateAndRestores()throws Exception{
        JSONObject sell=opened();process(sell,100,100.25,80);
        String id=sell.getString("id");
        var ps=db.engine(true).positions();
        assertEquals(1,ps.size());assertTrue(ps.get(0).closed());
        assertTrue(db.action(id).has("retryUntil"));assertEquals(1,db.unfinished(t+200).size());
        process(sell,300,100.20,99);
        assertEquals(2,ps.size());assertEquals(99,ps.get(1).qty);
        assertTrue(ps.get(1).enteredAt>ps.get(0).exitedAt());
        assertEquals(0,db.unfinished(t+500).size());
        process(sell,500,100.15,1000);assertEquals(2,ps.size());
        Journal recovered=new Journal(helper.ctx);
        assertTrue(recovered.init());assertEquals(2,recovered.engine(true).positions().size());
        assertEquals(99,recovered.engine(true).positions().get(1).qty);
        assertTrue(recovered.has("post-"+id));recovered.close();
    }
    @Test public void lateShortIsNeverReplayed()throws Exception{
        JSONObject sell=opened();process(sell,100,100.25,1);
        process(sell,3200,100,500);
        assertEquals(1,db.engine(true).positions().size());assertFalse(db.engine(true).open("ABC"));
        assertTrue(db.action(sell.getString("id")).getString("reason").contains("expired"));
        assertTrue(db.unfinished(t+10000).isEmpty());
    }
    @Test public void pausingEndsPendingShort()throws Exception{
        JSONObject sell=opened();process(sell,100,100.25,1);
        db.prefs.edit().putBoolean("pause",true).commit();process(sell,500,100.25,100);
        assertEquals(1,db.engine(true).positions().size());
        assertTrue(db.action(sell.getString("id")).getString("reason").contains("Paused"));
    }
    @Test public void temporaryAskDepthFollowedByFullOffer()throws Exception{
        var e=helper.capture(db,BULL,t);
        c.process("ABC",e,CASH,quote(t,100,100).put("offer_quantity",1),t+1,t+2);
        assertNull(db.action(e.getString("id")));
        process(e,100,100,300);assertEquals(1,db.engine(true).positions().size());
        assertTrue(db.has("event-"+e.getString("id")));
    }
    @Test public void signalCapturedButInterruptedGetsAnOutcome()throws Exception{
        var e=helper.capture(db,BULL,t);
        assertEquals(1,db.unfinished(t).size());
        c.finish(e,t+1,"Interrupted");c.finish(e,t+2,"Repeated");
        assertEquals("Interrupted",db.action(e.getString("id")).getString("reason"));
        assertTrue(db.unfinished(t+2).isEmpty());assertTrue(db.engine(true).positions().isEmpty());
    }
    @Test public void actualBrokerPositionRequiresCorrectSideAndCoveredQuantity()throws Exception{
        JSONObject p=new JSONObject().put("exchange","NSE").put("product","MIS").put("quantity",100).put("trading_symbol","ABC");
        JSONObject o=AccountChecks.row("id","TRIGGER_PENDING",0).put("quantity",100).put("remaining_quantity",100)
            .put("product","MIS").put("trading_symbol","ABC").put("transaction_type","SELL").put("exchange","NSE").put("trigger_price",98);
        JSONArray pos=new JSONArray().put(p),orders=new JSONArray().put(o);
        assertFalse(BrokerMonitor.review(pos,orders).alert());
        assertTrue(BrokerMonitor.review(pos,new JSONArray()).alert());
        p.put("quantity",-100);assertTrue(BrokerMonitor.review(pos,orders).alert());
        o.put("transaction_type","BUY");assertFalse(BrokerMonitor.review(pos,orders).alert());
        p.put("quantity",-25);assertTrue(BrokerMonitor.review(pos,orders).alert());
        o.put("filled_quantity",20).put("remaining_quantity",80);
        assertEquals(1,BrokerMonitor.review(pos,orders).partial());
        assertTrue(BrokerMonitor.review(new JSONArray(),orders).alert());
    }
    @Test public void streamFromBeforeTheSignalIsNeverAnEntry()throws Exception{
        JSONObject e=helper.capture(db,BULL,t);
        c.process("ABC",e,CASH,quote(t-1000,100,100).put("stream",true),t+10,t+11);
        assertNull(db.action(e.getString("id")));
        c.process("ABC",e,CASH,quote(t,100,100).put("stream",true),t+20,t+21);
        assertEquals(1,db.engine(true).positions().size());
        process(e,55,100,1000);assertEquals(1,db.engine(true).positions().size());
    }
    @Test public void sdkDepthFixtureAndTransport()throws Exception{
        byte[] fixture=Base64.getDecoder().decode("KmkJAAAADg8F2kESFggCEhIJMzMzMzPzWEARAAAAAAAAPkASFggBEhIJmpmZmZn5WEARAAAAAADAWEAaFggCEhIJzczMzMwMWUARAAAAAAAAOUAaFggBEhIJAAAAAAAAWUARAAAAAAAAaUA=");
        var decoded=FeedWire.depth(fixture);
        assertEquals(1746156600000L,decoded.stamp());
        assertEquals(99.9,decoded.bid().price(),.000001);assertEquals(99,decoded.bid().qty());
        assertEquals(100,decoded.ask().price(),.000001);assertEquals(200,decoded.ask().qty());
        assertEquals(1746156600123L,FeedWire.millis(1746156600123L));
        assertNull(FeedWire.depth(new byte[]{10,1,66}));
        assertTrue(FeedWire.order(new byte[]{18,3,58,1,65}));
        var x=new FeedWire.Decoder();var lines=new ArrayList<String>();
        var sink=new FeedWire.Sink(){
            public void control(String line){lines.add(line);}
            public void message(String topic,int id,byte[] payload){
                assertEquals(2,id);assertEquals("book",topic);assertArrayEquals(fixture,payload);lines.add("msg");
            }
        };
        var b=new okio.Buffer().writeUtf8("PING\r\nMSG book 2 "+fixture.length+"\r\n").write(fixture).writeUtf8("\r\nPONG\r\n");
        while(b.size()>0)x.accept(b.readByteString(Math.min(7,b.size())),sink);
        assertEquals(Arrays.asList("PING","msg","PONG"),lines);
    }
    @Test public void keyAndTokenRequest()throws Exception{
        byte[] k=new byte[32];for(int n=0;n<k.length;n++)k[n]=(byte)n;
        assertEquals("UAAACAQDAQCQMBYIBEFAWDANBYHRAEISCMKBKFQXDAMRUGY4DUPB63NN",FeedWire.userKey(k));
        FeedWire f=new FeedWire();assertEquals(56,f.publicKey().length());
        String cmd=f.connect("dummy-test-jwt","test-nonce");
        assertTrue(cmd.startsWith("CONNECT "));assertFalse(cmd.contains("test-nonce"));
        assertEquals(64,Base64.getUrlDecoder().decode(new JSONObject(cmd.substring(8)).getString("sig")).length);
    }

    @Test public void threePercentRuleUsesDayMoveAndChecksRounding()throws Exception{
        var q=new JSONObject().put("last_price",103).put("day_change",3).put("day_change_perc",3);
        assertTrue(ShortRule.from(q).allowed());
        q.put("last_price",103.004).put("day_change",3.004);
        assertFalse(ShortRule.from(q).allowed());
        q.put("day_change_perc",0);assertFalse(ShortRule.from(q).known());
        q.remove("day_change_perc");assertTrue(ShortRule.from(q).over());
        assertTrue(ShortRule.from(new JSONObject().put("day_change_perc",-9)).allowed());
        assertFalse(ShortRule.from(new JSONObject().put("day_change_perc","invalid")).allowed());
        assertFalse(ShortRule.from(new JSONObject()).allowed());
        assertFalse(ShortRule.from(new JSONObject().put("last_price",99).put("day_change",99)).allowed());
    }
    @Test public void blockedShortKeepsLongExitAndCannotRetryAfterDip()throws Exception{
        JSONObject sell=opened();String id=sell.getString("id");
        var q=quote(t+70,100.20,100.25).put("day_change_perc",3.01);
        c.process("ABC",sell,CASH,q,t+70,t+71);
        assertEquals(1,db.engine(true).positions().size());assertFalse(db.engine(true).open("ABC"));
        assertFalse(db.action(id).has("retryUntil"));assertTrue(db.action(id).getString("result").contains("above +3%"));
        process(sell,200,100,200);assertEquals(1,db.engine(true).positions().size());
    }
    @Test public void buyIgnoresBidSizeAndShortVeto()throws Exception{
        db.simpleSettings(false);
        JSONObject release=helper.capture(db,BULL,t);
        var q=quote(t,100,100).put("day_change_perc",4.1).put("bid_quantity",1);
        c.process("ABC",release,CASH,q,t+1,t+3);
        var positions=db.engine(true).positions();assertEquals(1,positions.size());
        assertTrue(positions.get(0).isLong());assertEquals(200,positions.get(0).qty);
        Journal restored=new Journal(helper.ctx);
        assertTrue(restored.init());assertEquals(1,restored.engine(true).positions().size());
        assertFalse(restored.engine(true).hasSide("ABC",ShadowEngine.Side.SHORT));restored.close();
    }
    @Test public void depthOnlySellExitsBeforeDailyChangeCheck()throws Exception{
        JSONObject sell=opened();var q=quote(t+70,100,100.05).put("stream",true);q.remove("day_change_perc");
        c.process("ABC",sell,CASH,q,t+70,t+75);
        assertFalse(db.engine(true).open("ABC"));assertTrue(db.action(sell.getString("id")).has("retryUntil"));
        q=quote(t+160,100,100.05).put("day_change_perc",3.05);
        c.process("ABC",sell,CASH,q,t+160,t+170);
        assertEquals(1,db.engine(true).positions().size());assertFalse(db.engine(true).open("ABC"));
        assertFalse(db.action(sell.getString("id")).has("retryUntil"));
    }
    @Test public void priorSettingsCannotOpenAShortOnBuyOrTick()throws Exception{
        int old=Actions.SIMPLE|Actions.PRODUCTS|Actions.COUNTER|Actions.EXTRA;
        db.prefs.edit().putString("actions",""+old).commit();
        var buy=helper.capture(db,BULL,t).put("actions",old);
        c.process("ABC",buy,CASH,quote(t,100,100),t+1,t+3);
        process(buy,30,99.60,500);
        var ps=db.engine(true).positions();assertEquals(1,ps.size());
        assertTrue(ps.get(0).isLong());assertEquals(200,ps.get(0).qty);
        var sell=helper.capture(db,SELL,t+50);process(sell,80,100,500);
        assertEquals(2,ps.size());assertFalse(ps.get(0).closed());assertFalse(ps.get(1).isLong());
        assertEquals(200,ps.get(1).qty);process(sell,100,100,500);assertEquals(2,ps.size());
    }
    @Test public void bearishReleaseCanShortAlongsidePaperDelivery()throws Exception{
        db.simpleSettings(true);
        c.process("ABC",helper.capture(db,BULL,t),CASH,quote(t,100,100),t+1,t+3);
        var sell=helper.capture(db,BULL.replace("105","96").replace("97","104"),t+50);
        process(sell,80,100,500);
        var ps=db.engine(true).positions();assertEquals(2,ps.size());
        assertFalse(ps.get(0).closed());assertFalse(ps.get(1).isLong());
    }
    @Test public void highSellRetainsDeliveryWithoutAnyShort()throws Exception{
        db.simpleSettings(true);
        JSONObject sell=opened();assertEquals(1,db.engine(true).positions().size());
        var q=quote(t+85,102.10,102.15).put("day_change_perc",4.4);
        c.process("ABC",sell,CASH,q,t+85,t+87);
        assertEquals(1,db.engine(true).positions().size());
        assertFalse(db.engine(true).hasSide("ABC",ShadowEngine.Side.SHORT));
        assertFalse(db.engine(true).positions().get(0).closed());
        assertTrue(db.action(sell.getString("id")).getString("result").contains("above +3%"));
    }
    @Test public void dailyVetoCanStopAPendingDepthRetry()throws Exception{
        JSONObject sell=opened();process(sell,100,100.25,1);
        assertTrue(db.action(sell.getString("id")).has("retryUntil"));
        var q=quote(t+270,100,100.05).put("day_change_perc",3.2);
        c.process("ABC",sell,CASH,q,t+270,t+280);
        process(sell,500,100.15,500);
        assertEquals(1,db.engine(true).positions().size());
    }
}
