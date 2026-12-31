package com.multify.intraday;

import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.json.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class OrderReviewChecks {
    static JSONObject row(String state,int filled)throws Exception{
        return AccountChecks.row("do-not-log-id",state,filled).put("trading_symbol","ABC")
            .put("transaction_type","BUY").put("product","CNC").put("exchange","NSE")
            .put("remark","secret-remark").put("order_reference_id","do-not-log-ref");
    }
    static OrderReview.Report one(JSONObject row)throws Exception{
        return OrderReview.inspect(new JSONArray().put(row),new JSONArray(),null);
    }
    @Test public void zeroAndClosedOrdersDoNotBlock()throws Exception{
        JSONArray a=new JSONArray();
        assertTrue(OrderReview.inspect(a,new JSONArray(),null).clear());
        for(String status:new String[]{"EXECUTED","COMPLETED","REJECTED","FAILED","CANCELLED"})
            a.put(row(status,OrderReview.filledStatus(status)?20:0));
        BrokerReads.inspect(a,new JSONArray(),null);
        assertFalse(one(row("REJECTED",1)).clear());
        assertFalse(one(row("EXECUTED",19)).clear());
    }
    @Test public void confirmedDeliveryIsNotAnOpenOrder()throws Exception{
        var fill=row("DELIVERY_AWAITED",20);
        assertTrue(one(fill).clear());assertEquals(1,one(fill).delivery());
        assertTrue(BrokerBook.read(new JSONArray().put(fill),new JSONArray()).quiet());
        assertTrue(GrowwOrders.terminal("DELIVERY_AWAITED"));
        BrokerReads.inspect(new JSONArray().put(fill),new JSONArray(),null);
    }
    @Test public void unclearDeliveryRemainsBlocked()throws Exception{
        String state="DELIVERY_AWAITED";
        for(JSONObject bad:new JSONObject[]{row(state,19),row(state,0),row(state,20).put("quantity",0),
            row(state,20).put("product","MIS"),row(state,20).put("transaction_type",""),
            row(state,20).put("segment","FNO"),row(state,20).put("remaining_quantity",1),
            row(state,20).put("quantity",20.25),row(state,20).put("trading_symbol","")})
            assertFalse(bad.toString(),one(bad).clear());
        for(String key:new String[]{"quantity","filled_quantity","remaining_quantity","product","segment","trading_symbol"}){
            var fill=row(state,20);fill.remove(key);assertFalse(key,one(fill).clear());
        }
    }
    @Test public void reviewShowsTriggerAndQuantitiesWithoutIdentifiers()throws Exception{
        var row=row("TRIGGER_PENDING",3);
        var report=one(row);
        var err=assertThrows(ReadOnly.Fault.class,report::requireClear);
        assertTrue(err.label.contains("ABC CNC BUY"));
        assertTrue(err.label.contains("TRIGGER_PENDING"));
        assertTrue(err.label.contains("filled 3/20"));assertTrue(err.label.contains("remaining 17"));
        assertFalse(report.display().contains("do-not-log"));assertFalse(report.display().contains("secret-remark"));
        for(String status:new String[]{"OPEN","NEW","ACKED","CANCELLATION_REQUESTED","MODIFICATION_REQUESTED","PENDING","UNLISTED_VALUE"}){
            var unresolved=one(row(status,0));assertFalse(unresolved.clear());
            assertFalse(unresolved.display().contains("UNLISTED_VALUE"));
        }
    }
    @Test public void activeOcoAndWorkingOrdersAreStillGuarded()throws Exception{
        var a=new JSONArray().put(row("OPEN",2));var empty=new JSONArray();
        BrokerReads.inspect(a,empty,"XYZ");
        assertThrows(ReadOnly.Fault.class,()->BrokerReads.inspect(a,empty,null));
        assertThrows(ReadOnly.Fault.class,()->BrokerReads.inspect(a,empty,"ABC"));
        var active=new JSONArray().put(new JSONObject().put("trading_symbol","ABC"));
        assertThrows(ReadOnly.Fault.class,()->BrokerReads.inspect(empty,active,null));
        assertTrue(OrderReview.inspect(a,active,null).display().contains("ABC · active OCO"));
        assertTrue(OrderReview.inspect(a,active,null).warning().contains("1 more"));
        while(a.length()<100)a.put(row("EXECUTED",20));
        assertThrows(ReadOnly.Fault.class,()->BrokerReads.inspect(a,empty,null));
    }
    @Test public void orderCheckOnlyReadsBothAccountLists()throws Exception{
        List<ReadOnly.Route> calls=new CopyOnWriteArrayList<>();
        var report=OrderReview.read((route,symbol)->{
            calls.add(route);
            return switch(route){
                case ORDERS->new JSONObject().put("order_list",new JSONArray().put(row("DELIVERY_AWAITED",20)));
                case ACTIVE_OCO->new JSONObject().put("orders",new JSONArray());
                default->throw new IllegalStateException();
            };
        },"ABC",null);
        assertTrue(report.clear());assertEquals(2,calls.size());
        assertTrue(calls.containsAll(Arrays.asList(ReadOnly.Route.ORDERS,ReadOnly.Route.ACTIVE_OCO)));
        assertThrows(JSONException.class,()->OrderReview.read((r,s)->new JSONObject(),"ABC",null));
    }
}
