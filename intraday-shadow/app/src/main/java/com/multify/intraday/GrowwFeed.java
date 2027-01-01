package com.multify.intraday;

import android.net.Network;
import android.os.SystemClock;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.*;
import okio.ByteString;
import org.json.JSONObject;

/** Single network-bound, receive-only connection. All session state is owned by io. */
final class GrowwFeed {
    final Collector owner;
    final ReadOnly api;
    final ScheduledThreadPoolExecutor io=new ScheduledThreadPoolExecutor(1);
    private final WebSocket.Factory transport;
    private OkHttpClient client;
    private Network bound;
    private Map<String,String> wanted=Collections.emptyMap();
    private volatile Session live;
    private String stage="IDLE";
    private long epoch=-1,retryAt,lastReset;
    private int failures;
    private boolean wantedSession,running,noOrderPush,probing;
    private String probeSymbol="",probeToken="";
    private long probeStart;
    private volatile long probeEpoch=-1;
    volatile String state="Stream idle",checkResult="";
    volatile int reconnects;
    private final AtomicInteger backlog=new AtomicInteger();
    GrowwFeed(Collector owner){this(owner,null);}
    GrowwFeed(Collector owner,WebSocket.Factory transport){
        this.owner=owner;api=owner.api;this.transport=transport;io.setRemoveOnCancelPolicy(true);
    }
    private WebSocket.Factory socketFactory(Network net){
        if(transport!=null)return transport;
        if(client==null||!net.equals(bound)){
            client=new OkHttpClient.Builder().socketFactory(net.getSocketFactory())
                .dns(host->Arrays.asList(net.getAllByName(host)))
                .connectTimeout(6,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false)
                .retryOnConnectionFailure(false).pingInterval(20,TimeUnit.SECONDS).build();
            bound=net;
        }
        return client;
    }
    // A diagnostic may check one paid release from today. Its data never reaches a trading queue.
    private void checkSymbol(){
        probeSymbol=probeToken="";
        if(!LiveFlow.inSession(owner.now()))return;
        try{
            var names=owner.db.releasedToday(owner.now());
            if(names.isEmpty())return;
            api.master();
            if(!Rules.day(owner.now()).equals(api.tradingDay))return;
            for(String symbol:names){
                var item=api.symbols.get(symbol);
                if(item!=null&&item.exchangeToken()!=null&&item.exchangeToken().matches("[0-9]{1,16}")){
                    probeSymbol=symbol;probeToken=item.exchangeToken();return;
                }
            }
        }catch(Exception e){owner.logs.status("STREAM_CHECK","No verified stock for price check");}
    }
    private void finishCheck(String reason,String result){
        probing=false;checkResult=result;owner.logs.status("STREAM_CHECK",reason);close();
    }
    String diagnostic(){
        return probeEpoch==api.epoch?checkResult:"";
    }
    void checkConnection(){
        io.execute(()->{
            if(probing)return;
            probeEpoch=api.epoch;
            if(owner.real.operating()||owner.following()||wantedSession||owner.watching>0){
                checkResult="Stream already in use";return;
            }
            if(!api.sameNetwork()){checkResult="Verify the Groww network first";return;}
            if(SystemClock.elapsedRealtime()<retryAt||owner.now()<Math.max(api.until,api.readStarts.retryUntil())){
                checkResult="Stream check paused · try again shortly";return;
            }
            probing=true;checkResult="Checking stream…";checkSymbol();
            if(probeEpoch!=api.epoch||owner.real.operating()||owner.following()||owner.signingOut){
                finishCheck("ABORTED","Stream check stopped · session changed");return;
            }
            probeStart=SystemClock.elapsedRealtime();schedule();maintain();
        });
    }
    void sync(boolean on,Map<String,String> subscriptions){
        Map<String,String> copy=new TreeMap<>(subscriptions);
        io.execute(()->{
            wanted=copy;wantedSession=on;
            if(probing){
                if(!on&&!owner.signingOut&&api.sameNetwork())return;
                probing=false;checkResult="";close();
            }
            if(!on){close();return;}
            checkResult="";schedule();maintain();
        });
    }
    private void schedule(){
        if(!running){running=true;io.schedule(this::timer,1,TimeUnit.SECONDS);}
    }
    private boolean eligible(){
        return (probing||wantedSession&&(owner.enabled()||owner.real.operating()))&&api.sameNetwork();
    }
    private void timer(){
        if(!wantedSession&&!probing){running=false;return;}
        try{maintain();}finally{io.schedule(this::timer,1,TimeUnit.SECONDS);}
    }
    private void close(){
        Session old=live;live=null;
        if(old!=null){
            old.jwt=null;old.key=null;
            if(old.ws!=null)old.ws.cancel();
            owner.real.resetStream();
        }
        state="Stream idle";
    }
    static long delay(int failures){
        return Math.min(30000L,1000L<<Math.max(0,Math.min(5,failures)));
    }
    private void failed(Session s,String code){
        if(s!=null&&s!=live)return;
        long wait=delay(failures++);
        retryAt=SystemClock.elapsedRealtime()+wait;
        owner.logs.status("STREAM_STAGE",code+" · "+(probing?"check failed":"retry ms "+wait));
        close();
        if(probing){
            probing=false;checkResult="Stream check failed · "+code+" · see Logs";return;
        }
        reconnects++;
        state="Stream retrying · "+(wanted.isEmpty()?"quotes on demand":"checking prices by REST");
        owner.logs.status("FEED","REST_FALLBACK");
    }
    private void maintain(){
        long now=SystemClock.elapsedRealtime();
        if(!eligible()){
            if(probing){probing=false;checkResult="Stream check stopped · verify Groww connection";}
            close();if(wantedSession)state="Stream paused · check Groww network";return;
        }
        if(probing&&(probeEpoch!=api.epoch||owner.real.operating()||owner.following()||owner.signingOut)){
            finishCheck("ABORTED","Stream check stopped · session changed");return;
        }
        if(probing&&now-probeStart>22000){failed(live,"CHECK_TIMEOUT");return;}
        if(epoch!=api.epoch){
            close();epoch=api.epoch;retryAt=0;failures=0;noOrderPush=false;lastReset=0;
        }
        Session s=live;
        if(s!=null){
            try{
                if(now-s.lastPong>(s.ready?25000:10000)){failed(s,s.ready?"PONG_TIMEOUT":stage+"_TIMEOUT");return;}
                if(s.ready&&probing){
                    if(now-probeStart>=10000)finishCheck("NO_FRESH_DEPTH","Stream connected · no fresh bid and ask for "+probeSymbol);
                    return;
                }
                if(s.ready){
                    s.update(now);
                    if(live!=s)return;
                    if(now-s.pingAt>=9000){s.send("PING\r\n");s.pingAt=now;}
                }
            }catch(Exception e){failed(s,"SUBSCRIBE");}
            return;
        }
        if(now<retryAt||owner.now()<Math.max(api.until,api.readStarts.retryUntil()))return;
        try{
            state="Connecting price stream";
            stage="KEY";var key=new FeedWire();
            stage="TOKEN_HTTP";Network net=api.network();
            JSONObject response=api.socketTicket(key.publicKey(),net,epoch);
            if(!eligible()||api.epoch!=epoch||net==null||!net.equals(api.network())){
                failed(null,"NETWORK_CHANGED");return;
            }
            stage="TOKEN_PARSE";
            FeedAuth auth=FeedAuth.parse(response);
            owner.logs.status("STREAM_AUTH",auth.summary);
            stage="CLIENT";var factory=socketFactory(net);
            s=new Session(epoch,key,auth.token,probing||noOrderPush?null:auth.orders);
            live=s;stage="SOCKET_OPEN";
            s.ws=factory.newWebSocket(new Request.Builder().url("wss://socket-api.groww.in/").build(),s);
        }catch(FeedAuth.Invalid e){failed(live,e.issue.name());}
        catch(org.json.JSONException e){failed(live,"INVALID_JSON");}
        catch(Exception e){failed(live,stage);}
    }
    private static final class Topic {
        final String symbol,address;
        long started,seen=-1,stamp;
        boolean resubscribed;
        Topic(String symbol,String address,long now){this.symbol=symbol;this.address=address;started=now;}
    }
    private final class Session extends WebSocketListener implements FeedWire.Sink {
        final long version;
        FeedWire key;
        String jwt,orders;
        final Map<Integer,Topic> topics=new HashMap<>();
        final FeedWire.Decoder decoder=new FeedWire.Decoder();
        int seq=1;
        long lastPong=SystemClock.elapsedRealtime(),pingAt=lastPong,arrived;
        boolean ready,invalidBook;
        WebSocket ws;
        Session(long version,FeedWire key,String jwt,String orders){
            this.version=version;this.key=key;this.jwt=jwt;this.orders=orders;
        }
        void send(String command)throws IOException{
            if(ws==null||!ws.send(ByteString.encodeUtf8(command)))throw new IOException();
        }
        void add(Topic t)throws IOException{
            topics.put(++seq,t);send("SUB "+t.address+" "+seq+"\r\n");
        }
        void update(long now)throws Exception{
            Set<String> added=new HashSet<>();
            List<Topic> again=new ArrayList<>();
            int fresh=0;boolean quiet=true;
            for(var it=topics.entrySet().iterator();it.hasNext();){
                var p=it.next();Topic t=p.getValue();
                if(!t.address.equals(FeedWire.BOOK+wanted.get(t.symbol))){
                    send("UNSUB "+p.getKey()+"\r\n");it.remove();continue;
                }
                added.add(t.symbol);
                long age=now-Math.max(t.started,t.seen);
                if(t.seen>=0&&now-t.seen<=3000&&owner.now()>=t.stamp&&owner.now()-t.stamp<=3000)fresh++;
                if(age<18000)quiet=false;
                if(age>=5000&&!t.resubscribed){
                    send("UNSUB "+p.getKey()+"\r\n");it.remove();t.resubscribed=true;again.add(t);
                    owner.logs.status("STREAM_STAGE","RESUBSCRIBE · "+t.symbol);
                }
            }
            for(Topic t:again)add(t);
            for(var pair:wanted.entrySet()){
                String token=pair.getValue();
                if(added.contains(pair.getKey())||token==null||!token.matches("[0-9]{1,16}"))continue;
                add(new Topic(pair.getKey(),FeedWire.BOOK+token,now));quiet=false;
                owner.logs.status("STREAM_STAGE","DEPTH_REQUESTED · "+pair.getKey());
            }
            if(!topics.isEmpty()&&quiet&&(lastReset==0||now-lastReset>=60000)){
                lastReset=now;failed(this,"DEPTH_TIMEOUT");return;
            }
            String display=wanted.isEmpty()?"Stream connected · waiting for a Multify alert":
                fresh==wanted.size()?"Live prices · "+fresh+" streaming":
                fresh==0?"Stream connected · waiting for fresh depth · REST backup":
                "Live prices · "+fresh+" of "+wanted.size()+" streaming · REST backup";
            if(!display.equals(state)){
                state=display;
                owner.logs.status("FEED",wanted.isEmpty()?"CONNECTED_IDLE":"FRESH_BOOKS "+fresh+"/"+wanted.size());
            }
        }
        public void control(String line)throws Exception{
            if(line.startsWith("INFO ")){
                if(key==null)return;
                stage="HANDSHAKE";
                Object raw=new JSONObject(line.substring(5)).opt("nonce");
                if(!(raw instanceof String nonce))throw new IOException();
                send(key.connect(jwt,nonce)+"PING\r\n");key=null;jwt=null;stage="AUTH_PONG";
            }else if(line.equals("PING"))send("PONG\r\n");
            else if(line.equals("PONG")){
                if(key!=null)throw new IOException();
                lastPong=SystemClock.elapsedRealtime();
                if(ready)return;
                ready=true;retryAt=0;
                if(probing){
                    failures=0;
                    if(probeToken.isEmpty()||!LiveFlow.inSession(owner.now())){
                        finishCheck("HANDSHAKE_OK","Stream handshake passed · prices still unverified");return;
                    }
                    stage="CHECK_DEPTH";probeStart=lastPong;
                    checkResult="Stream connected · checking "+probeSymbol+" prices…";
                    add(new Topic(probeSymbol,FeedWire.BOOK+probeToken,lastPong));return;
                }
                stage="SUBSCRIBE";owner.logs.status("FEED","CONNECTED");
                update(lastPong);
                if(orders!=null)send("SUB "+orders+" 1\r\n");
                else owner.logs.status("STREAM_ORDERS","REST verification only");
                if(owner.real.operating())owner.real.orderUpdate();
            }else if(line.startsWith("-ERR")){
                String lower=line.toLowerCase(Locale.ROOT);
                if(ready&&orders!=null&&lower.contains("permission")&&line.contains(orders)){
                    // Permission to receive order notifications is independent of depth permission.
                    orders=null;noOrderPush=true;owner.logs.status("STREAM_ORDERS","Push denied · checking Groww by REST");return;
                }
                stage=lower.contains("permission")?"SUBSCRIPTION_DENIED":"SERVER_REJECTED";throw new IOException();
            }else if(!line.equals("+OK"))throw new IOException();
        }
        public void message(String topic,int sid,byte[] body)throws Exception{
            if(!ready||live!=this||version!=api.epoch)return;
            if(sid==1){
                if(orders==null||!orders.equals(topic))return;
                try{
                    String id=FeedWire.orderId(body);
                    if(!id.isEmpty()&&owner.real.operating())owner.real.orderUpdate(id);
                }catch(IOException ignored){owner.logs.status("STREAM_ORDERS","Unreadable update · checking Groww by REST");}
                return;
            }
            Topic sub=topics.get(sid);
            if(sub==null||!sub.address.equals(topic)||!api.sameNetwork())return;
            FeedWire.Depth d;
            try{d=FeedWire.depth(body);}catch(IOException malformed){d=null;}
            long received=arrived,now=owner.now();
            if(d==null||d.stamp()>now||now-d.stamp()>3000||received>now||now-received>1000||d.stamp()<sub.stamp){
                if(!invalidBook){
                    invalidBook=true;owner.logs.status("STREAM_STAGE",d==null?"DEPTH_INVALID":"DEPTH_STALE");
                }
                return;
            }
            if(probing){
                finishCheck("FRESH_DEPTH · "+sub.symbol+" · age ms "+(now-d.stamp()),
                    "Price stream verified · "+sub.symbol+" · "+(now-d.stamp())+" ms old at check");return;
            }
            boolean first=sub.seen<0||sub.resubscribed||now-sub.stamp>3000;
            sub.seen=SystemClock.elapsedRealtime();sub.stamp=d.stamp();sub.resubscribed=false;
            failures=0;invalidBook=false;stage="TICK";
            String symbol=sub.symbol;
            var quote=d.quote();
            if(owner.real.operating()){
                owner.real.price(symbol,quote,received);
                owner.logs.quote(symbol,quote,received,"STREAM");
            }else{
                if(backlog.incrementAndGet()>128){backlog.decrementAndGet();throw new IOException();}
                owner.lane.execute(()->{
                    try{
                        if(live==this&&api.epoch==version&&owner.enabled()&&api.sameNetwork())
                            owner.push(symbol,quote,received);
                    }finally{backlog.decrementAndGet();}
                });
            }
            if(first){
                owner.logs.status("STREAM_STAGE","FRESH_DEPTH · "+symbol+" · age ms "+(now-d.stamp()));
                update(sub.seen);
            }
        }
        @Override public void onOpen(WebSocket web,Response response){
            io.execute(()->{if(live==this&&!ready&&key!=null)stage="SERVER_INFO";});
        }
        @Override public void onMessage(WebSocket web,ByteString data){
            long received=owner.now();
            io.execute(()->{
                if(live!=this||api.epoch!=version||!eligible())return;
                arrived=received;
                try{decoder.accept(data,this);}catch(Exception e){failed(this,stage);}
            });
        }
        @Override public void onMessage(WebSocket web,String text){
            if(text.length()>32768){io.execute(()->failed(this,"TEXT_SIZE"));return;}
            onMessage(web,ByteString.encodeUtf8(text));
        }
        @Override public void onFailure(WebSocket web,Throwable t,Response response){
            int code=response==null?0:response.code();
            io.execute(()->{if(live==this){owner.logs.status("STREAM_HTTP","Socket status "+code);failed(this,stage);}});
        }
        @Override public void onClosed(WebSocket web,int code,String reason){io.execute(()->failed(this,"CLOSED_"+code));}
        @Override public void onClosing(WebSocket web,int code,String reason){io.execute(()->failed(this,"CLOSING_"+code));}
    }
}
