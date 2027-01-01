package com.multify.intraday;

import static org.junit.Assert.*;
import static com.multify.intraday.AndroidChecks.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.json.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.io.IOException;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class ProductChecks {
    static final class Exchange implements LiveFlow.Market {
        long time=when(),mis,delivery;
        double price=100;int serial;
        boolean dropGtt,partial,lossOnAdd,wrong,awaiting;
        ShortRule change=new ShortRule(.1,false);
        JSONObject gtt;
        boolean recoverAck;
        int initialBatch;
        @Override public JSONObject recoverTrigger(String ref,String symbol,long sent)throws Exception{
            if(!recoverAck)return null;
            return GttRecovery.find((path,key)->path==ReadOnly.Route.GTT_HISTORY?
                new JSONObject().put("orders",new JSONArray().put(new JSONObject().put("smart_order_id","gtt_test"))):
                gtt,ref,symbol,sent);
        }
        Map<String,JSONObject> book=new HashMap<>();
        List<String> operations=new ArrayList<>();
        public long now(){return time;}
        public String owner(){return "testOwner";}
        public boolean products(){return true;}
        public boolean same(){return true;}
        public long net(String sym){return mis;}
        public long deliveryNet(String sym,boolean carried){return delivery;}
        public JSONObject trigger(String id){return gtt;}
        public LiveFlow.Price quote(String s){return new LiveFlow.Price(price,price,time,5000,5000,70,130,change);}
        public LiveFlow.Plan plan(String s,boolean sell,double cap,double lo,double hi,long until)throws Exception{
            if(lo==0)lo=hi=price;
            return LiveFlow.plan(s,sell,cap,lo,hi,until,.05,0,quote(s),100000,100000,(at,n)->n*at,this::now);
        }
        public LiveFlow.Plan routePlan(String s,boolean sell,double cap,double lo,double hi,long until,ProductBook expected)throws Exception{
            JSONArray positions=new JSONArray(),orders=new JSONArray(),smart=new JSONArray();
            for(String p:new String[]{"CNC","MIS"})positions.put(new JSONObject().put("trading_symbol",s)
                .put("product",p).put("exchange","NSE").put("quantity",p.equals("CNC")?delivery:mis));
            for(var row:book.values())orders.put(row);
            if(gtt!=null&&"ACTIVE".equals(gtt.optString("status")))smart.put(gtt);
            expected.verify(s,positions,new JSONArray(),orders,new JSONArray(),smart);
            return plan(s,sell,cap,lo,hi,until);
        }
        public JSONObject detail(String reference,String id)throws Exception{
            for(var row:book.values())if(reference.equals(row.optString("order_reference_id")))return row;
            throw new IOException();
        }
        public JSONObject post(String op,JSONObject b,long deadline)throws Exception{
            if(op.equals("gttCreate")||op.equals("gttModify")){
                operations.add(op);DeliveryStop.validateBody(b,op.equals("gttCreate"));
                if(gtt==null)gtt=new JSONObject(b.toString()).put("smart_order_id","gtt_test").put("status","ACTIVE")
                    .put("expire_at","2027-12-29T10:30:00");
                else for(String key:new String[]{"trigger_price","quantity","order"})gtt.put(key,b.get(key));
                if(wrong)gtt.put("product_type","MIS");
                if(dropGtt)throw new IOException();
                return gtt;
            }
            if(op.equals("gttCancel")){operations.add(op);return gtt.put("status","CANCELLED");}
            if(op.equals("create")){
                String ref=b.getString("order_reference_id"),part=ref.substring(ref.length()-1);
                boolean cnc=b.getString("product").equals("CNC");
                String id="o"+(++serial);long n=b.getLong("quantity");
                operations.add(b.getString("product")+part);
                var row=new JSONObject(b.toString()).put("groww_order_id",id);
                book.put(id,row);
                if(part.equals("S")){
                    assertFalse(cnc);assertEquals(-mis,n);
                    return row.put("order_status","TRIGGER_PENDING").put("filled_quantity",0).put("remaining_quantity",n);
                }
                boolean early=initialBatch>0&&cnc&&part.equals("E");
                boolean some=early||partial&&part.equals("A");
                long filled=early?initialBatch:some?3:n;
                if(cnc)delivery+=part.equals("E")?filled:-filled;
                else mis+=part.equals("X")?filled:-filled;
                row.put("order_status",some?"OPEN":cnc&&awaiting?"DELIVERY_AWAITED":"EXECUTED").put("filled_quantity",filled)
                    .put("remaining_quantity",n-filled).put("average_fill_price",price);
                if(lossOnAdd&&part.equals("A"))throw new IOException();
                return row;
            }
            var row=book.get(b.getString("groww_order_id"));operations.add(op);
            if(op.equals("cancel"))return row.put("order_status","CANCELLED").put("remaining_quantity",0);
            assertEquals("modify",op);assertEquals(-mis,b.getLong("quantity"));
            for(String key:new String[]{"trigger_price","price","quantity"})row.put(key,b.get(key));
            return row.put("remaining_quantity",-mis);
        }
    }
    Exchange x;Collector c;AndroidChecks h;
    void set(String name,Object val)throws Exception{
        var field=LiveDesk.class.getDeclaredField(name);field.setAccessible(true);field.set(c.real,val);
    }
    @Before public void init()throws Exception{
        h=new AndroidChecks();h.init();x=new Exchange();
        h.ctx.getSharedPreferences("live_mis_3",0).edit().clear().commit();
        c=new Collector(h.ctx,new ReadOnly(h.ctx),x::now);c.db.init();c.db.simpleSettings(true);
        TradeService.active=true;SignalListener.connected=true;
        set("broker",x);set("armedAt",x.time-5000);set("flags",c.db.actions().bits());c.real.armed=true;
    }
    @After public void close(){
        c.real.armed=false;TradeService.active=false;SignalListener.connected=false;
        c.real.lane.shutdownNow();c.lane.shutdownNow();c.reads.shutdownNow();c.account.shutdownNow();c.feed.io.shutdownNow();
    }
    void settle()throws Exception{for(int i=0;i<3;i++)c.real.lane.submit(()->{}).get(5,TimeUnit.SECONDS);}
    void signal(String text)throws Exception{
        x.time+=100;var event=h.capture(c.db,text,x.time);
        assertTrue(c.real.route(event,true));settle();
    }
    LiveFlow shortLeg(){return c.real.legs.get("ABC");}
    LiveFlow holding(){return c.real.legs.get("ABC/CNC");}
    static final String BEAR=BULL.replace("105","96").replace("97","104");
    void longOnly()throws Exception{
        signal(BULL);assertEquals(c.real.last,200,x.delivery);assertEquals(c.real.last,0,x.mis);
        assertEquals(Arrays.asList("CNCE","gttCreate"),x.operations);
        assertNull(shortLeg());assertTrue(holding().protectedNow());
    }
    @Test public void buyCannotShortOnConfirmationOrRecovery()throws Exception{
        longOnly();
        for(int i=0;i<3;i++){x.time+=500;c.real.orderUpdate();settle();}
        var copy=LiveFlow.recover(x,c.real.ledger,holding().key);
        copy.reconcile(null);assertTrue(copy.protectedNow());assertEquals(0,x.mis);
        assertEquals(Arrays.asList("CNCE","gttCreate"),x.operations);
    }
    @Test public void matchingSellOpensExactlyOneProtectedShort()throws Exception{
        longOnly();signal(SELL);signal(SELL);c.real.orderUpdate();settle();
        assertEquals(c.real.last,-200,x.mis);assertEquals(200,x.delivery);
        assertTrue(shortLeg().protectedNow());assertTrue(holding().protectedNow());
        assertTrue(shortLeg().data.optBoolean("fromSell"));
        assertEquals(Arrays.asList("CNCE","gttCreate","MISE","MISS"),x.operations);
    }
    @Test public void bearishReleaseBesideDeliveryRequiresSeparateSignal()throws Exception{
        longOnly();signal(BEAR);
        assertEquals(c.real.last,-200,x.mis);assertEquals(200,x.delivery);
        assertTrue(shortLeg().protectedNow());assertTrue(holding().protectedNow());
        signal(SELL);assertEquals(-200,x.mis);assertFalse(x.operations.contains("MISA"));
    }
    @Test public void directBearishShortAndCover()throws Exception{
        signal(BEAR);assertEquals(c.real.last,-200,x.mis);assertEquals(0,x.delivery);
        assertTrue(shortLeg().protectedNow());assertTrue(shortLeg().data.optBoolean("direct"));
        signal(SELL);c.real.orderUpdate();settle();
        assertEquals(0,x.mis);assertEquals(1,Collections.frequency(x.operations,"MISE"));
    }
    @Test public void offSwitchBlocksBothKindsOfShort()throws Exception{
        c.db.simpleSettings(false);set("flags",c.db.actions().bits());
        signal(BEAR);assertTrue(x.operations.isEmpty());
        longOnly();signal(SELL);assertEquals(0,x.mis);assertTrue(holding().protectedNow());
    }
    @Test public void dualSettingsRevokedOnUpgrade()throws Exception{
        int dual=Actions.PRODUCTS|Actions.SIMPLE|Actions.COUNTER;
        c.db.prefs.edit().putString("actions",""+dual).commit();
        c.real.ledger.edit().putString("continuous36","old").commit();
        var migrated=new Standby(c.real);
        assertFalse(migrated.enabled());assertFalse(c.real.ledger.contains("continuous36"));
        assertEquals(""+(Actions.PRODUCTS|Actions.SIMPLE),c.db.prefs.getString("actions",""));
        longOnly();signal(SELL);assertEquals(-200,x.mis);
    }
    @Test public void blockedSellKeepsLongAndStop()throws Exception{
        longOnly();x.change=new ShortRule(3.1,true);signal(SELL);
        assertEquals(0,x.mis);assertEquals(200,x.delivery);assertTrue(holding().protectedNow());
    }
    /** A pre-3.8.1 short already exists at the broker. Keep coverage and recovery tests. */
    void legacyPair()throws Exception{
        longOnly();
        String event=holding().data.getString("event");
        var f=LiveFlow.prepare(x,c.real.ledger,x.plan("ABC",true,20000,99,101,x.time+6000),event+"-MIS",false);
        f.data.put("signal",event).put("direct",false).put("fromSell",false).put("receivedAt",x.time);
        f.save();f.enter();c.real.legs.put("ABC",f);
        c.real.orderUpdate();settle();assertEquals(-200,x.mis);
        assertEquals(Arrays.asList("CNCE","gttCreate","MISE","MISS"),x.operations);
        assertTrue(holding().protectedNow());assertTrue(shortLeg().protectedNow());
    }
    @Test public void personalSellStopsOnlyItsTickerAndSurvivesUnrelatedEntryAndAdd()throws Exception{
        var personal=StockScopeChecks.personalSell();
        String original=personal.toString();x.book.put("manual",personal);
        signal(BULL.replace("ABC","CUPID"));
        assertTrue(c.real.last,c.real.last.contains("Stock conflict"));
        assertTrue(c.real.armed);assertTrue(x.operations.isEmpty());
        assertFalse(c.real.legs.containsKey("CUPID/CNC"));assertFalse(c.real.legs.containsKey("CUPID"));
        legacyPair();x.price=101;signal(SELL);
        assertEquals(200,x.delivery);assertEquals(-398,x.mis);
        assertTrue(holding().protectedNow());assertTrue(shortLeg().protectedNow());
        assertEquals(original,x.book.get("manual").toString());assertTrue(c.real.armed);
    }
    @Test public void personalTriggerCanNeverBeAdoptedAsOurStop()throws Exception{
        legacyPair();var proof=ProductBook.expected(holding(),shortLeg());
        var positions=new JSONArray();
        for(String p:new String[]{"CNC","MIS"})positions.put(new JSONObject().put("trading_symbol","ABC")
            .put("product",p).put("exchange","NSE").put("quantity",p.equals("CNC")?200:-200));
        var pending=shortLeg().data.getString("idS");
        var manual=new JSONObject(x.book.get(pending).toString()).put("groww_order_id","personal");
        var err=assertThrows(ReadOnly.Fault.class,()->proof.verify("ABC",positions,new JSONArray(),
             new JSONArray().put(manual),new JSONArray(),new JSONArray().put(x.gtt)));
        assertTrue(err.label.contains("Stock conflict"));
    }
    @Test public void deliveryAwaitedIsFullFillWithOnlyGtt()throws Exception{
        x.awaiting=true;longOnly();
        assertEquals("DELIVERY_AWAITED",holding().data.getString("stateE"));
        assertTrue(holding().protectedNow());
    }
    @Test public void initialThenAdditionalFillAndWeightedTrail()throws Exception{
        legacyPair();x.price=101;signal(SELL);
        assertEquals(c.real.last,-398,x.mis);assertEquals(200,x.delivery);
        var f=shortLeg();assertTrue(f.protectedNow());assertEquals(398,f.data.getLong("covered"));
        double basis=(200*100+198*101)/398.0;
        assertEquals(basis,f.data.getDouble("average"),1e-8);
        assertEquals(102,f.data.getDouble("confirmed"),1e-6);
        x.price=100.15;x.time+=90;f.reconcile(x.quote("ABC"));
        assertEquals(30,f.data.getInt("locked"));
        assertTrue(f.data.getDouble("confirmed")<basis);
        assertTrue(c.real.loss.view.risk().positions>=2);
        var copy=LiveFlow.recover(x,c.real.ledger,f.key);
        copy.reconcile(null);assertTrue(copy.protectedNow());assertEquals(1,Collections.frequency(x.operations,"MISA"));
    }
    @Test public void stoppedShortReopensWithoutSellingDelivery()throws Exception{
        legacyPair();var first=shortLeg();x.price=99.7;first.reconcile(x.quote("ABC"));
        assertEquals(30,first.data.getInt("locked"));x.price=99.75;first.reconcile(x.quote("ABC"));
        assertTrue(first.flat());assertEquals(0,x.mis);
        signal(SELL);assertNotSame(first,shortLeg());assertTrue(shortLeg().protectedNow());
        assertEquals(-200,x.mis);assertEquals(200,x.delivery);assertFalse(holding().data.optBoolean("exit"));
    }
    @Test public void partialAddProtectsConfirmedQuantityOnly()throws Exception{
        legacyPair();x.partial=true;x.price=101;signal(SELL);
        assertEquals(-203,x.mis);
        shortLeg().reconcile(null);
        assertEquals(203,shortLeg().data.getLong("covered"));
        assertEquals(1,Collections.frequency(x.operations,"MISA"));assertTrue(shortLeg().protectedNow());
    }
    @Test public void ambiguousAdditionNeverResends()throws Exception{
        legacyPair();x.lossOnAdd=true;x.price=101;signal(SELL);assertFalse(c.real.armed);
        var f=LiveFlow.recover(x,c.real.ledger,shortLeg().key);f.reconcile(null);
        assertTrue(f.protectedNow());assertEquals(1,Collections.frequency(x.operations,"MISA"));
    }
    @Test public void missingGttAckBlocksSecondLegAndReplay()throws Exception{
        x.dropGtt=true;signal(BULL);assertEquals(200,x.delivery);assertEquals(0,x.mis);
        assertFalse(c.real.armed);assertFalse(holding().protectedNow());
        var copy=LiveFlow.recover(x,c.real.ledger,holding().key);
        assertThrows(ReadOnly.Fault.class,()->copy.reconcile(null));assertEquals(1,Collections.frequency(x.operations,"gttCreate"));
    }
    private void later(int total)throws Exception{
        x.initialBatch=40;
        var p=x.plan("ABC",false,10000,99,101,x.time+6000);
        var f=LiveFlow.prepare(x,c.real.ledger,p,"late"+total,true);
        f.enter();assertEquals(40,x.gtt.getInt("quantity"));assertFalse(f.protectedNow());
        x.delivery=total;
        x.book.get(f.data.getString("idE")).put("order_status",total==100?"EXECUTED":"CANCELLED")
            .put("remaining_quantity",0).put("filled_quantity",total).put("average_fill_price",99.95);
        f=LiveFlow.recover(x,c.real.ledger,f.key);
        for(int i=0;i<3;i++){x.time+=30;f.reconcile(null);}
        assertTrue(f.protectedNow());assertEquals(total,x.gtt.getInt("quantity"));
        assertEquals(total,f.data.getLong("covered"));
        assertEquals(1,Collections.frequency(x.operations,"gttCreate"));
        assertEquals(total==40?0:1,Collections.frequency(x.operations,"gttModify"));
        if(total>40)assertEquals(99.95,f.data.getDouble("average"),.00001);
    }
    @Test public void cancelAtFortyKeepsOriginalGtt()throws Exception{later(40);}
    @Test public void fillToSixtyFiveResizesOneGtt()throws Exception{later(65);}
    @Test public void fillToHundredResizesOneGtt()throws Exception{later(100);}
    @Test public void lateFillNeverChangesUnownedTerms()throws Exception{
        x.initialBatch=40;
        var f=LiveFlow.prepare(x,c.real.ledger,x.plan("ABC",false,10000,99,101,x.time+3000),"late",true);
        f.enter();x.gtt.put("quantity",33);
        x.delivery=100;x.book.get(f.data.getString("idE")).put("filled_quantity",100).put("order_status","EXECUTED");
        assertThrows(ReadOnly.Fault.class,()->f.reconcile(null));assertFalse(x.operations.contains("gttModify"));
    }
    @Test public void lostGttRecoversByExactReferenceOnly()throws Exception{
        x.dropGtt=true;signal(BULL);x.recoverAck=true;
        var f=LiveFlow.recover(x,c.real.ledger,holding().key);
        String ref=x.gtt.getString("reference_id");x.gtt.put("reference_id","someoneElse");
        assertThrows(ReadOnly.Fault.class,()->f.reconcile(null));assertFalse(f.data.has("gttId"));
        x.gtt.put("reference_id",ref);f.reconcile(null);assertTrue(f.protectedNow());
        assertEquals(1,Collections.frequency(x.operations,"gttCreate"));assertEquals(0,x.mis);
    }
    JSONObject child(LiveFlow f,int n)throws Exception{
        x.gtt.put("status","TRIGGERED");x.delivery=200-n;
        double limit=x.gtt.getJSONObject("order").getDouble("price");
        var row=new JSONObject().put("groww_order_id","child123").put("order_reference_id",f.ref+"G")
            .put("product","CNC").put("exchange","NSE").put("trading_symbol","ABC").put("segment","CASH")
            .put("transaction_type","SELL").put("order_type","LIMIT").put("price",limit)
            .put("quantity",200).put("filled_quantity",n).put("remaining_quantity",200-n)
            .put("order_status",n==200?"EXECUTED":"OPEN").put("average_fill_price",98);
        x.book.put("child123",row);return row;
    }
    @Test public void triggeredChildMustFillBeforeFlatEvenAfterRestart()throws Exception{
        legacyPair();var f=holding();child(f,75);
        assertThrows(ReadOnly.Fault.class,()->f.reconcile(null));assertEquals(125,f.remaining());
        assertFalse(f.protectedNow());assertFalse(f.flat());assertTrue(f.data.getBoolean("risk"));
        var copy=LiveFlow.recover(x,c.real.ledger,f.key);child(copy,200);copy.reconcile(null);
        assertTrue(copy.flat());assertEquals(200,copy.data.getLong("fillS"));assertEquals(-400,copy.data.getDouble("gross"),0);
        assertFalse(x.operations.contains("CNCX"));assertFalse(x.operations.contains("gttCancel"));
    }
    @Test public void triggeredForeignOrRejectedOrderNeverMarksFlat()throws Exception{
        legacyPair();var f=holding();child(f,200).put("product","MIS");
        assertThrows(ReadOnly.Fault.class,()->f.reconcile(null));assertFalse(f.flat());
        child(f,0).put("order_status","REJECTED").put("remaining_quantity",0);
        assertThrows(ReadOnly.Fault.class,()->f.reconcile(null));assertFalse(f.flat());
        assertFalse(x.operations.contains("CNCX"));
    }
    @Test public void customStartSurvivesRecoveryAndDoesNotChangeAnExistingLong()throws Exception{
        c.db.simpleSettings(true,55);set("sessionStartBps",55);longOnly();
        var f=holding();assertEquals(55,f.trailStartBps);assertEquals(55,LogBook.trade(f.data).getInt("trailStartBps"));
        x.price=100.50;f.reconcile(x.quote("ABC"));
        assertEquals(98,x.gtt.getDouble("trigger_price"),.00001);assertFalse(x.operations.contains("gttModify"));
        assertThrows(ReadOnly.Fault.class,()->c.real.standby.saveRules(true,10,false));
        c.real.armed=false;c.real.standby.saveRules(true,15,false);
        f=LiveFlow.recover(x,c.real.ledger,f.key);
        assertEquals(55,f.trailStartBps);assertEquals(15,c.db.trailStartBps());
        x.price=100.55;f.reconcile(x.quote("ABC"));
        assertEquals(100.55,x.gtt.getDouble("trigger_price"),.00001);
        x.price=100.75;f.reconcile(x.quote("ABC"));
        assertEquals(100.75,x.gtt.getDouble("trigger_price"),.00001);
        assertEquals(100.70,x.gtt.getJSONObject("order").getDouble("price"),.00001);
        assertEquals(0,x.mis);
    }
    @Test public void shortBelowOldThresholdUsesOneTickAndConfiguredIncrements()throws Exception{
        c.db.simpleSettings(true,15);set("sessionStartBps",15);
        signal(BEAR);var f=shortLeg();assertEquals(15,f.trailStartBps);
        x.price=99.90;f.reconcile(x.quote("ABC"));assertEquals(102,f.data.getDouble("confirmed"),.0001);
        x.price=99.85;f.reconcile(x.quote("ABC"));
        assertEquals(99.85,f.data.getDouble("confirmed"),.0001);
        assertEquals(99.90,f.data.getDouble("priceS"),.0001);
        x.price=99.75;f.reconcile(x.quote("ABC"));assertEquals(25,f.data.getInt("locked"));
        assertEquals(99.75,f.data.getDouble("confirmed"),.0001);
    }
    @Test public void mismatchedAlertCannotEnterUnderNewSettings()throws Exception{
        var old=h.capture(c.db,BULL,x.time);
        c.db.simpleSettings(true,60);set("sessionStartBps",60);
        assertTrue(c.real.route(old,true));settle();assertTrue(x.operations.isEmpty());
    }
    @Test public void oneTickTrailOnBothSides()throws Exception{
        legacyPair();var f=holding();x.price=100.3;f.reconcile(x.quote("ABC"));
        assertEquals(100.25,x.gtt.getJSONObject("order").getDouble("price"),.00001);
        x.price=99.70;var s=shortLeg();s.reconcile(x.quote("ABC"));
        assertEquals(99.70,s.data.getDouble("confirmed"),.0001);
        assertEquals(99.75,s.data.getDouble("priceS"),.0001);
    }
    @Test public void oldDailyChangeDoesNotBorrowDepthTimestamp()throws Exception{
        var fast=new LiveFlow.Price(103.2,103.25,x.time,1000,1000,0,0);
        var rest=new LiveFlow.Price(102.90,102.95,x.time-8000,1000,1000,80,120,new ShortRule(2.9,false));
        var q=DepthBook.combine(rest,fast,x.time);assertTrue(q.usable(x.time));assertFalse(q.move().known());
        assertThrows(ShortRule.Held.class,()->LiveFlow.plan("ABC",true,20000,103,104,x.time+5000,.05,0,q,50000,50000,
            (v,n)->v*n,x::now));
        var recent=new LiveFlow.Price(102.90,102.95,x.time-2950,1000,1000,80,120,new ShortRule(2.9,false));
        var q2=DepthBook.combine(recent,fast,x.time);
        assertThrows(ReadOnly.Fault.class,()->LiveFlow.plan("ABC",true,20000,103,104,x.time+5000,.05,0,q2,
            50000,50000,(v,n)->{x.time+=51;return v*n;},x::now));
    }
    @Test public void extraShortBlockedByDayChange()throws Exception{
        legacyPair();x.change=new ShortRule(3.1,true);signal(SELL);
        assertEquals(-200,x.mis);assertEquals(200,x.delivery);assertTrue(shortLeg().protectedNow());
    }
    @Test public void cncHoldsThroughCutoffAndValidatesExistingProtection()throws Exception{
        legacyPair();x.price=100.3;var f=holding();f.reconcile(x.quote("ABC"));
        assertEquals(30,f.data.getInt("locked"));assertEquals(100.30,x.gtt.getDouble("trigger_price"),.00001);
        x.time=Rules.time(x.time).withHour(15).withMinute(12).toInstant().toEpochMilli();
        f.reconcile(x.quote("ABC"));shortLeg().reconcile(x.quote("ABC"));
        assertTrue(shortLeg().flat());assertEquals(200,x.delivery);assertTrue(f.protectedNow());
        x.gtt.put("status","TRIGGERED");
        assertThrows(ReadOnly.Fault.class,()->f.reconcile(null));assertFalse(f.protectedNow());
        assertFalse(x.operations.contains("CNCX"));
    }
    @Test public void protectedHoldingCarriesWithPreviousCloseAsDailyBasis()throws Exception{
        legacyPair();var f=holding();x.price=101;f.reconcile(x.quote("ABC"));
        double before=f.data.getDouble("confirmed");
        x.time+=86400000L;
        var q=new JSONObject().put("last_price",100).put("day_change",-1.25)
            .put("lower_circuit_limit",80).put("upper_circuit_limit",130);
        DeliveryStop.verify(f,x.gtt);
        DeliveryStop.carry(f,q,Rules.day(x.time));f.save();
        var restored=LiveFlow.recover(x,c.real.ledger,f.key);
        assertTrue(restored.protectedNow());assertEquals(before,restored.data.getDouble("confirmed"),.00001);
        assertEquals(101.25,restored.data.getDouble("dayBase"),0);
        assertEquals("2026-12-30",restored.data.getString("entryDay"));
        assertTrue(restored.data.getBoolean("carried"));
        assertEquals(1,Collections.frequency(x.operations,"gttCreate"));
        x.delivery=0;
        assertThrows(ReadOnly.Fault.class,()->DeliveryStop.verify(restored,x.gtt));
    }
    @Test public void overnightSellAccountsForTodaysMoveAndOriginalGross()throws Exception{
        legacyPair();var f=holding();x.time+=86400000L;
        var live=new JSONObject().put("last_price",98).put("day_change",-3);
        DeliveryStop.beginDay(f,live,Rules.day(x.time));f.save();
        var copy=LiveFlow.recover(x,c.real.ledger,f.key);
        child(copy,200);DeliveryStop.verify(copy,x.gtt);
        assertTrue(copy.flat());assertEquals(-400,copy.data.getDouble("gross"),.01);
        var total=new LiveRisk(c.real.ledger).total(x.owner(),Rules.day(x.time),x.time,List.of(copy));
        assertEquals(-600,total.realized,.01);assertFalse(total.incomplete);
    }
    @Test public void carryUsesExactGttStatusWhenListOmitsPriorDay()throws Exception{
        legacyPair();var f=holding();f.data.put("carried",true);
        var expected=ProductBook.expected(f,null);var dt=new StockScopeChecks.Data(){
            @Override public JSONObject read(ReadOnly.Route r,String key)throws Exception{
                if(r==ReadOnly.Route.GTT){assertEquals("gtt_test",key);return x.gtt;}
                return super.read(r,key);
            }
        };
        dt.holdings.put(new JSONObject().put("trading_symbol","ABC").put("quantity",200));
        BrokerReads.inventory(dt,StockScope.one("ABC")).verify("ABC",new JSONArray(),expected,dt);
        x.gtt.put("smart_order_id","not_ours");
        assertThrows(ReadOnly.Fault.class,()->BrokerReads.inventory(dt,StockScope.one("ABC")).verify("ABC",new JSONArray(),expected,dt));
    }
    @Test public void sellGetsFullBudgetOnlyAfterBuy()throws Exception{
        c.db.limits(36000,"",0);signal(BULL);assertEquals(360,x.delivery);assertEquals(0,x.mis);signal(SELL);
        assertEquals(-360,x.mis);assertEquals(360,x.delivery);
        assertFalse(x.operations.contains("MISA"));assertTrue(shortLeg().protectedNow());
    }
    @Test public void sellSkippedIfCombinedRiskTooHigh()throws Exception{
        c.db.limits(50000,"",0);signal(BULL);assertEquals(500,x.delivery);signal(SELL);
        assertEquals(0,x.mis);assertTrue(holding().protectedNow());
        assertTrue(c.real.last,c.real.last.contains(DayRisk.SKIP));
    }
    @Test public void cncTriggerFailurePreventsDuplicateSale()throws Exception{
        legacyPair();x.gtt.put("status","TRIGGERED");holding().requestExit("User exit");
        assertThrows(ReadOnly.Fault.class,()->holding().reconcile(x.quote("ABC")));
        assertFalse(x.operations.contains("CNCX"));assertFalse(x.operations.contains("gttCancel"));
    }
    @Test public void sameStockExternalHoldingStopsEntry()throws Exception{
        var proof=ProductBook.expected(null,null);
        var holdings=new JSONArray().put(new JSONObject().put("trading_symbol","ABC").put("quantity",20));
        assertThrows(ReadOnly.Fault.class,()->proof.verify("ABC",new JSONArray(),holdings,new JSONArray(),new JSONArray(),new JSONArray()));
    }
    @Test public void rejectsWrongGttProduct()throws Exception{
        x.wrong=true;signal(BULL);assertEquals(0,x.mis);assertFalse(holding().protectedNow());
    }
    @Test public void standbyCannotTradeBeforeOpenOrOnRecoveredPosts()throws Exception{
        long pre=Rules.time(x.time).withHour(9).withMinute(14).withSecond(50).toInstant().toEpochMilli();
        assertTrue(Standby.preOpen(pre));assertFalse(Rules.start(pre));
        assertTrue(Rules.start(pre+10000));assertFalse(c.real.standby.enabled());
        var old=h.capture(c.db,BULL,x.time);assertTrue(c.real.route(old,false));settle();assertEquals(0,x.delivery);
        c.real.armed=false;assertFalse(c.real.standby.matches());
        assertThrows(ReadOnly.Fault.class,()->c.real.standby.activate());
    }
    @Test public void strictRedirectAndDepthOnlyBook()throws Exception{
        assertTrue(ReadOnly.socketAlias("/v1/api/apex/v1/socket/token/create"));
        assertFalse(ReadOnly.socketAlias("https://example.org/v1/api/apex/v1/socket/token/create"));
        assertFalse(ReadOnly.socketAlias("https://api.groww.in/v1/order/create"));
        var q=new JSONObject().put("last_trade_time",x.time-26000).put("lower_circuit_limit",80).put("upper_circuit_limit",120);
        var buy=new JSONArray("[{\"price\":99,\"quantity\":800},{\"price\":100,\"quantity\":7}]");
        var sell=new JSONArray("[{\"price\":101,\"quantity\":700},{\"price\":100.1,\"quantity\":12}]");
        q.put("depth",new JSONObject().put("buy",buy).put("sell",sell));
        var p=BrokerReads.quote(q);assertFalse(p.usable(x.time));assertEquals(7,p.bids());assertEquals(12,p.offers());
        assertEquals(100,p.bid(),0);assertEquals(100.1,p.ask(),0);
        assertTrue(DepthBook.combine(p,x.quote("ABC"),x.time).usable(x.time));
        q.put("bid_price",105);assertThrows(ReadOnly.Fault.class,()->BrokerReads.quote(q));
        q.remove("depth");q.remove("bid_price");assertThrows(ReadOnly.Fault.class,()->BrokerReads.quote(q));
    }
}
