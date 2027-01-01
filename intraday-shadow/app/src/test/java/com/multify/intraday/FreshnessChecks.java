package com.multify.intraday;

import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.json.*;
import java.util.concurrent.atomic.*;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class FreshnessChecks {
    final long opened=AndroidChecks.when(),until=opened+Ticket.ALERT_AGE;
    long clock=opened+2250;
    List<String> events=new ArrayList<>();
    LiveFlow.Price quote(long stamp)throws Exception{
        return BrokerReads.quote(AndroidChecks.quote(stamp,1937.10,1938.50)
            .put("lower_circuit_limit",1548.4).put("upper_circuit_limit",2322.6)
            .put("bid_quantity",5).put("offer_quantity",9).put("last_price",1938.6)
            .put("day_change",3.1).put("day_change_perc",.1601653));
    }
    LiveFlow.Price stream(){return new LiveFlow.Price(1937.15,1938.45,clock-200,12,17,0,0);}
    @Test public void delayedAccountNeedsNewEvidenceNeverNewDeadline()throws Exception{
        var stale=quote(clock-8095);
        assertThrows(EntryPrices.Refresh.class,()->EntryPrices.select(stale,false,opened,until,()->clock,
            ()->null,()->{throw new AssertionError();},()->fail(),events::add));
        assertTrue(events.get(0).contains("8095"));assertTrue(EntryPrices.mayRestart(0,clock,until));
        long again=clock+80;clock=again+500;
        var q=EntryPrices.select(quote(clock-150),false,again,until,()->clock,()->null,()->null,()->fail(),events::add);
        assertTrue(q.usable(clock));assertEquals(9,q.offers());
        assertFalse(EntryPrices.mayRestart(2,clock,until));
        assertFalse(EntryPrices.mayRestart(1,until-380,until));
        assertThrows(EntryPrices.Refresh.class,()->EntryPrices.validate(again,again+2500,until));
        assertThrows(ReadOnly.Fault.class,()->EntryPrices.validate(again,until,until));
    }
    @Test public void freshDepthKeepsItsOwnTimeAndCannotRefreshDayChange()throws Exception{
        var stale=quote(clock-8095);
        var q=EntryPrices.select(stale,false,opened,until,()->clock,this::stream,()->null,()->fail(),events::add);
        assertEquals(17,q.offers());assertEquals(clock-200,q.stamp());assertFalse(q.move().known());
        assertEquals(1548.4,q.lower(),.00001);
        assertThrows(EntryPrices.Refresh.class,()->EntryPrices.select(stale,true,opened,until,()->clock,this::stream,
            ()->null,()->fail(),events::add));
        var fresh=DepthBook.combine(quote(clock-2900),stream(),clock);
        assertTrue(EntryPrices.usable(fresh,clock,true));assertFalse(EntryPrices.usable(fresh,clock+101,true));
        assertTrue(EntryPrices.usable(fresh,clock+101,false));
        var depth=new FeedWire.Depth(clock-200,new FeedWire.Level(1937,12),new FeedWire.Level(1938,18));
        JSONObject snapshot=LogBook.snapshot("ABC",depth.quote(),"STREAM","");
        assertEquals(clock-200,snapshot.getLong("book_time"));assertFalse(snapshot.has("last_trade_time"));
    }
    @Test public void lateTickWinsBeforeNextPoll()throws Exception{
        clock=opened+400;var source=new AtomicReference<LiveFlow.Price>();
        var q=EntryPrices.select(quote(clock-4000),false,opened,until,()->clock,source::get,
            ()->{throw new AssertionError();},()->{clock+=120;source.set(stream());},events::add);
        assertEquals(clock-200,q.stamp());assertEquals(17,q.offers());
    }
    @Test public void overThreePercentIsNeverRetried()throws Exception{
        var fresh=new LiveFlow.Price(103.2,103.3,clock,50,50,80,120,new ShortRule(3.2,true,clock));
        assertThrows(ShortRule.Held.class,()->EntryPrices.select(fresh,true,opened,until,()->clock,()->null,
            ()->{throw new AssertionError();},()->fail(),events::add));
    }
    @Test public void unsuccessfulFastPollsAreBounded()throws Exception{
        clock=opened+250;var polls=new AtomicInteger();
        var stale=quote(clock-6000);
        assertThrows(EntryPrices.Refresh.class,()->EntryPrices.select(stale,false,opened,until,()->clock,()->null,
            ()->{polls.incrementAndGet();return stale;},()->clock+=120,events::add));
        assertEquals(2,polls.get());
    }
    @Test public void marginPreviewOverlapsInventoryAndOnlyMatchesExactTerms()throws Exception{
        var gate=new java.util.concurrent.CountDownLatch(1);
        var calls=new AtomicInteger();
        var cost=new EntryPrices.Cost((price,n)->{calls.incrementAndGet();gate.countDown();return price*n;});
        var slow=new StockScopeChecks.Data(){
            @Override public JSONObject read(ReadOnly.Route r,String key)throws Exception{
                if(r==ReadOnly.Route.HOLDINGS&&!gate.await(3,java.util.concurrent.TimeUnit.SECONDS))
                    throw new Exception("Estimate was serialized behind holdings");
                return super.read(r,key);
            }
        };
        var bundle=BrokerReads.products(slow,"ABC",opened,0L,ProductBook.expected(null,null),
            q->cost.preview(q,opened,false,10000,.05,0));
        assertEquals(0,gate.getCount());assertEquals(1,calls.get());
        assertEquals(100.05,bundle.quote().ask(),.00001);
        assertEquals(99*100.05,cost.required(100.05,99),.00001);assertEquals(1,calls.get());
        assertEquals(99*100.1,cost.required(100.1,99),.00001);assertEquals(2,calls.get());
        assertEquals(98*100.05,cost.required(100.05,98),.00001);assertEquals(3,calls.get());
    }
    @Test public void failedEstimateDoesNotAllowNewEntryOrRepeatRequest()throws Exception{
        var calls=new AtomicInteger();
        var cost=new EntryPrices.Cost((p,n)->{calls.incrementAndGet();throw new ReadOnly.Fault("Denied");});
        cost.preview(quote(clock),clock,false,10000,.1,0);
        assertThrows(ReadOnly.Fault.class,()->cost.required(1938.5,5));
        assertEquals(1,calls.get());
    }
    @Test public void marginCannotOutliveSnapshot()throws Exception{
        var p=quote(clock-150);
        assertThrows(EntryPrices.Refresh.class,()->LiveFlow.plan("ABC",false,10000,1935.9,1937.9,
            opened+2499,.1,0,p,50000,50000,(price,n)->{clock+=300;return n*price;},()->clock));
    }
}
