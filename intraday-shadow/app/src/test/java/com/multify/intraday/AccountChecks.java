package com.multify.intraday;

import android.content.Context;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.json.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class AccountChecks {
    static final long OPEN=AndroidChecks.when();
    volatile long now;
    Context ctx;
    Collector c;MockGroww read;
    static JSONObject row(String id,String state,int fill)throws Exception{
        return new JSONObject().put("groww_order_id",id).put("quantity",20).put("filled_quantity",fill)
            .put("segment","CASH").put("order_status",state).put("remaining_quantity",20-fill).put("order_type","SL");
    }
    class MockGroww extends ReadOnly {
        final List<ReadOnly.Route> calls=Collections.synchronizedList(new ArrayList<>());
        boolean alive=true,network=true,open,working,oco,fail,slow;
        String proposed="";
        MockGroww(Context ctx){super(ctx);}
        @Override String token(){return "fixture";}
        @Override boolean valid(){return alive;}
        @Override boolean sameNetwork(){return network&&alive;}
        @Override boolean currentIp(){return sameNetwork();}
        @Override void recheckAddress()throws Exception{if(!network)throw new Fault("Network changed");}
        @Override void master(){symbols=Collections.singletonMap("ABC",AndroidChecks.CASH);}
        @Override JSONObject request(Route r,String token,String symbol,String body)throws Exception{
            calls.add(r);assertEquals("fixture",token);
            if(fail)throw new Fault("403 • Check grants and IP");
            if(r!=Route.COST)assertNull(body);
            return switch(r){
                case PROFILE->new JSONObject().put("nse_enabled",true).put("active_segments",new JSONArray().put("CASH"));
                case POSITIONS->new JSONObject().put("positions",open?new JSONArray().put(
                    new JSONObject().put("product","MIS").put("trading_symbol","ABC").put("exchange","NSE").put("quantity",9)):new JSONArray());
                case MARGIN->new JSONObject().put("clear_cash",5000).put("equity_margin_details",new JSONObject().put("mis_balance_available",12000));
                case ORDERS->new JSONObject().put("order_list",working?new JSONArray().put(row("a","NEW",0).put("trading_symbol","ABC")):new JSONArray());
                case ACTIVE_OCO->new JSONObject().put("orders",oco?new JSONArray().put(new JSONObject().put("trading_symbol","ABC")):new JSONArray());
                case QUOTE->AndroidChecks.quote(now,100,100.05).put("lower_circuit_limit",90).put("upper_circuit_limit",110);
                case COST->{proposed=body;if(slow)now+=3500;yield new JSONObject().put("total_requirement",900);}
                default->throw new AssertionError("Unexpected read");
            };
        }
    }
    @Before public void setup()throws Exception{
        var helper=new AndroidChecks();helper.init();ctx=helper.ctx;
        now=OPEN;SignalListener.connected=true;read=new MockGroww(ctx);
        c=new Collector(ctx,read,()->now);
        assertTrue(c.db.init());c.db.limits(12000,"ABC",4000);
    }
    @After public void close(){
        c.account.shutdownNow();c.lane.shutdownNow();SignalListener.connected=false;
    }
    void waitForWorker()throws Exception{
        c.account.submit(()->{}).get(4,TimeUnit.SECONDS);
    }
    void start()throws Exception{c.desk.check(true);waitForWorker();assertTrue(c.desk.result,c.desk.enabled());}
    void incoming(String message,boolean fresh)throws Exception{
        now+=200;
        var row=c.db.capture(SignalParser.SOURCE,"a"+now,message,now-2,now);
        c.onSignal(row,fresh);waitForWorker();
    }
    @Test public void freshAlertEndsAtMarginEstimate()throws Exception{
        start();incoming(AndroidChecks.BULL,true);
        assertTrue(c.desk.result,c.desk.result.contains("no order sent"));
        JSONObject p=new JSONArray(read.proposed).getJSONObject(0);
        assertEquals(39,p.getInt("quantity"));assertEquals("BUY",p.getString("transaction_type"));
        assertEquals("MIS",p.getString("product"));assertEquals("LIMIT",p.getString("order_type"));
        assertEquals(1,Collections.frequency(read.calls,ReadOnly.Route.COST));
        assertFalse(c.db.engine(true).open("ABC"));
        incoming(AndroidChecks.SELL,true);
        assertTrue(c.desk.result.contains("Exit only"));
        assertEquals(1,Collections.frequency(read.calls,ReadOnly.Route.COST));
    }
    @Test public void shortIsOptInAndUsesBid()throws Exception{
        c.db.configure(Actions.DEFAULT|Actions.DIRECT,true);start();
        incoming(AndroidChecks.BULL.replace("105","96").replace("97","104"),true);
        JSONObject p=new JSONArray(read.proposed).getJSONObject(0);
        assertEquals(40,p.getInt("quantity"));assertEquals("SELL",p.getString("transaction_type"));
    }
    @Test public void oldEventsCannotStartChecks()throws Exception{
        start();incoming(AndroidChecks.BULL,false);incoming(AndroidChecks.BULL,true);
        assertFalse(read.calls.contains(ReadOnly.Route.QUOTE));
        assertEquals("",read.proposed);
    }
    @Test public void workingOrderOnlyBlocksItsStockAtAlertTime()throws Exception{
        read.working=true;start();assertFalse(read.calls.contains(ReadOnly.Route.ORDERS));
        incoming(AndroidChecks.BULL,true);
        assertEquals("",read.proposed);assertTrue(c.desk.enabled());assertTrue(c.desk.result.contains("NEW"));
    }
    @Test public void openIntradayOnlyBlocksItsStockAtAlertTime()throws Exception{
        read.open=true;start();incoming(AndroidChecks.BULL,true);
        assertTrue(c.desk.result.contains("Existing MIS"));assertEquals("",read.proposed);assertTrue(c.desk.enabled());
    }
    @Test public void activeOcoOnlyBlocksItsStockAtAlertTime()throws Exception{
        read.oco=true;start();incoming(AndroidChecks.BULL,true);
        assertTrue(c.desk.result.contains("active OCO"));assertEquals("",read.proposed);assertTrue(c.desk.enabled());
    }
    @Test public void connectionAndExpiryHoldChecks()throws Exception{
        start();read.network=false;assertFalse(c.desk.enabled());
        read.network=true;assertFalse(c.desk.enabled());start();read.alive=false;assertFalse(c.desk.enabled());
        read.alive=true;start();SignalListener.connected=false;assertFalse(c.desk.enabled());
        SignalListener.connected=true;start();c.db.prefs.edit().putBoolean("pause",true).commit();assertFalse(c.desk.enabled());
    }
    @Test public void noLateQuoteReuse()throws Exception{
        read.slow=true;start();incoming(AndroidChecks.BULL,true);
        assertTrue(c.desk.result,c.desk.result.contains("Quote expired"));
    }
    @Test public void noReplayAfterDenial()throws Exception{
        start();read.fail=true;incoming(AndroidChecks.BULL,true);
        assertFalse(c.desk.enabled());assertEquals("",read.proposed);
    }
    @Test public void statusesAreNotFills()throws Exception{
        var a=new JSONArray().put(row("a","ACKED",0)).put(row("b","CANCELLED",4))
            .put(row("c","TRIGGER_PENDING",0)).put(row("d","EXECUTED",20));
        var snapshot=BrokerBook.read(a,new JSONArray());
        assertEquals(2,snapshot.pending());assertEquals(2,snapshot.fills());
        assertEquals(1,snapshot.cancelled());assertEquals(1,snapshot.stopTriggers());assertFalse(snapshot.quiet());
        a.put(row("a","EXECUTED",20));
        try{BrokerBook.read(a,new JSONArray());fail();}catch(ReadOnly.Fault expected){}
        try{BrokerBook.read(new JSONArray().put(row("x","EXECUTED",4)),new JSONArray());fail();}catch(ReadOnly.Fault expected){}
        try{BrokerBook.read(new JSONArray().put(row("null","NEW",0)),new JSONArray());fail();}catch(ReadOnly.Fault expected){}
        var big=new JSONArray();
        for(int i=0;i<100;i++)big.put(row("n"+i,"CANCELLED",0));
        try{BrokerBook.read(big,new JSONArray());fail();}catch(ReadOnly.Fault expected){}
    }
}
