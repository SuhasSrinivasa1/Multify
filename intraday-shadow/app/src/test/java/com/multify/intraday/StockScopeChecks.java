package com.multify.intraday;

import static org.junit.Assert.*;
import static com.multify.intraday.AndroidChecks.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import android.net.Network;
import android.content.Context;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class StockScopeChecks {
    static JSONObject personalSell()throws Exception{
        return new JSONObject().put("trading_symbol","CUPID").put("exchange","NSE").put("segment","CASH")
            .put("groww_order_id","personal").put("product","CNC").put("transaction_type","SELL")
            .put("order_status","APPROVED").put("quantity",100).put("filled_quantity",0).put("remaining_quantity",100);
    }
    static class Data implements BrokerReads.Reader {
        final JSONArray orders=new JSONArray(),positions=new JSONArray(),holdings=new JSONArray(),gtt=new JSONArray(),oco=new JSONArray();
        final List<ReadOnly.Route> calls=new CopyOnWriteArrayList<>();
        volatile double cash=100000;
        public JSONObject read(ReadOnly.Route r,String key)throws Exception{
            calls.add(r);
            return switch(r){
                case PROFILE->new JSONObject().put("ucc","local-user").put("nse_enabled",true)
                    .put("ddpi_enabled",true).put("active_segments",new JSONArray().put("CASH"));
                case ORDERS->new JSONObject().put("order_list",orders);
                case ACTIVE_GTT->new JSONObject().put("orders",gtt);
                case ACTIVE_OCO->new JSONObject().put("orders",oco);
                case HOLDINGS->new JSONObject().put("holdings",holdings);
                case POSITIONS->new JSONObject().put("positions",positions);
                case MARGIN->new JSONObject().put("clear_cash",cash).put("equity_margin_details",new JSONObject()
                    .put("mis_balance_available",cash).put("cnc_balance_available",cash));
                case QUOTE->AndroidChecks.quote(when(),100,100.05).put("lower_circuit_limit",80).put("upper_circuit_limit",120);
                default->throw new ReadOnly.Fault("Local test only");
            };
        }
    }
    static final class FakeGroww extends ReadOnly {
        Network net=org.robolectric.shadows.ShadowNetwork.newInstance(18);
        final Data data;
        FakeGroww(Context ctx,Data data){super(ctx);this.data=data;}
        @Override Network network(){return net;}
        @Override String token(){return "fixture";}
        @Override boolean valid(){return true;}
        @Override boolean sameNetwork(){return true;}
        @Override boolean currentIp(){return true;}
        @Override void recheckAddress(){}
        @Override void master(){symbols=Collections.singletonMap("ABC",CASH);tradingDay=Rules.day(when());}
        @Override JSONObject request(Route r,String token,String s,String body)throws Exception{return data.read(r,s);}
        @Override JSONObject request(Route r,String token,String s,String body,Network n,long v,boolean urgent)throws Exception{
            if(body!=null||n!=net||v!=epoch)throw new Fault("Invalid test request");return data.read(r,s);
        }
    }
    AndroidChecks helper;Context ctx;Data data;ProductBook flat;
    @Before public void init()throws Exception{
        helper=new AndroidChecks();helper.init();ctx=helper.ctx;data=new Data();flat=ProductBook.expected(null,null);
        ctx.getSharedPreferences("live_mis_3",0).edit().clear().commit();
        data.orders.put(personalSell());
    }
    void arm(boolean expect)throws Exception{
        var api=new FakeGroww(ctx,data);
        api.store.edit().putLong("expiry",when()+24*60*60*1000L).commit();
        var c=new Collector(ctx,api,AndroidChecks::when);
        try{
            c.db.init();c.db.simpleSettings(true,65);
            SignalListener.connected=true;TradeService.active=true;
            c.real.arm();c.real.lane.submit(()->{}).get(5,TimeUnit.SECONDS);
            assertEquals(c.real.banner,expect,c.real.armed);
            if(expect){
                var field=LiveDesk.class.getDeclaredField("sessionStartBps");field.setAccessible(true);
                assertEquals(65,field.getInt(c.real));
            }
            assertTrue(c.real.legs.isEmpty());assertTrue(c.real.symbols.isEmpty());
            assertFalse(data.calls.contains(ReadOnly.Route.ORDERS));assertFalse(data.calls.contains(ReadOnly.Route.COST));
        }finally{
            c.real.armed=false;SignalListener.connected=false;TradeService.active=false;
            c.lane.shutdownNow();c.real.lane.shutdownNow();c.account.shutdownNow();c.reads.shutdownNow();c.feed.io.shutdownNow();
        }
    }
    @Test public void actualActivationDoesNotRequireAQuietPersonalAccount()throws Exception{
        data.positions.put(pos("OTHER","MIS",-3));data.oco.put(named("THIRD"));arm(true);
    }
    @Test public void cashAndMarginAreStillRequired()throws Exception{data.cash=0;arm(false);}
    static JSONObject named(String sym)throws Exception{return new JSONObject().put("trading_symbol",sym);}
    static JSONObject pos(String sym,String product,int n)throws Exception{
        return named(sym).put("product",product).put("exchange","NSE").put("quantity",n);
    }
    @Test public void allPersonalProductsAreExcludedBeforeVerification()throws Exception{
        data.positions.put(pos("CUPID","MIS",-4)).put(pos("CUPID","CNC",100));
        data.holdings.put(named("CUPID").put("quantity",100));
        data.oco.put(named("CUPID"));data.gtt.put(named("CUPID"));
        var result=BrokerReads.products(data,"ABC",when(),2,flat);
        assertEquals(100000,result.snapshot().cash(),0);
        var report=OrderReview.review(data,Collections.singleton("ABC"),null);
        assertFalse(report.contains("CUPID"));assertTrue(report.contains("conflicts 0"));
        assertTrue(OrderReview.review(data,Collections.singleton("CUPID"),null).contains("conflicts 1"));
        assertFalse(data.calls.contains(ReadOnly.Route.COST));
    }
    @Test public void sameStockOrderBlocksOnlyThatSignal()throws Exception{
        var fault=assertThrows(ReadOnly.Fault.class,()->BrokerReads.products(data,"CUPID",when(),2,flat));
        assertTrue(fault.label.contains("CUPID CNC SELL"));assertTrue(fault.label.contains("APPROVED"));
        assertTrue(fault.label.contains("0/100"));
        BrokerReads.products(data,"ABC",when(),3,flat);
        assertEquals("RULE_SKIP",DayReview.classify("Observed","LIVE",fault.label,null,null));
    }
    @Test public void eachUnownedSameStockExposureIsRejected()throws Exception{
        for(int i=0;i<6;i++){
            Data d=new Data();
            switch(i){
                case 0->d.oco.put(named("ABC"));
                case 1->d.gtt.put(named("ABC"));
                case 2->d.positions.put(pos("ABC","MIS",-3));
                case 3->d.positions.put(pos("ABC","CNC",9));
                case 4->d.holdings.put(named("ABC").put("quantity",90));
                case 5->d.holdings.put(named("ABC").put("quantity",0).put("t1_quantity",4));
            }
            var fault=assertThrows(ReadOnly.Fault.class,()->BrokerReads.products(d,"ABC",when(),3,flat));
            assertTrue(fault.label,fault.label.startsWith("Stock conflict ·"));
        }
    }
    @Test public void previewOnlyIncludesObservedMultifyEquityReleasesToday()throws Exception{
        var journal=Journal.get(ctx);journal.init();
        assertNull(journal.capture("other.app","k",BULL,when(),when(),true));
        journal.capture(SignalParser.SOURCE,"old",BULL.replace("ABC","OLD"),when()-86400000L,when()-86400000L,true);
        journal.capture(SignalParser.SOURCE,"recovered",BULL.replace("ABC","CUPID"),when(),when(),false);
        journal.capture(SignalParser.SOURCE,"free",BULL.replace("Released: Equity Intraday Trade","Today's Free Equity Recommendation"),when(),when(),true);
        journal.capture(SignalParser.SOURCE,"book",SELL,when(),when(),true);
        assertEquals(OrderReview.NONE,OrderReview.review(data,journal.releasedToday(when()),null));
        assertTrue(data.calls.isEmpty());
        helper.capture(journal,BULL,when()+10);
        assertEquals(Collections.singleton("ABC"),journal.releasedToday(when()+20));
        assertFalse(OrderReview.review(data,journal.releasedToday(when()+20),null).contains("CUPID"));
    }
    @Test public void fullPersonalPageDoesNotConcealLaterMatchingOrder()throws Exception{
        JSONArray first=new JSONArray();for(int i=0;i<100;i++)first.put(named("OTHER").put("groww_order_id","x"+i));
        BrokerReads.Reader pages=(r,key)->new JSONObject().put("order_list",key==null?first:data.orders);
        assertEquals(0,StockScope.orders(pages,ReadOnly.Route.ORDERS,StockScope.one("ABC")).length());
        assertEquals(1,StockScope.orders(pages,ReadOnly.Route.ORDERS,StockScope.one("CUPID")).length());
        assertThrows(ReadOnly.Fault.class,()->StockScope.orders((r,key)->new JSONObject().put("order_list",first),
            ReadOnly.Route.ORDERS,StockScope.one("ABC")));
    }
    @Test public void sparseSmartRowResolvesById()throws Exception{
        var thin=new JSONObject().put("smart_order_id","gtt123").put("status","ACTIVE").put("smart_order_type","GTT");
        var full=new JSONObject(thin.toString()).put("trading_symbol","CUPID").put("order",new JSONObject());
        BrokerReads.Reader source=(route,id)->route==ReadOnly.Route.GTT?full:new JSONObject().put("orders",new JSONArray().put(thin));
        assertEquals(0,StockScope.orders(source,ReadOnly.Route.ACTIVE_GTT,StockScope.one("ABC")).length());
        assertEquals(1,StockScope.orders(source,ReadOnly.Route.ACTIVE_GTT,StockScope.one("CUPID")).length());
        full.put("smart_order_id","no");
        assertThrows(ReadOnly.Fault.class,()->StockScope.orders(source,ReadOnly.Route.ACTIVE_GTT,StockScope.one("ABC")));
    }
    @Test public void screenNotificationReconcilesCompactAndExpandedFields(){
        int pos=BULL.indexOf("\n");String title=BULL.substring(0,pos),body=BULL.substring(pos+1);
        assertTrue(SignalParser.parse(SignalListener.combine(title,body.substring(0,10)+"…",body)).release());
        assertFalse(SignalParser.parse(SignalListener.combine(title,"Cancelled",body)).release());
        assertFalse(SignalParser.parse(SignalListener.combine(title,"Stock Name: XXX",BULL)).release());
    }
    @Test public void multipleCopiesCannotAuthorizeRisk(){
        String now="com.multify.intraday.trader";
        assertFalse(InstallGuard.clear(now,Set.of(now,"com.multify.intraday.release")));
        assertFalse(InstallGuard.clear(now,Set.of(now,"com.multify.intraday.stable")));
        assertTrue(InstallGuard.clear(now,Set.of(now,"unrelated.app")));
        assertFalse(InstallGuard.clear(now,Set.of(now,"com.multify.intraday.pair362")));
        assertTrue(InstallGuard.otherAppOrder("M0123456789abcdefE",s->false));
        assertFalse(InstallGuard.otherAppOrder("personal",s->false));
        assertFalse(InstallGuard.otherAppOrder("M0123456789abcdefG",s->true));
    }
    @Test public void routineReadsShareOnlyFreshUnchangedGeneration()throws Exception{
        var view=new GrowwOrders.MonitorRead();long[] now={0};int[] calls={0};
        Callable<JSONArray> pull=()->{calls[0]++;return new JSONArray();};
        for(int i=0;i<6;i++)view.read(1,()->now[0],pull);
        assertEquals(1,calls[0]);view.read(2,()->now[0],pull);assertEquals(2,calls[0]);
        now[0]+=251;view.read(2,()->now[0],pull);assertEquals(3,calls[0]);
    }
    @Test public void standbyOnlyRetriesConnectivityProblems(){
        assertTrue(Standby.transientFailure(new ReadOnly.Fault("Transport interrupted")));
        assertFalse(Standby.transientFailure(new ReadOnly.Fault("Account changed")));
        assertFalse(Standby.transientFailure(new ReadOnly.Fault("Daily limit")));
    }
    @Test public void cannotTreatUnidentifiedRowsAsPersonal()throws Exception{
        data.orders.put(new JSONObject().put("order_status","OPEN"));
        assertThrows(ReadOnly.Fault.class,()->BrokerReads.products(data,"ABC",when(),1,flat));
        assertThrows(ReadOnly.Fault.class,()->OrderReview.read(data,null,null));
    }
}
