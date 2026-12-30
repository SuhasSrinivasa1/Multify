package com.multify.intraday;

import android.content.SharedPreferences;
import java.io.IOException;
import java.util.*;
import org.json.JSONObject;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

/** Hermetic tests only. Requests cannot escape this in-memory broker. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class MisTrialChecks {
    SharedPreferences store;TrialWire mock;
    static final class TrialWire implements MisTrial.Wire{
        final Map<String,JSONObject> orders=new HashMap<>();
        int posts,creates,mods,cancels,readBacks;
        boolean loseAck,omitId,stuck,reject,triggerRace,partialStop,loseChange;
        long net;
        public long net(String sym){return net;}
        JSONObject by(String side){return orders.get("broker"+side);}
        void fill(String side,int qty,boolean done)throws Exception{
            JSONObject row=by(side);int old=row.getInt("filled_quantity");
            row.put("order_status",done?"EXECUTED":"OPEN").put("filled_quantity",qty)
                .put("remaining_quantity",row.getInt("quantity")-qty).put("average_fill_price",100);
            net+=(row.getString("transaction_type").equals("BUY")?1:-1)*(qty-old);
        }
        public JSONObject call(String path,JSONObject body)throws Exception{
            if(body==null){
                if(path.startsWith("order/status/reference/")){
                    readBacks++;
                    String ref=path.split("/")[3].split("[?]")[0];
                    return by(ref.substring(ref.length()-1));
                }
                assertTrue(path.startsWith("order/detail/"));
                return orders.get(path.split("/")[2].split("[?]")[0]);
            }
            posts++;
            if(path.equals("order/create")){
                creates++;
                assertEquals("MIS",body.getString("product"));assertEquals("DAY",body.getString("validity"));
                String ref=body.getString("order_reference_id"),suffix=ref.substring(ref.length()-1);
                String id="broker"+suffix;assertFalse(orders.containsKey(id));
                JSONObject row=new JSONObject(body.toString()).put("groww_order_id",id)
                    .put("filled_quantity",0).put("remaining_quantity",body.getLong("quantity"))
                    .put("order_status",suffix.equals("S")?(reject?"REJECTED":"TRIGGER_PENDING"):"ACKED");
                orders.put(id,row);
                if(suffix.equals("X"))fill("X",row.getInt("quantity"),true);
                if(loseAck){loseAck=false;throw new IOException("Lost create acknowledgement");}
                return omitId?new JSONObject():row;
            }
            JSONObject stop=by("S");assertEquals("brokerS",body.getString("groww_order_id"));
            if(path.equals("order/modify")){
                mods++;
                if(!stuck)stop.put("quantity",body.getLong("quantity")).put("remaining_quantity",body.getLong("quantity"))
                    .put("trigger_price",body.getDouble("trigger_price")).put("price",body.getDouble("price"));
                if(loseChange){loseChange=false;throw new IOException("Lost amendment acknowledgement");}
            }else{
                assertEquals("order/cancel",path);cancels++;
                if(triggerRace)fill("S",stop.getInt("quantity"),true);
                else if(!stuck){
                    if(partialStop)fill("S",3,false);
                    stop.put("order_status","CANCELLED");
                }
            }
            return stop;
        }
    }
    @Before public void setup(){
        store=RuntimeEnvironment.getApplication().getSharedPreferences("broker_fixture",0);
        assertTrue(store.edit().clear().commit());mock=new TrialWire();
    }
    MisTrial trial(boolean shortSide)throws Exception{
        return new MisTrial(mock,store,new Ticket("ABC",shortSide,10,100,shortSide?101:99,1000),"Campaign001");
    }
    interface Action{void run()throws Exception;}
    void blocked(Action action)throws Exception{
        try{action.run();fail("Expected reconciliation hold");}catch(IOException expected){}
    }
    MisTrial protectedLong()throws Exception{
        var trial=trial(false);trial.enter(200);mock.fill("E",10,true);trial.protect(99,98.9);return trial;
    }
    @Test public void restartAfterLostResponse()throws Exception{
        mock.loseAck=true;blocked(()->trial(false).enter(200));
        assertEquals("ACKED",trial(false).enter(200).status());
        blocked(()->trial(false).protect(99,98.9));
        assertEquals(1,mock.posts);assertEquals(1,mock.readBacks);
    }
    @Test public void missingIdResolvedBeforeStopAndPartialResize()throws Exception{
        mock.omitId=true;var t=trial(false);t.enter(200);mock.fill("E",4,false);
        assertEquals(4,t.protect(99,98.9).qty());blocked(()->t.book(100));
        mock.fill("E",10,true);assertEquals(10,t.protect(99,98.9).qty());
        assertEquals(2,mock.readBacks);assertEquals(2,mock.creates);assertEquals(1,mock.mods);
        blocked(()->t.protect(98,97.9));assertEquals(1,mock.mods);
    }
    @Test public void brokerConfirmationRequiredForEachChange()throws Exception{
        var t=protectedLong();mock.stuck=true;
        blocked(()->t.protect(99.5,99.4));blocked(()->trial(false).protect(99.6,99.5));
        blocked(()->t.book(101));assertEquals(0,mock.cancels);assertEquals(1,mock.mods);
    }
    @Test public void lostAmendmentResponseRecoveredByReadingStop()throws Exception{
        var t=protectedLong();mock.loseChange=true;blocked(()->t.protect(99.5,99.4));
        assertEquals(99.5,trial(false).protect(99.5,99.4).trigger(),.000001);
        assertEquals(1,mock.mods);assertEquals(2,mock.creates);
    }
    @Test public void noSellIfStopWins()throws Exception{
        var t=protectedLong();mock.triggerRace=true;
        assertEquals("FLAT",t.book(102));assertEquals("FLAT",trial(false).book(102));
        assertEquals(0,mock.net);assertNull(mock.by("X"));assertEquals(1,mock.cancels);
    }
    @Test public void cancelWaitsForConfirmation()throws Exception{
        var t=protectedLong();mock.stuck=true;blocked(()->t.book(102));blocked(()->trial(false).book(102));
        assertEquals(1,mock.cancels);assertNull(mock.by("X"));
    }
    @Test public void sellOnlyTheRemainder()throws Exception{
        var t=protectedLong();mock.partialStop=true;assertEquals("FLAT",t.book(101));
        assertEquals("FLAT",trial(false).book(101));
        assertEquals(7,mock.by("X").getInt("quantity"));assertEquals(3,mock.creates);assertEquals(0,mock.net);
    }
    @Test public void protectedLadderOnBothSidesSurvivesLostResponse()throws Exception{
        for(boolean selling:new boolean[]{false,true}){
            assertTrue(store.edit().clear().commit());mock=new TrialWire();
            var plan=new Ticket("ABC",selling,10,100,selling?102:98,1000);
            var broker=new MisTrial(mock,store,plan,"Campaign009");
            broker.enter(400);mock.fill("E",4,false);
            var fills=new StepStop.Fills();fills.add(4,100);
            var first=new StepStop(fills.average(),!selling,.05,StepStop.HARD);
            int sign=selling?-1:1;
            assertEquals(4,broker.protect(first.stop(),first.stop()-sign*.05).qty());
            mock.fill("E",10,true);fills.add(6,100);
            var ladder=new StepStop(fills.average(),!selling,.05,StepStop.HARD);
            assertEquals(10,broker.protect(ladder.stop(),ladder.stop()-sign*.05).qty());
            assertFalse(ladder.update(100+sign*.50));assertTrue(ladder.armed());
            assertEquals(100+sign*.50,broker.protect(ladder.stop(),ladder.stop()-sign*.05).trigger(),1e-7);
            assertFalse(ladder.update(100+sign*.81));mock.loseChange=true;
            blocked(()->broker.protect(ladder.stop(),ladder.stop()-sign*.05));
            var recovered=new MisTrial(mock,store,plan,"Campaign009");
            assertEquals(100+sign*.80,recovered.protect(ladder.stop(),ladder.stop()-sign*.05).trigger(),1e-7);
            assertEquals(2,mock.creates);assertEquals(3,mock.mods);
            mock.fill("S",10,true);assertEquals("FLAT",recovered.book(100));assertNull(mock.by("X"));
        }
    }
    @Test public void shortUsesBuyStopAndCover()throws Exception{
        var t=trial(true);t.enter(400);mock.fill("E",10,true);
        assertEquals(-10,mock.net);t.protect(101,101.1);t.protect(100.5,100.6);
        blocked(()->t.protect(100.7,100.8));assertEquals("BUY",mock.by("S").getString("transaction_type"));
        assertEquals("FLAT",t.book(99));assertEquals("BUY",mock.by("X").getString("transaction_type"));
        assertEquals(0,mock.net);
    }
    @Test public void rejectForeignAndUnprotected()throws Exception{
        var t=trial(false);blocked(()->t.enter(1001));
        mock.net=1;blocked(()->t.enter(200));assertEquals(0,mock.posts);
        mock.net=0;t.enter(200);mock.fill("E",10,true);mock.reject=true;
        blocked(()->t.protect(99,98.9));blocked(()->t.book(101));assertEquals(2,mock.creates);
        mock.by("E").put("product","CNC");blocked(()->t.lookup("E"));
    }
}
