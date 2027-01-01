package com.multify.intraday;

import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowNetwork;
import org.robolectric.shadows.ShadowSystemClock;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.time.Duration;
import android.content.Context;
import android.net.Network;
import okhttp3.*;
import okio.ByteString;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class StreamChecks {
    static final String MOCK="mock.header.signature";
    static JSONObject auth()throws Exception{return new JSONObject().put("token",MOCK);}
    @Test public void validTicketNeverRequiresAnOrderId()throws Exception{
        for(String name:new String[]{"token","socketToken","socket_token","jwt"}){
            var ticket=new JSONObject().put(name,MOCK);
            for(JSONObject body:new JSONObject[]{ticket,new JSONObject().put("payload",ticket),
                    new JSONObject().put("status","SUCCESS").put("data",new JSONObject().put("payload",ticket))}){
                FeedAuth parsed=FeedAuth.parse(body);
                assertEquals(MOCK,parsed.token);assertNull(parsed.orders);
                assertFalse(parsed.toString().contains(MOCK));assertFalse(parsed.summary.contains(MOCK));
            }
        }
        var wrapped=new JSONObject().put("subscriptionId","X/y+Z==").put("payload",auth());
        assertEquals(FeedWire.ORDERS+"X/y+Z==",FeedAuth.parse(wrapped).orders);
        assertEquals(FeedWire.ORDERS+"ABC-123",FeedAuth.parse(auth().put("subscription_id","ABC-123")).orders);
    }
    @Test public void noTopicOrCommandInjection()throws Exception{
        for(Object value:new Object[]{"a b","a.b","*","a>","unsafe\r\nSUB foo 8","null","",7,new JSONObject(),JSONObject.NULL}){
            var parsed=FeedAuth.parse(auth().put("subscriptionId",value));
            assertNull(parsed.orders);assertEquals(MOCK,parsed.token);
        }
        assertNull(FeedAuth.parse(auth().put("subscription_id","first").put("subscriptionId","other")).orders);
        assertNull(FeedAuth.parse(auth().put("subscriptionId","x".repeat(257))).orders);
    }
    @Test public void failuresAreSpecificAndDoNotEchoValues()throws Exception{
        invalid(auth().put("status","FAILURE"),FeedAuth.Issue.REJECTED);
        invalid(auth().put("error","private-error"),FeedAuth.Issue.REJECTED);
        invalid(new JSONObject().put("payload",auth().put("success",false)),FeedAuth.Issue.REJECTED);
        invalid(new JSONObject().put("subscriptionId","any"),FeedAuth.Issue.NO_SOCKET_TOKEN);
        invalid(auth().put("token",MOCK+"\r\n"),FeedAuth.Issue.BAD_SOCKET_TOKEN);
        invalid(auth().put("token",new JSONObject()),FeedAuth.Issue.BAD_SOCKET_TOKEN);
        invalid(auth().put("payload",new JSONObject().put("token",MOCK+".2")),FeedAuth.Issue.CONFLICTING_TOKENS);
        invalid(auth().put("payload",2),FeedAuth.Issue.BAD_ENVELOPE);
    }
    void invalid(JSONObject root,FeedAuth.Issue issue){
        var e=assertThrows(FeedAuth.Invalid.class,()->FeedAuth.parse(root));
        assertEquals(issue,e.issue);assertEquals(issue.name(),e.getMessage());
    }
    @Test public void onlyOneCanonicalAlternateAndBoundedBackoff(){
        assertEquals("https://api.groww.in/v1/api/apex/v1/socket/token/create",ReadOnly.socketPath(false));
        assertTrue(ReadOnly.socketAlias(ReadOnly.socketPath(true),true));
        assertFalse(ReadOnly.socketAlias(ReadOnly.socketPath(false),true));
        assertFalse(ReadOnly.socketAlias(ReadOnly.socketPath(true)+"?redirect",true));
        assertFalse(ReadOnly.socketAlias("//api.groww.in/v1/api/apex/v1/socket/token/create/",true));
        assertEquals(1000,GrowwFeed.delay(0));assertEquals(2000,GrowwFeed.delay(1));assertEquals(30000,GrowwFeed.delay(49));
    }
    static class TestApi extends ReadOnly {
        Network pin=ShadowNetwork.newInstance(34);boolean matched=true;
        JSONObject ticket;int requests;
        TestApi(Context c){super(c);}
        @Override Network network(){return pin;}
        @Override boolean valid(){return matched;}
        @Override boolean sameNetwork(){return matched;}
        @Override void master(){}
        @Override JSONObject socketTicket(String publicKey,Network network,long version)throws Exception{
            requests++;assertEquals(56,publicKey.length());assertEquals(pin,network);assertEquals(epoch,version);
            return ticket;
        }
    }
    static final class Wire implements WebSocket {
        final Request request;final WebSocketListener listener;
        String sent="";boolean stopped;
        Wire(Request request,WebSocketListener listener){this.request=request;this.listener=listener;}
        public Request request(){return request;}
        public long queueSize(){return 0;}
        public boolean send(String data){throw new AssertionError();}
        public boolean send(ByteString data){sent+=data.utf8();return !stopped;}
        public boolean close(int code,String reason){stopped=true;return true;}
        public void cancel(){stopped=true;}
        void text(String line){listener.onMessage(this,line);}
        void binary(ByteString data){listener.onMessage(this,data);}
        void book(int sid)throws Exception{
            byte[] data=Base64.getDecoder().decode("KmkJAAAADg8F2kESFggCEhIJMzMzMzPzWEARAAAAAAAAPkASFggBEhIJmpmZmZn5WEARAAAAAADAWEAaFggCEhIJzczMzMwMWUARAAAAAAAAOUAaFggBEhIJAAAAAAAAWUARAAAAAAAAaUA=");
            binary(new okio.Buffer().writeUtf8("MSG "+FeedWire.BOOK+"42 "+sid+" "+data.length+"\r\n").write(data).writeUtf8("\r\n").readByteString());
        }
    }
    long time=1746156600100L;
    Collector c;TestApi api;GrowwFeed feed;Wire wire;
    void setup(JSONObject response)throws Exception{
        var helper=new AndroidChecks();helper.init();Context ctx=helper.ctx;
        ctx.getSharedPreferences("live_mis_3",0).edit().clear().commit();
        ctx.deleteDatabase("market_log31.db");
        api=new TestApi(ctx);api.ticket=response;
        c=new Collector(ctx,api,()->time);assertTrue(c.db.init());
        feed=new GrowwFeed(c,(request,listener)->newWire(request,listener));
    }
    WebSocket newWire(Request r,WebSocketListener listener){
        assertEquals("https://socket-api.groww.in/",r.url().toString());
        assertNull(r.header("Authorization"));return wire=new Wire(r,listener);
    }
    @After public void cleanup(){
        if(c==null)return;
        feed.io.shutdownNow();c.feed.io.shutdownNow();c.real.armed=false;
        c.real.lane.shutdownNow();c.lane.shutdownNow();c.account.shutdownNow();c.reads.shutdownNow();c.logs.close();
    }
    void settle()throws Exception{feed.io.submit(()->{}).get(5,TimeUnit.SECONDS);}
    void connect()throws Exception{
        c.real.armed=true;
        feed.sync(true,Map.of("ABC","42"));settle();assertNotNull(wire);
        wire.text("INFO {\"nonce\":\"private-nonce\"}\r");wire.binary(ByteString.encodeUtf8("\n"));settle();
        assertTrue(wire.sent.startsWith("CONNECT "));assertTrue(wire.sent.endsWith("PING\r\n"));
        assertFalse(wire.sent.contains("private-nonce"));assertFalse(wire.sent.contains("SUB "));
        wire.text("PONG\r\n");settle();assertTrue(wire.sent.contains("SUB "+FeedWire.BOOK+"42 2\r\n"));
    }
    @Test public void readOnlyHandshakeClosesWithoutSubscriptions()throws Exception{
        setup(auth().put("subscriptionId","account"));feed.checkConnection();settle();
        assertNotNull(wire);wire.text("INFO {\"nonce\":\"abc\"}\r\nPONG\r\n");settle();
        assertTrue(wire.stopped);assertTrue(feed.checkResult.contains("passed"));
        assertFalse(wire.sent.contains("SUB "));assertFalse(c.real.operating());assertFalse(c.enabled());
        assertEquals(1,api.requests);
    }
    @Test public void diagnosticVerifiesOnlyAReleasedStockAndCannotRouteItsTicks()throws Exception{
        setup(auth().put("subscriptionId","private-id"));
        time=AndroidChecks.when();
        api.symbols=Map.of("ABC",new ReadOnly.Instrument(.05,1,true,0,"42"),
            "PERSONAL",new ReadOnly.Instrument(.05,1,true,0,"99"));
        api.tradingDay=Rules.day(time);
        new AndroidChecks().capture(c.db,AndroidChecks.BULL,time);
        feed.checkConnection();settle();assertNotNull(wire);
        wire.text("INFO {\"nonce\":\"abc\"}\r\nPONG\r\n");settle();
        assertTrue(wire.sent.contains("SUB "+FeedWire.BOOK+"42 2"));
        assertFalse(wire.sent.contains("book.99"));assertFalse(wire.sent.contains(FeedWire.ORDERS));
        wire.book(2);settle();assertFalse(wire.stopped);
        var buffer=new okio.Buffer().writeByte(42).writeByte(53).writeByte(9).writeLongLe(Double.doubleToLongBits((double)time));
        for(int side:new int[]{18,26}){
            buffer.writeByte(side).writeByte(20).writeByte(18).writeByte(18)
                .writeByte(9).writeLongLe(Double.doubleToLongBits(side==18?99.9:100.0))
                .writeByte(17).writeLongLe(Double.doubleToLongBits(100.0));
        }
        wire.binary(new okio.Buffer().writeUtf8("MSG "+FeedWire.BOOK+"42 2 "+buffer.size()+"\r\n")
            .write(buffer.readByteString()).writeUtf8("\r\n").readByteString());settle();
        assertTrue(wire.stopped);assertTrue(feed.diagnostic().contains("verified · ABC"));
        assertFalse(c.real.operating());assertTrue(c.real.legs.isEmpty());assertFalse(c.enabled());
        api.epoch++;assertEquals("",feed.diagnostic());
    }
    @Test public void connectedIsNotLiveUntilMatchingFreshBook()throws Exception{
        setup(new JSONObject().put("payload",auth().put("subscriptionId","ab.cd")));connect();
        assertFalse(wire.sent.contains(FeedWire.ORDERS));assertTrue(feed.state.contains("waiting for fresh depth"));
        wire.book(1);wire.book(8);settle();assertFalse(feed.state.startsWith("Live prices"));
        wire.book(2);settle();assertTrue(feed.state.startsWith("Live prices"));
        time+=4000;feed.sync(true,Map.of("ABC","42"));settle();assertFalse(feed.state.startsWith("Live prices"));
        wire.book(2);settle();assertFalse(feed.state.startsWith("Live prices"));
        feed.sync(true,Map.of());settle();assertTrue(feed.state.contains("waiting for a Multify alert"));
        assertTrue(wire.sent.contains("UNSUB 2"));assertEquals(0,feed.reconnects);
    }
    @Test public void deniedOrderPushDoesNotDisconnectDepthOrLogId()throws Exception{
        setup(auth().put("subscriptionId","private-id"));connect();
        assertTrue(wire.sent.contains(FeedWire.ORDERS+"private-id"));
        wire.text("-ERR 'Permissions Violation for Subscription to \""+FeedWire.ORDERS+"private-id\"'\r\n");
        wire.book(2);settle();assertTrue(feed.state.startsWith("Live prices"));assertFalse(wire.stopped);
        c.logs.flush();boolean seen=false;
        try(var rows=c.logs.book.events(Rules.day(time))){
            while(rows.moveToNext()){
                String line=rows.getString(3);
                for(String marker:new String[]{"private-id","private-nonce",MOCK})assertFalse(line.contains(marker));
                if(line.contains("FRESH_DEPTH"))seen=true;
            }
        }
        assertTrue(seen);
    }
    @Test public void badTokenNeverOpensAndDoesNotLogoutBroker()throws Exception{
        setup(new JSONObject().put("payload",new JSONObject()));feed.checkConnection();settle();
        assertNull(wire);assertTrue(feed.checkResult.contains("NO_SOCKET_TOKEN"));assertTrue(api.sameNetwork());
        assertFalse(c.real.operating());assertEquals(1,api.requests);
    }
    @Test public void failedSessionReauthenticatesAndRestoresSymbols()throws Exception{
        setup(auth());connect();var old=wire;
        old.listener.onFailure(old,new java.io.IOException("never log this"),null);settle();
        assertTrue(feed.state.contains("retrying"));assertTrue(old.stopped);
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2));connect();assertNotSame(old,wire);assertEquals(2,api.requests);
        old.book(2);settle();assertFalse(feed.state.startsWith("Live prices"));
        wire.book(2);settle();assertTrue(feed.state.startsWith("Live prices"));
        api.epoch++;feed.sync(true,Map.of("ABC","42"));settle();assertEquals(3,api.requests);
    }
    @Test public void quietStockResubscribesAndIgnoresOldSid()throws Exception{
        setup(auth());connect();
        ShadowSystemClock.advanceBy(Duration.ofSeconds(6));feed.sync(true,Map.of("ABC","42"));settle();
        assertTrue(wire.sent.contains("UNSUB 2"));assertTrue(wire.sent.contains("SUB "+FeedWire.BOOK+"42 3"));
        wire.book(2);settle();assertFalse(feed.state.startsWith("Live prices"));
        wire.book(3);settle();assertTrue(feed.state.startsWith("Live prices"));
        api.matched=false;feed.sync(true,Map.of("ABC","42"));settle();assertTrue(wire.stopped);
    }
}
