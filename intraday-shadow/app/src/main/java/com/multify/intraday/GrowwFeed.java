package com.multify.intraday;
import java.util.*;
import java.util.concurrent.*;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import android.os.SystemClock;
import okhttp3.*;
import okio.ByteString;
import org.json.JSONObject;

/** One TLS connection per account session. The socket never sends broker orders. */
final class GrowwFeed {
    final Collector owner;final ReadOnly api;
    final ScheduledThreadPoolExecutor io=new ScheduledThreadPoolExecutor(1);
    private OkHttpClient client;
    private Map<String,String> wanted=Collections.emptyMap();
    private volatile Session live;
    private String stage="START";
    private long retryAt;private int failures;
    private boolean wantedSession,running;
    volatile String state="Quotes ready";
    private final AtomicInteger backlog=new AtomicInteger();
    GrowwFeed(Collector owner){this.owner=owner;api=owner.api;io.setRemoveOnCancelPolicy(true);}
    void sync(boolean on,Map<String,String> subscriptions){
        Map<String,String> copy=new TreeMap<>(subscriptions);
        io.execute(()->{
            wanted=copy;wantedSession=on;
            if(!on){close();return;}
            if(!running){running=true;io.schedule(this::timer,4,TimeUnit.SECONDS);}
            maintain();
        });
    }
    private boolean eligible(){return wantedSession&&(owner.enabled()||owner.real.operating())&&api.sameNetwork();}
    private void timer(){
        if(!wantedSession){running=false;return;}
        try{maintain();}finally{io.schedule(this::timer,4,TimeUnit.SECONDS);}
    }
    private void close(){
        Session old=live;live=null;if(old!=null&&old.ws!=null)old.ws.cancel();
        state="Quotes ready";
    }
    private void failed(Session s){
        if(s!=null&&s!=live)return;
        owner.logs.status("STREAM_STAGE",stage+" · fallback");
        close();state="Stream offline · polling prices";owner.logs.status("FEED","POLLING");
        retryAt=SystemClock.elapsedRealtime()+Math.min(60000,2000L<<Math.min(5,failures++));
    }
    private void maintain(){
        long now=SystemClock.elapsedRealtime();
        if(!eligible()){close();return;}
        if(live!=null&&live.epoch!=api.epoch)close();
        if(live!=null){
            try{
                if(now-live.lastPong>(live.ready?38000:12000)){failed(live);return;}
                if(live.ready){
                    live.subscribe();
                    if(now-live.pingAt>=14000){live.send("PING\r\n");live.pingAt=now;}
                }
            }catch(Exception e){failed(live);}
            return;
        }
        if(now<retryAt||System.currentTimeMillis()<Math.max(api.until,api.readStarts.retryUntil()))return;
        try{
            long epoch=api.epoch;
            state="Connecting stream · polling prices";
            stage="TOKEN";var key=new FeedWire();
            JSONObject auth=api.request(ReadOnly.Route.STREAM,api.token(),null,
                new JSONObject().put("socketKey",key.publicKey()).toString());
            if(epoch!=api.epoch||!eligible())return;
            stage="TOKEN_RESPONSE";
            String sub=auth.getString("subscriptionId");
            if(!sub.matches("[a-zA-Z0-9_-]{1,128}")||sub.equals("null"))throw new IOException();
            if(client==null)client=new OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS)
                .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
                .pingInterval(20,TimeUnit.SECONDS).build();
            Session s=new Session(epoch,key,auth.getString("token"),sub);live=s;
            stage="SOCKET";owner.logs.status("STREAM_STAGE","Token accepted");
            s.ws=client.newWebSocket(new Request.Builder().url("wss://socket-api.groww.in/").build(),s);
        }catch(Exception e){failed(live);}
    }
    private record Topic(String symbol,String address){}
    private final class Session extends WebSocketListener implements FeedWire.Sink {
        final long epoch;
        FeedWire key;String jwt;final String orders;
        final Map<Integer,Topic> topics=new HashMap<>();
        final FeedWire.Decoder decoder=new FeedWire.Decoder();
        int seq=1;long lastPong=SystemClock.elapsedRealtime(),pingAt=lastPong;
        boolean ready;long arrived;WebSocket ws;
        Session(long epoch,FeedWire key,String jwt,String sub){
            this.epoch=epoch;this.key=key;this.jwt=jwt;orders=FeedWire.ORDERS+sub;
        }
        void send(String command)throws IOException{
            if(!ws.send(ByteString.encodeUtf8(command)))throw new IOException();
        }
        void subscribe()throws Exception{
            Set<String> added=new HashSet<>();
            for(var it=topics.entrySet().iterator();it.hasNext();){
                var p=it.next();Topic t=p.getValue();
                if(!t.address.equals(FeedWire.BOOK+wanted.get(t.symbol))){
                    send("UNSUB "+p.getKey()+"\r\n");it.remove();
                }else added.add(t.symbol);
            }
            for(var pair:wanted.entrySet()){
                String token=pair.getValue();
                if(added.contains(pair.getKey())||!token.matches("[0-9]{1,16}"))continue;
                Topic t=new Topic(pair.getKey(),FeedWire.BOOK+token);topics.put(++seq,t);
                send("SUB "+t.address+" "+seq+"\r\n");
            }
        }
        public void control(String line)throws Exception{
            if(line.startsWith("INFO ")){
                if(key==null)return;
                String nonce=new JSONObject(line.substring(5)).getString("nonce");
                stage="HANDSHAKE";send(key.connect(jwt,nonce)+"PING\r\n");key=null;jwt=null;
            }else if(line.equals("PING"))send("PONG\r\n");
            else if(line.equals("PONG")){
                if(key!=null)throw new IOException();
                lastPong=SystemClock.elapsedRealtime();
                if(!ready){
                    stage="SUBSCRIBE";ready=true;failures=0;state="Stream connected";retryAt=0;owner.logs.status("FEED","CONNECTED");
                    send("SUB "+orders+" 1\r\n");
                    subscribe();if(owner.real.operating())owner.real.orderUpdate();
                }
            }else if(!line.equals("+OK"))throw new IOException();
        }
        public void message(String topic,int sid,byte[] body)throws Exception{
            if(!ready||live!=this||epoch!=api.epoch)return;
            if(sid==1){
                String id=orders.equals(topic)?FeedWire.orderId(body):"";
                if(!id.isEmpty()){
                    if(owner.real.operating())owner.real.orderUpdate(id);
                }
                return;
            }
            Topic subscription=topics.get(sid);
            if(subscription==null||!subscription.address.equals(topic))return;
            FeedWire.Depth d=FeedWire.depth(body);if(d==null)return;
            if(!"TICK".equals(stage)){stage="TICK";owner.logs.status("STREAM_STAGE","First market depth");}
            long received=arrived;String symbol=subscription.symbol;
            var quote=d.quote();
            if(owner.real.operating()){
                if(live==this&&api.epoch==epoch&&api.sameNetwork()){
                    owner.real.price(symbol,quote,received);
                    owner.logs.quote(symbol,quote,received,"STREAM");
                }
                return;
            }
            if(backlog.incrementAndGet()>128){backlog.decrementAndGet();throw new IOException();}
            owner.lane.execute(()->{
                try{
                    if(live==this&&api.epoch==epoch&&owner.enabled()&&api.sameNetwork())
                        owner.push(symbol,quote,received);
                }finally{backlog.decrementAndGet();}
            });
        }
        @Override public void onMessage(WebSocket web,ByteString data){
            long received=owner.now();
            io.execute(()->{
                if(live!=this)return;
                arrived=received;
                try{decoder.accept(data,this);}catch(Exception e){failed(this);}
            });
        }
        @Override public void onMessage(WebSocket web,String text){io.execute(()->failed(this));}
        @Override public void onFailure(WebSocket web,Throwable t,Response response){
            int code=response==null?0:response.code();
            io.execute(()->{if(live==this){owner.logs.status("STREAM_HTTP","Socket status "+code);failed(this);}});
        }
        @Override public void onClosed(WebSocket web,int code,String reason){io.execute(()->failed(this));}
        @Override public void onClosing(WebSocket web,int code,String reason){io.execute(()->failed(this));}
    }
}
