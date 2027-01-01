package com.multify.intraday;

import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.IOException;
import android.content.SharedPreferences;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class LiveFlowChecks {
    static final class Fake implements LiveFlow.Market {
        volatile long time=AndroidChecks.when(),net;
        volatile long generation;
        volatile int checks,drafts,stalePasses;
        volatile boolean parallel;
        CountDownLatch began,release,inspecting,continueInspection;
        public boolean concurrent(){return parallel;}
        public long version(){return generation;}
        public void invalidate(){generation++;}
        public LiveFlow.Draft draft(String symbol,double cap,long deadline)throws Exception{
            drafts++;
            return LiveFlow.Market.super.draft(symbol,cap,deadline);
        }
        public LiveFlow.Inspection inspect(String ref,String id,String symbol)throws Exception{
            if(inspecting!=null){
                inspecting.countDown();
                if(!continueInspection.await(5,TimeUnit.SECONDS))throw new IOException("inspection timed out");
                inspecting=null;
            }
            return LiveFlow.Market.super.inspect(ref,id,symbol);
        }
        double value=100;
        volatile ShortRule move=new ShortRule(0,false);
        String account="accountA";
        final Map<String,JSONObject> byId=new HashMap<>();
        final List<String> operations=new ArrayList<>();
        int count,entries,changes,cancels,stops,closes,lookups;
        boolean lose,loseAmend,reject,stall,stopWins,partial,delayedEntry,partialExit,wrong,unknown,emptyId;
        String e,s,x;
        public boolean same(){return true;}
        public String owner(){return account;}
        public long now(){return time;}
        public long net(String sym){return net;}
        public LiveFlow.Price quote(String sym){return new LiveFlow.Price(value,value,time,500,500,80,120,move);}
        public LiveFlow.Plan plan(String sym,boolean sell,double cap,double l,double h,long deadline)throws Exception{
            checks++;
            if(checks<=stalePasses){time+=2250;throw new EntryPrices.Refresh("Stale fixture");}
            if(began!=null){
                began.countDown();
                if(!release.await(5,TimeUnit.SECONDS))throw new IOException("blocked test");
            }
            assertEquals(0,net);
            return LiveFlow.plan(sym,sell,cap,l,h,deadline,.05,0,quote(sym),30000,30000,(price,n)->n*price/5,this::now);
        }
        public JSONObject detail(String reference,String id)throws Exception{
            if(unknown)throw new IOException();
            if(id.isEmpty()){
                lookups++;
                for(var row:byId.values())if(reference.equals(row.getString("order_reference_id")))return row;
                throw new IOException();
            }
            var v=byId.get(id);
            if(wrong)return new JSONObject(v.toString()).put("trading_symbol","OTHER");
            return v;
        }
        void fill(String id,long n,double price)throws Exception{
            var row=byId.get(id);long qty=row.getLong("quantity"),before=row.getLong("filled_quantity");
            net+=("BUY".equals(row.getString("transaction_type"))?1:-1)*(n-before);
            row.put("filled_quantity",n).put("remaining_quantity",qty-n).put("average_fill_price",price)
                .put("order_status",qty==n?"EXECUTED":"OPEN");
        }
        public JSONObject post(String op,JSONObject b,long deadline)throws Exception{
            if(op.equals("create")){
                String ref=b.getString("order_reference_id"),id="id"+(++count);
                var row=new JSONObject(b.toString()).put("groww_order_id",id).put("order_status","ACKED")
                    .put("filled_quantity",0).put("remaining_quantity",b.getLong("quantity"));
                byId.put(id,row);
                String kind=ref.substring(ref.length()-1);operations.add(kind);
                if(kind.equals("E")){
                    assertTrue(deadline>time);assertEquals(0,net);entries++;e=id;
                    if(!delayedEntry)fill(id,partial?4:row.getLong("quantity"),value);
                }else if(kind.equals("S")){
                    s=id;stops++;assertEquals(Math.abs(net),row.getLong("quantity"));
                    assertEquals(net>0?"SELL":"BUY",row.getString("transaction_type"));
                    row.put("order_status",reject?"REJECTED":"TRIGGER_PENDING");
                }else{
                    x=id;closes++;assertEquals(Math.abs(net),row.getLong("quantity"));
                    assertEquals(net>0?"SELL":"BUY",row.getString("transaction_type"));
                    if(s!=null)assertTrue(GrowwOrders.terminal(byId.get(s).getString("order_status")));
                    fill(x,partialExit?2:row.getLong("quantity"),value);
                }
                if(lose){lose=false;throw new IOException("lost confirmation");}
                return emptyId?new JSONObject():row;
            }
            String id=b.getString("groww_order_id");var row=byId.get(id);
            if(op.equals("cancel")){
                operations.add("cancel");cancels++;
                if(stopWins&&id.equals(s))fill(id,row.getLong("quantity"),value);
                else if(!stall)row.put("order_status","CANCELLED").put("remaining_quantity",0);
            }else{
                assertEquals("modify",op);assertEquals(s,id);changes++;operations.add("modify");
                if(!stall)row.put("price",b.getDouble("price")).put("trigger_price",b.getDouble("trigger_price"))
                    .put("quantity",b.getLong("quantity")).put("remaining_quantity",b.getLong("quantity"));
                if(loseAmend){loseAmend=false;throw new IOException("lost modification");}
            }
            return row;
        }
    }
    AndroidChecks helper;Fake g;SharedPreferences prefs;Collector c;
    @Before public void setup()throws Exception{
        helper=new AndroidChecks();helper.init();g=new Fake();
        prefs=helper.ctx.getSharedPreferences("live_mis_3",0);prefs.edit().clear().commit();
        c=new Collector(helper.ctx,new ReadOnly(helper.ctx),g::now);c.db.init();
    }
    @After public void close(){
        if(g.release!=null)g.release.countDown();if(g.continueInspection!=null)g.continueInspection.countDown();
        c.real.armed=false;TradeService.active=false;SignalListener.connected=false;
        c.real.lane.shutdownNow();c.lane.shutdownNow();c.reads.shutdownNow();c.account.shutdownNow();c.feed.io.shutdownNow();
    }
    LiveFlow prepare(boolean sell)throws Exception{
        var plan=g.plan("ABC",sell,1000,99,101,g.now()+10000);
        return LiveFlow.prepare(g,prefs,plan,"signalA");
    }
    interface Attempt{void run()throws Exception;}
    void blocked(Attempt a){
        try{a.run();fail("Expected safety hold");}catch(Exception expected){}
    }
    @Test public void actualLadderAndBrokerModify()throws Exception{
        for(boolean shortSide:new boolean[]{false,true}){
            prefs.edit().clear().commit();g=new Fake();int sign=shortSide?-1:1;
            var f=prepare(shortSide);f.enter();
            assertTrue(f.protectedNow());assertEquals(100-sign*2,f.data.getDouble("confirmed"),.00001);
            g.value=100+sign*.50;f.reconcile(g.quote("ABC"));
            assertEquals(g.value,f.data.getDouble("confirmed"),.00001);
            g.value=100+sign*.89;f.reconcile(g.quote("ABC"));
            assertEquals(100+sign*.80,f.data.getDouble("confirmed"),.00001);
            assertEquals(2,g.changes);assertEquals(1,g.stops);
            g.value=100+sign*.79;f.reconcile(g.quote("ABC"));
            assertTrue(f.flat());assertEquals(0,g.net);assertEquals(1,g.closes);
        }
    }
    @Test public void readBackLostEntryWithoutReposting()throws Exception{
        var f=prepare(false);g.lose=true;blocked(f::enter);assertEquals(1,g.entries);
        f=LiveFlow.recover(g,prefs,f.key);f.reconcile(null);
        assertEquals(1,g.lookups);assertTrue(f.protectedNow());assertEquals(1,g.entries);
    }
    @Test public void missingIdAndLostStopAcknowledgements()throws Exception{
        g.emptyId=true;var f=prepare(false);f.enter();
        assertTrue(f.protectedNow());assertEquals(2,g.lookups);
        g.loseAmend=true;g.value=100.65;blocked(()->f.reconcile(g.quote("ABC")));
        var restored=LiveFlow.recover(g,prefs,f.key);restored.reconcile(null);
        assertTrue(restored.protectedNow());assertEquals(1,g.changes);assertEquals(100.6,restored.data.getDouble("confirmed"),.00001);
    }
    @Test public void partialFillCancelsRemainingAndProtectsOnlyFour()throws Exception{
        g.partial=true;var f=prepare(false);f.enter();f.reconcile(null);
        assertEquals(4,g.net);assertEquals(1,g.cancels);assertEquals(4,f.data.getLong("covered"));assertTrue(f.protectedNow());
    }
    @Test public void cancelRacingWithStopNeverDoublesExit()throws Exception{
        var f=prepare(false);f.enter();g.stopWins=true;f.requestExit("SELL");f.reconcile(null);
        assertTrue(f.flat());assertEquals(0,g.net);assertEquals(0,g.closes);
    }
    @Test public void stopRejectionClosesOnlyOwnedQuantity()throws Exception{
        var f=prepare(false);g.reject=true;f.enter();
        assertTrue(f.data.optBoolean("risk"));assertTrue(f.flat());assertEquals(1,g.closes);assertEquals(0,g.net);
    }
    @Test public void foreignOrderOrDifferentUserNeverActedOn()throws Exception{
        var f=prepare(true);f.enter();f.requestExit("SELL");g.wrong=true;
        blocked(()->f.reconcile(null));assertEquals(0,g.cancels);assertEquals(0,g.closes);
        g.wrong=false;g.net=0;blocked(()->f.reconcile(null));assertEquals(0,g.closes);
        g.account="other";blocked(()->LiveFlow.recover(g,prefs,f.key));
    }
    @Test public void noUnverifiedReversal()throws Exception{
        var f=prepare(false);f.enter();g.stall=true;f.requestExit("SELL");
        f.reconcile(null);f.reconcile(null);
        assertEquals(1,g.cancels);assertEquals(0,g.closes);assertFalse(f.flat());
    }
    @Test public void pendingEntryHasNoExitAuthority()throws Exception{
        g.delayedEntry=true;var f=prepare(false);f.enter();
        assertEquals(0,g.stops);f.requestExit("SELL");f.reconcile(null);f.reconcile(null);
        assertTrue(f.flat());assertEquals(0,g.closes);assertEquals(0,g.net);
    }
    @Test public void partialCloseAndRecoveryDoNotRepeatExit()throws Exception{
        g.partialExit=true;var f=prepare(true);f.enter();f.requestExit("BUY");f.reconcile(null);
        assertFalse(f.flat());assertEquals(8,f.remaining());
        var r=LiveFlow.recover(g,prefs,f.key);r.reconcile(null);assertEquals(1,g.closes);
        g.fill(g.x,10,101);r.reconcile(null);assertTrue(r.flat());assertEquals(1,g.closes);
    }
    @Test public void rejectStaleAndNoMargin()throws Exception{
        long t=g.now();blocked(()->g.plan("ABC",false,1000,99,101,t-2));
        blocked(()->LiveFlow.plan("ABC",false,1000,99,101,t+5000,.05,0,g.quote("ABC"),5000,3000,(p,n)->3400,g::now));
        var real=g.plan("ABC",false,10000,99,101,t+5000);
        assertEquals(100,real.qty());assertEquals(2000,real.margin(),.001);
    }
    @Test public void sessionEndClosesEvenWhenNoQuotesArrive()throws Exception{
        var f=prepare(false);f.enter();g.time=Rules.time(g.time).withHour(15).withMinute(10).toInstant().toEpochMilli();
        f.reconcile(null);assertTrue(f.flat());assertEquals(1,g.closes);
    }
    void set(String name,Object val)throws Exception{
        var field=LiveDesk.class.getDeclaredField(name);field.setAccessible(true);field.set(c.real,val);
    }
    void startDesk()throws Exception{
        TradeService.active=true;SignalListener.connected=true;
        set("broker",g);set("armedAt",g.time-5000);set("flags",Actions.SIMPLE);c.real.armed=true;
    }
    void notifyTrade(String text)throws Exception{
        g.time+=50;var row=helper.capture(c.db,text,g.time);
        assertTrue(c.real.route(row,true));c.real.lane.submit(()->{}).get(5,TimeUnit.SECONDS);
    }
    @Test public void sellAtProfitMustCloseBeforeShort()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL);
        assertEquals(100,g.net);
        g.value=100.85;g.time+=60;c.real.orderUpdate();c.real.lane.submit(()->{}).get(5,TimeUnit.SECONDS);
        var original=c.real.legs.get("ABC");
        assertTrue(original.protectedNow());
        notifyTrade(AndroidChecks.SELL);
        assertTrue(original.flat());assertEquals(2,g.entries);assertEquals(1,g.closes);assertEquals(2,g.stops);
        assertTrue(g.net<0);assertEquals(-99,g.net);assertTrue(c.real.legs.get("ABC").protectedNow());
        assertTrue(g.operations.indexOf("X")<g.operations.lastIndexOf("E"));
        notifyTrade(AndroidChecks.SELL);assertEquals(2,g.entries);
    }
    @Test public void stopFailurePausesDeskEvenAfterEmergencyExit()throws Exception{
        startDesk();g.reject=true;notifyTrade(AndroidChecks.BULL);
        assertEquals(1,g.closes);assertEquals(0,g.net);assertFalse(c.real.armed);
    }
    @Test public void sellAfterEntryWindowOnlyExits()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL);assertEquals(100,g.net);
        g.time=Rules.time(g.time).withHour(15).withMinute(2).toInstant().toEpochMilli();
        notifyTrade(AndroidChecks.SELL);
        assertEquals(0,g.net);assertEquals(1,g.entries);assertEquals(1,g.closes);
    }
    @Test public void sellBeforeTrailConfirmsFlatBeforeShort()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL);g.value=99.5;
        var original=c.real.legs.get("ABC");
        notifyTrade(AndroidChecks.SELL);
        assertTrue(original.flat());assertEquals(1,g.closes);assertEquals(-100,g.net);
        assertTrue(c.real.legs.get("ABC").protectedNow());
    }
    @Test public void noReversalIfPartiallyFilled()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL);g.partialExit=true;notifyTrade(AndroidChecks.SELL);
        assertEquals(98,g.net);assertEquals(1,g.entries);assertEquals(1,g.closes);
        c.real.orderUpdate();c.real.lane.submit(()->{}).get(5,TimeUnit.SECONDS);assertEquals(1,g.entries);
    }
    @Test public void recoveredAlertsAndDisarmedSessionCannotStart()throws Exception{
        assertFalse(c.real.armed);startDesk();
        assertTrue(c.real.route(helper.capture(c.db,AndroidChecks.BULL,g.time),false));
        assertEquals(0,g.entries);c.real.pause("Off");assertFalse(c.real.armed);
        assertEquals(0,g.entries);
    }

    private void waitLane()throws Exception{c.real.lane.submit(()->{}).get(5,TimeUnit.SECONDS);}
    private void ready(int entries)throws Exception{
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        do{
            boolean done=c.real.lane.submit(()->g.entries==entries&&c.real.legs.get("ABC")!=null&&
                c.real.legs.get("ABC").protectedNow()).get(4,TimeUnit.SECONDS);
            if(done)return;
            Thread.sleep(5);
        }while(System.nanoTime()<until);
        fail("No protected entry "+entries+" "+c.real.last+" "+c.real.banner);
    }
    void tick(double bid,double ask)throws Exception{
        long at=++g.time;
        c.real.price("ABC",AndroidChecks.quote(at,bid,ask),at);
    }
    @Test public void streamingCrossingWakesWriterWithoutTimer()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL);
        tick(100.25,100.40);waitLane();assertEquals(0,g.changes);
        long began=System.nanoTime();tick(100.30,100.40);waitLane();
        long elapsed=System.nanoTime()-began;
        var f=c.real.legs.get("ABC");
        assertEquals(1,g.changes);assertEquals(100.3,f.data.getDouble("confirmed"),.00001);
        assertEquals(g.time,f.data.getLong("firstTrailAt"));assertEquals("STREAM",f.data.getString("stepSource"));
        tick(100.30,100.40);waitLane();assertEquals(0,g.closes);
        tick(100.25,100.40);waitLane();assertEquals(1,g.closes);assertEquals(0,g.net);
        System.out.println("Synthetic streaming stop cycle microseconds "+elapsed/1000);
    }
    @Test public void quickCrossingAndPullbackPreservedInQueue()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL);
        c.real.lane.submit(()->{tick(100.50,100.55);tick(100.45,100.50);return null;}).get(4,TimeUnit.SECONDS);
        waitLane();
        assertEquals(50,c.real.legs.get("ABC").data.getInt("locked"));
        assertEquals(1,g.closes);assertEquals(0,g.changes);assertEquals(0,g.net);
    }
    @Test public void readInFlightUsesStrongestStepWithOneAmendment()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL);
        g.inspecting=new CountDownLatch(1);g.continueInspection=new CountDownLatch(1);
        tick(100.50,100.55);
        assertTrue(g.inspecting.await(3,TimeUnit.SECONDS));
        long first=g.time;
        tick(100.65,100.70);tick(100.85,100.90);
        g.continueInspection.countDown();waitLane();
        var f=c.real.legs.get("ABC");
        assertEquals(1,g.changes);assertEquals(80,f.data.getInt("locked"));
        assertEquals(first,f.data.getLong("firstTrailAt"));assertEquals(g.time,f.data.getLong("stepAt"));
        assertEquals(100.8,f.data.getDouble("confirmed"),.00001);
    }
    @Test public void pendingChangeDoesNotRepeatOrPreventVerifiedExit()throws Exception{
        var f=prepare(false);f.enter();g.stall=true;g.value=100.50;f.reconcile(g.quote("ABC"));
        assertTrue(f.data.has("amend"));assertEquals(1,g.changes);
        g.value=100.65;f.reconcile(g.quote("ABC"));assertEquals(1,g.changes);
        g.value=100.4;f.mark(g.quote("ABC"));g.stall=false;
        f.reconcile(g.quote("ABC"));assertEquals(1,g.changes);
        assertEquals(1,g.cancels);assertEquals(1,g.closes);assertTrue(f.flat());assertEquals(0,g.net);
    }
    @Test public void partialStopDuringChangeClosesOnlyRemainingShares()throws Exception{
        for(boolean shortSide:new boolean[]{false,true}){
            prefs.edit().clear().commit();g=new Fake();int sign=shortSide?-1:1;
            var f=prepare(shortSide);f.enter();g.stall=true;g.value=100+sign*.50;
            f.reconcile(g.quote("ABC"));assertTrue(f.data.has("amend"));
            g.stall=false;g.value=100+sign*.45;
            g.fill(g.s,4,g.value);assertEquals(sign*6,g.net);
            f=LiveFlow.recover(g,prefs,f.key);f.reconcile(null);
            assertEquals(1,g.cancels);assertEquals(1,g.closes);assertEquals(1,g.changes);
            assertTrue(f.flat());assertEquals(0,g.net);assertEquals(4,f.data.getLong("fillS"));
            assertEquals(6,f.data.getLong("fillX"));assertEquals(10,f.data.getLong("closed"));
            f.reconcile(null);assertEquals(1,g.closes);
        }
    }
    @Test public void unrecognizedStopDuringChangeCannotCauseExit()throws Exception{
        var f=prepare(false);f.enter();g.stall=true;g.value=100.50;f.reconcile(g.quote("ABC"));
        g.byId.get(g.s).put("trigger_price",99.25);
        g.fill(g.s,4,99.25);
        blocked(()->f.reconcile(null));
        assertEquals(6,g.net);assertEquals(0,g.cancels);assertEquals(0,g.closes);
    }
    @Test public void stalePreflightRefreshCommitsOnlyOnce()throws Exception{
        startDesk();g.parallel=true;g.stalePasses=1;
        notifyTrade(AndroidChecks.BULL);ready(1);
        assertEquals(2,g.checks);assertEquals(1,g.entries);assertEquals(1,g.stops);
    }
    @Test public void persistentStaleDataMakesZeroWrites()throws Exception{
        startDesk();g.parallel=true;g.stalePasses=50;
        notifyTrade(AndroidChecks.BULL);
        for(int i=0;i<200&&!c.real.last.contains("Stale fixture");i++){Thread.sleep(10);waitLane();}
        assertEquals(3,g.checks);assertEquals(0,g.entries);assertEquals(0,g.stops);
        assertTrue(c.real.last.contains("Stale fixture"));
    }
    @Test public void parallelChecksCannotCommitAfterPause()throws Exception{
        startDesk();g.parallel=true;g.began=new CountDownLatch(1);g.release=new CountDownLatch(1);
        notifyTrade(AndroidChecks.BULL);
        assertTrue(g.began.await(3,TimeUnit.SECONDS));
        c.real.pause("Test paused");waitLane();
        g.release.countDown();
        for(int i=0;i<200&&!c.real.last.contains("session changed");i++){Thread.sleep(5);waitLane();}
        assertTrue(c.real.last.contains("session changed"));assertEquals(0,g.entries);
    }
    @Test public void invalidationRechecksThenReversesOnlyFromFlat()throws Exception{
        startDesk();g.parallel=true;g.began=new CountDownLatch(1);g.release=new CountDownLatch(1);
        notifyTrade(AndroidChecks.BULL);assertTrue(g.began.await(3,TimeUnit.SECONDS));
        c.real.orderUpdate("id1");g.release.countDown();ready(1);
        assertEquals(2,g.checks);assertEquals(100,g.net);
        notifyTrade(AndroidChecks.SELL);ready(2);
        assertTrue(g.drafts>=1);assertEquals(1,g.closes);assertTrue(g.net<0);
        tick(99.60,99.75);waitLane();assertEquals(0,g.changes);
        tick(99.65,99.70);waitLane();assertEquals(1,g.changes);
        assertEquals(99.7,c.real.legs.get("ABC").data.getDouble("confirmed"),.00001);
    }
    @Test public void parallelReversalHoldsUntilFullFill()throws Exception{
        startDesk();g.parallel=true;notifyTrade(AndroidChecks.BULL);ready(1);g.partialExit=true;
        notifyTrade(AndroidChecks.SELL);waitLane();assertEquals(1,g.entries);assertEquals(98,g.net);
        assertEquals(1,g.checks);g.fill(g.x,100,100);
        c.real.orderUpdate(g.x);ready(2);assertEquals(1,g.closes);assertEquals(-100,g.net);
    }

    @Test public void yesterdaySignalsCannotEnterAfterDailyRefresh()throws Exception{
        var old=helper.capture(c.db,AndroidChecks.BULL,g.time);
        assertTrue(Collector.eligible(old,g.time));
        g.time+=86400000L;startDesk();assertFalse(Collector.eligible(old,g.time));
        assertTrue(c.real.route(old,true));waitLane();
        assertTrue(c.real.legs.isEmpty());assertEquals(0,g.entries);assertEquals(0,g.checks);
    }
    @Test public void risingStockExitsLongEvenAfterTrailingWithoutReversing()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL);
        g.value=100.80;g.move=new ShortRule(3.21,true);
        tick(100.80,100.85);waitLane();
        assertEquals(1,g.changes);
        notifyTrade(AndroidChecks.SELL);
        assertEquals(0,g.net);assertEquals(1,g.entries);assertEquals(1,g.closes);
        assertTrue(c.real.last,c.real.last.contains("above +3%"));
        assertTrue(c.real.armed);assertTrue(c.real.legs.get("ABC").flat());
    }
    @Test public void missingDayChangeNeverSuppressesExit()throws Exception{
        startDesk();g.move=ShortRule.UNKNOWN;notifyTrade(AndroidChecks.BULL);assertEquals(100,g.net);
        notifyTrade(AndroidChecks.SELL);
        assertEquals(0,g.net);assertEquals(1,g.closes);assertEquals(1,g.entries);
        assertTrue(c.real.last,c.real.last.contains("day change unavailable"));
    }
    @Test public void threePercentExactlyCanReverse()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL);g.move=new ShortRule(3,false);
        notifyTrade(AndroidChecks.SELL);
        assertEquals(2,g.entries);assertEquals(1,g.closes);assertTrue(g.net<0);
        assertTrue(c.real.legs.get("ABC").data.getBoolean("shortChecked"));
    }
    @Test public void vetoWorksOnDirectBearishRelease()throws Exception{
        startDesk();g.move=new ShortRule(3.01,true);
        notifyTrade(AndroidChecks.BULL.replace("105","96").replace("97","104"));
        assertEquals(0,g.net);assertEquals(0,g.entries);assertTrue(g.operations.isEmpty());
        assertTrue(c.real.last,c.real.last.contains("above +3%"));
    }
    @Test public void coverStillWorksAboveThreePercent()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL.replace("105","96").replace("97","104"));
        assertTrue(g.net<0);g.move=new ShortRule(4.5,true);notifyTrade(AndroidChecks.SELL);
        assertEquals(0,g.net);assertEquals(1,g.closes);assertEquals(1,g.entries);
    }
    @Test public void rulesNeverForceShortOnWhenSwitchOff()throws Exception{
        c.db.simpleSettings(false,false);startDesk();set("flags",c.db.actions().bits());
        notifyTrade(AndroidChecks.BULL);g.move=new ShortRule(2.99,false);notifyTrade(AndroidChecks.SELL);
        assertEquals(1,g.entries);assertEquals(0,g.net);assertEquals(1,g.closes);
    }
    @Test public void highAtExitIsRememberedEvenIfPriceFallsBeforeFlat()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL);
        g.partialExit=true;g.move=new ShortRule(3.21,true);
        notifyTrade(AndroidChecks.SELL);
        assertEquals(98,g.net);assertEquals(1,g.entries);
        g.move=new ShortRule(1.41,false);g.fill(g.x,100,100);
        c.real.orderUpdate(g.x);waitLane();
        assertTrue(c.real.last,c.real.last.contains("above +3%"));
        assertEquals(0,g.net);assertEquals(1,g.entries);assertEquals(1,g.closes);
    }
    @Test public void freshMoveOverridesPreviewAfterPartialClose()throws Exception{
        startDesk();g.parallel=true;notifyTrade(AndroidChecks.BULL);ready(1);
        g.partialExit=true;notifyTrade(AndroidChecks.SELL);
        assertEquals(98,g.net);assertEquals(1,g.entries);
        g.move=new ShortRule(3.67,true);
        g.fill(g.x,100,100);c.real.orderUpdate(g.x);
        for(int i=0;i<200&&!c.real.last.contains("above +3%");i++){Thread.sleep(5);waitLane();}
        assertTrue(c.real.last,c.real.last.contains("above +3%"));
        assertEquals(0,g.net);assertEquals(1,g.entries);assertEquals(1,g.closes);
    }

    /** Independent mock broker books sharing a clock and account, one writer for all symbols. */
    final class Books implements LiveFlow.Market {
        final Map<String,Fake> map=new LinkedHashMap<>();
        boolean async;
        Fake book(String sym){
            Fake f=map.computeIfAbsent(sym,k->{var x=new Fake();x.count=100*(1+map.size());return x;});
            f.time=g.time;return f;
        }
        public boolean same(){return true;}
        public boolean concurrent(){return async;}
        public String owner(){return g.owner();}
        public long now(){return g.time;}
        public long net(String s){return book(s).net;}
        public LiveFlow.Price quote(String s){return book(s).quote(s);}
        public LiveFlow.Plan plan(String s,boolean sell,double cap,double lo,double hi,long until)throws Exception{
            return book(s).plan(s,sell,cap,lo,hi,until);
        }
        public JSONObject detail(String ref,String id)throws Exception{
            for(var f:map.values())if(f.byId.containsKey(id))return f.detail(ref,id);
            throw new IOException("Unknown reference");
        }
        public JSONObject post(String op,JSONObject b,long deadline)throws Exception{
            if(op.equals("create"))return book(b.getString("trading_symbol")).post(op,b,deadline);
            for(var f:map.values())if(f.byId.containsKey(b.getString("groww_order_id")))return f.post(op,b,deadline);
            throw new IOException("Unknown order");
        }
    }
    private Books multi()throws Exception{
        startDesk();var b=new Books();set("broker",b);c.db.limits(60000,"",0);return b;
    }
    private void print(String sym,double price)throws Exception{
        long t=++g.time;c.real.price(sym,AndroidChecks.quote(t,price,price),t);
    }
    @Test public void concurrentStocksKeepSizeAndHaveIndependentTrails()throws Exception{
        var b=multi();
        notifyTrade(AndroidChecks.BULL);notifyTrade(AndroidChecks.BULL.replace("ABC","DEF"));
        assertEquals(2,c.real.open.size());
        for(String sym:new String[]{"ABC","DEF"}){
            assertEquals(300,b.net(sym));assertTrue(c.real.legs.get(sym).protectedNow());
        }
        notifyTrade(AndroidChecks.BULL.replace("ABC","GHI"));
        assertEquals(0,b.book("GHI").entries);assertTrue(c.real.last,c.real.last.contains(DayRisk.SKIP));
        assertEquals(300,b.net("ABC"));assertEquals(300,b.net("DEF"));
        print("DEF",100.51);waitLane();
        assertEquals(1,b.book("DEF").changes);assertEquals(0,b.book("ABC").changes);
        assertEquals(100.50,c.real.legs.get("DEF").data.getDouble("confirmed"),.0001);
        assertEquals(98,c.real.legs.get("ABC").data.getDouble("confirmed"),.0001);
        assertTrue(c.real.armed);assertFalse(c.real.locked());
    }
    @Test public void combinedDipInOneBatchLocksDayEvenAfterRebound()throws Exception{
        var b=multi();notifyTrade(AndroidChecks.BULL);notifyTrade(AndroidChecks.BULL.replace("ABC","DEF"));
        c.real.lane.submit(()->{print("DEF",96);print("ABC",97);print("DEF",100);return null;}).get(5,TimeUnit.SECONDS);
        waitLane();waitLane();
        assertTrue(c.real.locked());assertFalse(c.real.armed);
        for(String sym:new String[]{"ABC","DEF"}){
            assertEquals(0,b.net(sym));assertEquals(1,b.book(sym).closes);assertEquals(1,b.book(sym).cancels);
        }
        assertTrue(c.real.open.isEmpty());
        assertTrue(prefs.getLong(LiveRisk.key(Rules.day(g.time)),0)<=-200000);
        var recovered=new LiveRisk(prefs);
        assertTrue(recovered.locked(Rules.day(g.time)));
        assertFalse(recovered.locked(Rules.day(g.time+86400000L)));
        c.real.arm();assertFalse(c.real.starting);assertFalse(c.real.armed);
    }
    @Test public void lossCancelsUnfilledEntryWhileProtectingOtherShares()throws Exception{
        var b=multi();notifyTrade(AndroidChecks.BULL);
        b.book("DEF").delayedEntry=true;notifyTrade(AndroidChecks.BULL.replace("ABC","DEF"));
        assertEquals(1,b.book("DEF").entries);assertEquals(0,b.book("DEF").net);
        print("ABC",93);waitLane();waitLane();
        assertTrue(c.real.locked());assertEquals(1,b.book("DEF").cancels);assertEquals(0,b.book("DEF").closes);
        assertEquals(0,b.net("ABC"));assertEquals(0,b.net("DEF"));assertEquals(0,c.real.open.size());
    }
    @Test public void lossOnExitCannotReverseOrRearm()throws Exception{
        startDesk();c.db.limits(60000,"",0);notifyTrade(AndroidChecks.BULL);
        g.value=93;notifyTrade(AndroidChecks.SELL);waitLane();
        assertEquals(1,g.entries);assertEquals(1,g.closes);assertEquals(0,g.net);
        assertTrue(c.real.locked());assertFalse(c.real.armed);
        var again=new LiveRisk(prefs);DayRisk restored=again.total(g.owner(),Rules.day(g.time),g.time,List.of());
        assertTrue(restored.hit());assertEquals(-2100,restored.realized,.0001);
    }
    @Test public void closedLongSurvivesReversalAndReloadWithoutDoubleCounting()throws Exception{
        startDesk();notifyTrade(AndroidChecks.BULL);g.value=99;notifyTrade(AndroidChecks.SELL);
        assertEquals(2,g.entries);assertTrue(g.net<0);
        var now=c.real.loss.view.risk();
        DayRisk reload=new LiveRisk(prefs).total(g.owner(),Rules.day(g.time),g.time,c.real.legs.values());
        assertEquals(-100,now.realized,.00001);assertEquals(1,now.positions);
        assertEquals(now.net(),reload.net(),.00001);
        assertEquals(0,new LiveRisk(prefs).total("accountB",Rules.day(g.time),g.time,List.of()).net(),.00001);
        assertEquals(0,new LiveRisk(prefs).total(g.owner(),Rules.day(g.time+86400000L),g.time+86400000L,List.of()).net(),.00001);
    }
    @Test public void riskVetoOnlyAppliesToNewShortAfterClosingLong()throws Exception{
        startDesk();c.db.limits(60000,"",0);notifyTrade(AndroidChecks.BULL);
        g.value=95;notifyTrade(AndroidChecks.SELL);
        assertTrue(c.real.armed);assertFalse(c.real.locked());
        assertEquals(1,g.entries);assertEquals(1,g.closes);assertEquals(0,g.net);
        assertTrue(c.real.last,c.real.last.contains(DayRisk.SKIP));
    }
    @Test public void staleOtherStockPreventsEntryButStillAllowsExits()throws Exception{
        var b=multi();notifyTrade(AndroidChecks.BULL);
        g.time+=3500;notifyTrade(AndroidChecks.BULL.replace("ABC","DEF"));
        assertEquals(0,b.book("DEF").entries);
        c.real.exitAll();waitLane();assertEquals(0,b.net("ABC"));
    }
    @Test public void simulationSharesItsOwnBudgetAndReplaysDailyExits()throws Exception{
        long t=g.time;var db=c.db;db.limits(60000,"",0);
        var a=helper.capture(db,AndroidChecks.BULL,t);
        var d=helper.capture(db,AndroidChecks.BULL.replace("ABC","DEF"),t+50);
        var e=helper.capture(db,AndroidChecks.BULL.replace("ABC","GHI"),t+100);
        c.process("ABC",a,AndroidChecks.CASH,AndroidChecks.quote(t,100,100),t,t+10);
        c.process("DEF",d,AndroidChecks.CASH,AndroidChecks.quote(t+50,100,100),t+50,t+60);
        c.process("GHI",e,AndroidChecks.CASH,AndroidChecks.quote(t+100,100,100),t+100,t+110);
        assertEquals(2,db.engine(true).positions().size());
        c.process("ABC",a,AndroidChecks.CASH,AndroidChecks.quote(t+140,93,93),t+140,t+150);
        assertTrue(c.paperLocked(t));assertFalse(c.real.locked());
        c.process("DEF",d,AndroidChecks.CASH,AndroidChecks.quote(t+160,100,100),t+160,t+170);
        assertFalse(c.paperLocked(t+86400000L));assertFalse(db.engine(true).open("DEF"));
        for(var p:db.engine(true).positions())assertEquals(ShadowEngine.Exit.DAILY_LIMIT,p.reason());
    }
}
