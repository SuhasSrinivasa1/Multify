package com.multify.intraday;
import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.json.*;
import java.util.concurrent.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class BrokerReadsChecks {
    final long now=AndroidChecks.when();
    static final class Fixture implements BrokerReads.Reader{
        CountDownLatch gate;
        long clock;
        JSONArray positions=new JSONArray(),orders=new JSONArray(),smart=new JSONArray();
        public JSONObject read(ReadOnly.Route route,String sym)throws Exception{
            if(gate!=null){
                gate.countDown();
                if(!gate.await(3,TimeUnit.SECONDS))throw new Exception("Checks ran serially");
            }
            return switch(route){
                case ORDERS -> new JSONObject().put("order_list",orders);
                case ACTIVE_OCO -> new JSONObject().put("orders",smart);
                case POSITIONS -> new JSONObject().put("positions",positions);
                case MARGIN -> new JSONObject().put("clear_cash",5000).put("equity_margin_details",
                    new JSONObject().put("mis_balance_available",4500));
                case QUOTE -> AndroidChecks.quote(clock,100,100.05).put("lower_circuit_limit",80).put("upper_circuit_limit",120);
                default -> throw new Exception("Unexpected read");
            };
        }
    }
    @Test public void independentChecksOverlap()throws Exception{
        Fixture r=new Fixture();r.clock=now;r.gate=new CountDownLatch(5);
        var b=BrokerReads.preflight(r,"ABC",now,42);
        assertEquals(0,r.gate.getCount());
        assertEquals(42,b.snapshot().generation());assertEquals(4500,b.snapshot().funds(),0);
        assertTrue(b.quote().usable(now));
    }
    @Test public void pairedInspectionReadsOverlap()throws Exception{
        var gate=new CountDownLatch(2);
        var proof=BrokerReads.inspectStop(()->{
            gate.countDown();if(!gate.await(3,TimeUnit.SECONDS))throw new Exception("Serial status");
            return new JSONObject().put("quantity",8);
        },()->{gate.countDown();if(!gate.await(3,TimeUnit.SECONDS))throw new Exception("Serial net");return -8L;},now);
        assertEquals(-8,proof.net());assertEquals(8,proof.row().getInt("quantity"));
    }
    private void rejected(Fixture r)throws Exception{
        try{BrokerReads.preflight(r,"ABC",now,42);fail("Unexpected entry permission");}
        catch(ReadOnly.Fault expected){}
    }
    @Test public void unfavourableBrokerStateBlocksNewRisk()throws Exception{
        var r=new Fixture();r.clock=now;
        var pos=new JSONObject().put("trading_symbol","ABC").put("exchange","NSE").put("product","MIS").put("quantity",1);
        r.positions.put(pos);rejected(r);
        pos.put("quantity",0);r.orders.put(new JSONObject().put("trading_symbol","ABC").put("order_status","OPEN"));rejected(r);
        r.orders=new JSONArray();r.smart.put(new JSONObject().put("trading_symbol","ABC"));rejected(r);
        r.smart=new JSONArray();r.positions.put(pos);rejected(r);
    }
    @Test public void onlyOrderIdentityCanWakeTheMatchingLeg()throws Exception{
        assertEquals("A",FeedWire.orderId(new byte[]{18,3,58,1,65}));
        assertEquals("",FeedWire.orderId(new byte[]{18,3,58,1,10}));
        assertEquals("",FeedWire.orderId(new byte[]{18,0}));
    }
}
