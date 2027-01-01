package com.multify.intraday;

import android.content.*;
import android.net.ConnectivityManager;
import android.net.Network;
import android.security.keystore.*;
import android.util.Base64;
import org.json.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Fixed endpoint allowlist. No order placement, modification or cancellation routes. */
class ReadOnly {
    enum Route {
        TOKEN("token/api/access"), STREAM("api/apex/v1/socket/token/create/"), PROFILE("user/detail"), MARGIN("margins/detail/user"),
        COST("margins/detail/orders?segment=CASH"), QUOTE("live-data/quote?exchange=NSE&segment=CASH&trading_symbol="),
        DETAIL("order/detail/"), REFERENCE("order/status/reference/"), ORDERS("order/list?segment=CASH&page=0&page_size=100"),
        ACTIVE_OCO("order-advance/list?segment=CASH&smart_order_type=OCO&status=ACTIVE&page=0&page_size=50"),
        HOLDINGS("holdings/user"), ACTIVE_GTT("order-advance/list?segment=CASH&smart_order_type=GTT&status=ACTIVE&page=0&page_size=50"),
        OCO("order-advance/status/CASH/OCO/internal/"),
        GTT_HISTORY("order-advance/list?segment=CASH&smart_order_type=GTT&page=0&page_size=50"),
        GTT("order-advance/status/CASH/GTT/internal/"), POSITIONS("positions/user?segment=CASH"), HISTORY("historical/candles?exchange=NSE&segment=CASH&groww_symbol=NSE-");
        final String path;Route(String p){path=p;}
    }
    static class Fault extends Exception {
        final String label;Fault(String text){label=text;}
    }
    record Instrument(double tick,int lot,boolean intraday,long limit,String exchangeToken,boolean delivery){
        Instrument(double tick,int lot,boolean intraday,long limit,String exchangeToken){
            this(tick,lot,intraday,limit,exchangeToken,true);
        }
        Instrument(double tick,int lot,boolean intraday,long limit){this(tick,lot,intraday,limit,"");}
    }
    volatile MarketLogs logs;
    final SharedPreferences store;
    volatile Map<String,Instrument> symbols=Collections.emptyMap();
    static final String ALIAS="multify.shadow.session.v2";
    volatile String profile="Not checked",ip="Not checked",data="Not checked",cost="No margin estimate",last="Offline";
    volatile long until,checked;volatile double funds=Double.NaN;
    volatile int requests;long next,lastAuth;
    volatile String tradingDay="";
    final ConnectivityManager connectivity;
    final SharedPreferences credentials;
    private volatile Network matched;
    private volatile String expectedAddress="";
    private volatile long matchedAt;
    volatile long epoch;
    volatile boolean ddpi;
    volatile double clearCash=Double.NaN;
    volatile String accountKey="";
    final BrokerWindow authStarts=new BrokerWindow(4,28,3,26),quoteStarts=BrokerWindow.prices(),readStarts=BrokerWindow.reads(),writeStarts=BrokerWindow.orders();
    boolean renewSoon(){return !currentIp()||android.os.SystemClock.elapsedRealtime()-matchedAt>=45000;}
    void permit(BrokerWindow window,boolean priority)throws Exception{
        long start=android.os.SystemClock.elapsedRealtime();
        while(true){
            if(System.currentTimeMillis()<Math.max(until,window.retryUntil()))throw new Fault("Cooling down");
            long now=android.os.SystemClock.elapsedRealtime(),delay=window.take(now,priority);
            if(delay==0)return;
            if(now-start+delay>(priority?1700:1100))throw new Fault("Broker request budget exhausted · check Groww");
            Thread.sleep(delay);
        }
    }
    ReadOnly(Context c){
        store=c.getSharedPreferences("read_only_v2",0);
        credentials=c.getSharedPreferences("local_groww_login",0);
        connectivity=c.getSystemService(ConnectivityManager.class);
    }
    boolean saved(){return credentials.contains("saved")&&credentials.contains("iv");}
    boolean savedIp(){return saved()||credentials.contains("ipCipher")&&credentials.contains("ipIv");}
    private void saveDailyIp(String address)throws Exception{
        if(address.isEmpty())return;
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
        cipher.updateAAD("multify.groww.address.1".getBytes(StandardCharsets.UTF_8));
        byte[] enc=cipher.doFinal(address.getBytes(StandardCharsets.UTF_8));
        if(!credentials.edit().putString("ipIv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
            .putString("ipCipher",Base64.encodeToString(enc,Base64.NO_WRAP)).commit())throw new IOException();
    }
    private String readIp()throws Exception{
        if(saved())return savedLogin().getString(2);
        if(!savedIp())return "";
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(credentials.getString("ipIv",""),Base64.NO_WRAP)));
        cipher.updateAAD("multify.groww.address.1".getBytes(StandardCharsets.UTF_8));
        byte[] raw=cipher.doFinal(Base64.decode(credentials.getString("ipCipher",""),Base64.NO_WRAP));
        try{return new String(raw,StandardCharsets.UTF_8);}finally{Arrays.fill(raw,(byte)0);}
    }
    /** Save once locally even when the network is unavailable. Blank edits retain saved fields. */
    void updatePair(String token,String seed,String address)throws Exception{
        if(saved()&&(token.isEmpty()||seed.isEmpty()||address.isEmpty())){
            JSONArray old=savedLogin();
            if(token.isEmpty())token=old.getString(0);
            if(seed.isEmpty())seed=old.getString(1);
            if(address.isEmpty())address=old.getString(2);
        }
        if(address.isEmpty())address=readIp();
        if(!android.util.Patterns.IP_ADDRESS.matcher(address).matches())throw new Fault("Check your registered IP");
        try{GrowwLogin.key(token);GrowwLogin.otp(seed,System.currentTimeMillis()/1000);}
        catch(IllegalArgumentException e){throw new Fault("Check your TOTP token and Base32 secret");}
        saveLogin(token,seed,address);
        JSONArray check=savedLogin();
        if(!token.equals(check.getString(0))||!seed.equals(check.getString(1))||!address.equals(check.getString(2)))throw new IOException();
        clear();last="Saved on this phone";
    }
    void useDaily(String input,String address)throws Exception{
        if(input.isEmpty())throw new Fault("Enter a daily token");
        if(saved())throw new Fault("Remove the saved pair before switching login method");
        if(address.isEmpty())address=readIp();
        if(!android.util.Patterns.IP_ADDRESS.matcher(address).matches())throw new Fault("Check your registered IP");
        signIn(input,"",address,false,false,false);
    }
    private void saveLogin(String key,String seed,String address)throws Exception{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
        cipher.updateAAD("multify.groww.pair.1".getBytes(StandardCharsets.UTF_8));
        byte[] raw=new JSONArray().put(key).put(seed).put(address).toString().getBytes(StandardCharsets.UTF_8);
        try {
            byte[] enc=cipher.doFinal(raw);
            if(!credentials.edit().clear().putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
                .putString("saved",Base64.encodeToString(enc,Base64.NO_WRAP)).commit())throw new IOException();
        } finally {Arrays.fill(raw,(byte)0);}
    }
    private JSONArray savedLogin()throws Exception{
        if(!saved())throw new Fault("No saved Groww login");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(credentials.getString("iv",""),Base64.NO_WRAP)));
        cipher.updateAAD("multify.groww.pair.1".getBytes(StandardCharsets.UTF_8));
        byte[] raw=cipher.doFinal(Base64.decode(credentials.getString("saved",""),Base64.NO_WRAP));
        try{return new JSONArray(new String(raw,StandardCharsets.UTF_8));}finally{Arrays.fill(raw,(byte)0);}
    }
    Network network(){return connectivity==null?null:connectivity.getActiveNetwork();}
    void monitorNetwork(Runnable changed){
        if(connectivity==null)return;
        try{
            connectivity.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback(){
                private void lost(){
                    invalidateAddress();epoch++;ip="Network changed • recheck";changed.run();
                }
                @Override public void onAvailable(Network n){if(matched!=null&&!n.equals(matched))lost();}
                @Override public void onLost(Network n){if(n.equals(matched))lost();}
            });
        }catch(RuntimeException ignored){ip="Check phone network";}
    }
    boolean sameNetwork(){Network n=matched;return valid()&&n!=null&&n.equals(network());}
    boolean currentIp(){
        long age=android.os.SystemClock.elapsedRealtime()-matchedAt;
        return sameNetwork()&&age>=0&&age<60000;
    }
    String ipStatus(){
        return matched==null?ip:!sameNetwork()?"Network changed • recheck":currentIp()?ip:"Last match expired • recheck";
    }
    void invalidateAddress(){matched=null;matchedAt=0;expectedAddress="";ip="Unverified";}
    void recheckAddress()throws Exception{
        String expected=expectedAddress;
        if(!sameNetwork()||expected.isEmpty())throw new Fault("Recheck fixed network in Groww setup");
        // Keep the matched network visible during a refresh. A UI redraw must not
        // look like a disconnect while the same IP is being verified again.
        try{checkAddress(expected);}
        catch(Exception e){invalidateAddress();throw e;}
    }
    boolean researchAddress(Network n)throws Exception{
        String expected=expectedAddress;
        return !expected.isEmpty()&&sameNetwork()&&n.equals(network())&&
            GrowwLogin.sameIp(expected,currentAddress())&&n.equals(network())&&sameNetwork();
    }
    String currentAddress()throws Exception{
        HttpsURLConnection c=connect("https://api.ipify.org/?format=json");
        try{return new JSONObject(read(c.getInputStream(),256)).getString("ip");}
        finally{c.disconnect();}
    }
    void checkAddress(String expected)throws Exception{
        if(expected.isEmpty()){invalidateAddress();return;}
        if(!android.util.Patterns.IP_ADDRESS.matcher(expected).matches())throw new Fault("Invalid static IP");
        Network n=network();if(n==null)throw new Fault("No active phone network");
        long checkEpoch=epoch;
        String actual=currentAddress();
        if(checkEpoch!=epoch||!n.equals(network())||!GrowwLogin.sameIp(expected,actual)){
            invalidateAddress();ip="Address differs";throw new Fault("Static IP mismatch • check phone network");
        }
        expectedAddress=expected;matchedAt=android.os.SystemClock.elapsedRealtime();
        matched=n;ip="Phone address matched";
    }
    SecretKey key()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    void remember(String token,long expiry)throws Exception{
        if(token==null||!token.matches("[A-Za-z0-9._~+/=-]{12,8192}")||expiry<=System.currentTimeMillis())throw new Fault("Invalid or expired token");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        c.updateAAD(Long.toString(expiry).getBytes(StandardCharsets.UTF_8));
        if(!store.edit().putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP))
                .putString("session",Base64.encodeToString(c.doFinal(token.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP))
                .putLong("expiry",expiry).commit())throw new IOException();
    }
    boolean valid(){return store.contains("session")&&store.getLong("expiry",0)>System.currentTimeMillis();}
    String token()throws Exception{
        if(!valid())throw new Fault("Daily authentication required");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(store.getString("iv",""),Base64.NO_WRAP)));
        c.updateAAD(Long.toString(store.getLong("expiry",0)).getBytes(StandardCharsets.UTF_8));
        return new String(c.doFinal(Base64.decode(store.getString("session",""),Base64.NO_WRAP)),StandardCharsets.UTF_8);
    }
    synchronized void forget(){credentials.edit().clear().commit();clear();}
    synchronized void clear(){
        invalidateAddress();epoch++;ddpi=false;accountKey="";clearCash=Double.NaN;
        store.edit().clear().commit();profile="Signed out";ip=data="Not checked";
        last="Offline";funds=Double.NaN;cost="No estimate";checked=0;
    }
    static HttpsURLConnection connect(String url)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(5000);c.setReadTimeout(6000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);return c;
    }
    static String read(InputStream is,int limit)throws IOException{
        if(is==null)throw new IOException();
        try(InputStream in=is;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>limit)throw new IOException();out.write(buf,0,n);}
            return out.toString("UTF-8");
        }
    }
    static String status(int code){
        return switch(code){case 401->"401 • Sign in again";case 403->"403 • Check grants and IP";case 429->"429 • Broker backoff";default->"HTTP "+code+" • No replay";};
    }
    JSONObject request(Route path,String bearer,String symbol,String body)throws Exception{
        return request(path,bearer,symbol,body,null,epoch,false);
    }
    JSONObject request(Route path,String bearer,String symbol,String body,Network pinned,long version,boolean urgent)throws Exception{
        return request(path,bearer,symbol,body,pinned,version,urgent,false);
    }
    static final String STREAM_URL="https://api.groww.in/v1/"+Route.STREAM.path;
    static String socketPath(boolean alternate){
        return alternate?STREAM_URL:STREAM_URL.substring(0,STREAM_URL.length()-1);
    }
    static boolean socketAlias(String location){return socketAlias(location,false);}
    static boolean socketAlias(String location,boolean alternate){
        String exact=socketPath(alternate);
        return exact.equals(location)||exact.substring("https://api.groww.in".length()).equals(location);
    }
    JSONObject socketTicket(String publicKey,Network pin,long version)throws Exception{
        if(pin==null||!sameNetwork()||epoch!=version)throw new Fault("Check Groww connection");
        if(!currentIp())recheckAddress();
        String body=new JSONObject().put("socketKey",publicKey).toString();
        return request(Route.STREAM,token(),null,body,pin,version,false);
    }
    private JSONObject request(Route path,String bearer,String symbol,String body,Network pinned,long version,boolean urgent,boolean alternate)throws Exception{
        long now=System.currentTimeMillis();
        BrokerWindow window=(path==Route.QUOTE||path==Route.HISTORY)?quoteStarts:
            path==Route.TOKEN?authStarts:readStarts;
        if(now<Math.max(until,window.retryUntil()))throw new Fault("Cooling down");
        synchronized(this){
            if(path==Route.TOKEN&&now-lastAuth<30000)throw new Fault("Wait for a new code");
            if(path==Route.TOKEN)lastAuth=now;
        }
        if((path==Route.TOKEN||path==Route.STREAM||path==Route.COST)!=(body!=null))throw new IOException();
        if(path==Route.QUOTE&&!SignalParser.valid(symbol))throw new Fault("Invalid symbol");
        if(bearer==null||bearer.isEmpty()||bearer.contains("\n")||bearer.contains("\r"))throw new Fault("Invalid credentials");
        String url="https://api.groww.in/v1/"+path.path+(path==Route.QUOTE?URLEncoder.encode(symbol,"UTF-8"):"");
        if((path==Route.ORDERS||path==Route.ACTIVE_OCO||path==Route.ACTIVE_GTT)&&symbol!=null){
            if(!symbol.matches("[1-9][0-9]{0,2}")||Integer.parseInt(symbol)>500)throw new Fault("Invalid order page");
            url=url.replace("&page=0&","&page="+symbol+"&");
        }
        if(path==Route.STREAM)url=socketPath(alternate);
        if(path==Route.GTT_HISTORY){
            if(symbol==null||!symbol.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}/[0-9]{1,3}"))throw new Fault("Invalid GTT date");
            String[] parts=symbol.split("/");
            java.time.LocalDate day=java.time.LocalDate.parse(parts[0]);
            if(Integer.parseInt(parts[1])>500)throw new Fault("Invalid GTT page");
            url=url.replace("&page=0&","&page="+parts[1]+"&")+"&start_date_time="+day+"T00:00:00&end_date_time="+day.plusDays(1)+"T00:00:00";
        }
        if(path==Route.GTT||path==Route.OCO){
            if(symbol==null||!symbol.matches("[A-Za-z0-9_-]{1,80}"))throw new Fault("Invalid smart order ID");
            url+=symbol;
        }
        if(path==Route.DETAIL){
            if(symbol==null||!symbol.matches("[A-Za-z0-9_-]{1,80}"))throw new Fault("Invalid order ID");
            url+=symbol+"?segment=CASH";
        }
        if(path==Route.REFERENCE){
            if(symbol==null||!symbol.matches("[A-Za-z0-9-]{8,20}"))throw new Fault("Invalid order reference");
            url+=symbol+"?segment=CASH";
        }
        if(path==Route.HISTORY){
            String[] args=symbol.split("@",-1);
            if(args.length!=2||!SignalParser.valid(args[0]))throw new Fault("Invalid candle request");
            String day=java.time.LocalDate.parse(args[1]).toString();
            url+=URLEncoder.encode(args[0],"UTF-8")+"&start_time="+day+"%2009:15:00&end_time="+day+"%2015:30:00&candle_interval=1minute";
        }
        HttpsURLConnection c=pinned==null?connect(url):(HttpsURLConnection)pinned.openConnection(new URL(url));
        if(pinned!=null){
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setConnectTimeout(1800);c.setReadTimeout(2200);
        }
        int httpStatus=-1;
        try{
            c.setRequestProperty("Accept","application/json");c.setRequestProperty("Authorization","Bearer "+bearer);
            c.setRequestProperty("X-API-VERSION","1.0");
            if(path==Route.STREAM){
                c.setRequestProperty("x-request-id",UUID.randomUUID().toString());
                c.setRequestProperty("x-client-id","growwapi");
            }
            permit(window,urgent);
            if(pinned!=null&&(epoch!=version||!pinned.equals(network())||!currentIp()))
                throw new Fault("Network or account changed");
            synchronized(this){requests++;}
            if(body!=null){
                c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
                byte[] b=body.getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(b.length);
                try(OutputStream out=c.getOutputStream()){out.write(b);}
            }
            int code=c.getResponseCode();httpStatus=code;
            if(pinned!=null&&epoch!=version)throw new Fault("Session changed");
            if(path==Route.STREAM&&!alternate&&(code==307||code==308)&&epoch==version){
                boolean allowed=socketAlias(c.getHeaderField("Location"),true);
                if(logs!=null)logs.status("STREAM",allowed?"Alternate socket path":"Unrecognized redirect · polling only");
                if(allowed){c.disconnect();return request(path,bearer,symbol,body,pinned,version,urgent,true);}
            }
            if(code>=300||code<200){
                if(code==401&&path!=Route.STREAM)clear();
                if(code==429)backoff(window,c);
                if(code==403&&path==Route.QUOTE)data="Denied";
                throw new Fault(status(code));
            }
            JSONObject r=new JSONObject(read(c.getInputStream(),2048000));
            if(path==Route.TOKEN)return r;
            if(path==Route.STREAM)return r; // FeedAuth checks the envelope, including explicit failures.
            if(!"SUCCESS".equalsIgnoreCase(r.optString("status")))throw new Fault("Broker rejected read");
            window.success(System.currentTimeMillis());
            JSONObject payload=r.getJSONObject("payload");
            if(path==Route.QUOTE)DepthBook.normalize(payload);
            if(path==Route.QUOTE&&logs!=null)try{logs.quote(symbol,payload,System.currentTimeMillis(),"REST");}
                catch(RuntimeException ignored){}
            return payload;
        }catch(IOException ex){
            if(path!=Route.STREAM&&pinned==null)window.defer(System.currentTimeMillis(),null);
            throw new Fault("Transport interrupted");
        }
        finally{
            c.disconnect();
            if(logs!=null&&(httpStatus!=200||path!=Route.QUOTE))try{
                logs.http(path.name(),httpStatus,System.currentTimeMillis()-now);
            }catch(RuntimeException ignored){}
        }
    }
    synchronized void backoff(BrokerWindow window,HttpsURLConnection connection){
        long resume=window.defer(System.currentTimeMillis(),connection.getHeaderField("Retry-After"));
        String scope=connection.getHeaderField("X-RateLimit-Scope");
        if(scope!=null&&scope.toLowerCase(Locale.ROOT).matches(".*(account|global|user|all).*"))until=Math.max(until,resume);
        if(logs!=null)logs.status("RATE_LIMIT",(until>=resume?"account":window==quoteStarts?"prices":
            window==writeStarts?"orders":window==authStarts?"login":"reads")+" · resume ms "+resume);
    }
    void login(String key,String otp)throws Exception{
        long now=System.currentTimeMillis(),expiry=Rules.expiry(now);
        try{GrowwLogin.key(key);}catch(IllegalArgumentException e){throw new Fault("Check Groww token format");}
        if(!otp.isEmpty()){
            if(!otp.matches("[0-9]{6}"))throw new Fault("Use a fresh six-digit code");
            JSONObject a=request(Route.TOKEN,key,null,new JSONObject().put("key_type","totp").put("totp",otp).toString());
            if("FAILURE".equalsIgnoreCase(a.optString("status"))||!a.optBoolean("isActive",true)||a.isNull("token"))throw new Fault("Token inactive • check daily approval");
            key=a.getString("token");
            try{expiry=GrowwLogin.expiry(a.optString("expiry",""),now);}
            catch(Exception e){throw new Fault("Check Groww session expiry");}
        }
        remember(key,expiry);
    }
    void signIn(String input,String second,String address,boolean pair,boolean save,boolean useSaved)throws Exception{
        if(useSaved){
            JSONArray saved=savedLogin();
            input=saved.getString(0);second=saved.getString(1);address=saved.getString(2);pair=true;
        }
        if(input.isEmpty()&&!second.isEmpty())throw new Fault("Enter the matching token");
        if(pair&&(address.isEmpty()||input.isEmpty()||second.isEmpty()))
            throw new Fault("Enter the Groww TOTP token, secret and registered IP");
        boolean changed=!input.isEmpty();
        if(changed)clear();
        else if(address.isEmpty())address=expectedAddress.isEmpty()?readIp():expectedAddress;
        invalidateAddress();checkAddress(address);
        try{
            if(changed){
                String otp=second;
                if(pair){
                    try{otp=GrowwLogin.otp(second,System.currentTimeMillis()/1000);}
                    catch(IllegalArgumentException e){throw new Fault("Check Groww Base32 TOTP secret");}
                }
                if(!address.isEmpty()&&(matched==null||!matched.equals(network())))throw new Fault("Network changed • sign in again");
                login(input,otp);
            }
            verify();
            if(!address.isEmpty()&&!sameNetwork())throw new Fault("Network changed • check again");
            if(saved()&&(useSaved||!changed)&&!accountKey.isEmpty()){
                String expected=credentials.getString("verifiedAccount","");
                if(!expected.isEmpty()&&!expected.equals(accountKey)){
                    clear();throw new Fault("Account changed · review Groww setup");
                }
                if(expected.isEmpty()&&!credentials.edit().putString("verifiedAccount",accountKey).commit())
                    throw new Fault("Cannot verify saved account");
            }
            if(changed&&!useSaved){
                if(pair&&save)saveLogin(input,second,address);
                else if(!saved())saveDailyIp(address);
            }
        }catch(Exception e){if(changed)clear();else invalidateAddress();throw e;}
    }
    void verify()throws Exception{
        profile="Checking";funds=clearCash=Double.NaN;checked=0;
        String t=token();
        JSONObject p=request(Route.PROFILE,t,null,null);boolean cash=false;
        JSONArray a=p.getJSONArray("active_segments");for(int i=0;i<a.length();i++)cash|="CASH".equalsIgnoreCase(a.optString(i));
        if(!p.optBoolean("nse_enabled")||!cash){profile="CASH unavailable";throw new Fault(profile);}
        ddpi=Boolean.TRUE.equals(p.opt("ddpi_enabled"));
        String id=p.optString("ucc","").trim();
        accountKey=id.isEmpty()||id.equals("null")?"":Journal.hash("Groww/NSE/"+id);
        profile="NSE cash enabled";margin(t);
        // Authenticate independently of the user's personal trading. Position and order
        // evidence is collected against the app journal or a fresh alert before any entry.
        checked=System.currentTimeMillis();
        last="Connected to Groww";
    }
    void margin(String t)throws Exception{
        JSONObject response=request(Route.MARGIN,t,null,null);
        clearCash=response.optDouble("clear_cash",Double.NaN);
        funds=response.getJSONObject("equity_margin_details").getDouble("mis_balance_available");
        if(!Double.isFinite(funds)||funds<0)throw new Fault("MIS funds unavailable");
    }
    static Instrument parse(String line){
        String[] x=line.split(",",-1);int n=x.length;
        if(n<21||!x[0].equals("NSE")||!x[n-15].equals("CASH")||!x[n-14].equals("EQ"))return null;
        double tick=Double.parseDouble(x[n-7]);int lot=Integer.parseInt(x[n-8]);
        long freeze=x[n-6].isEmpty()?0:Long.parseLong(x[n-6]);
        if(tick<=0||!Double.isFinite(tick)||lot<=0)return null;
        return new Instrument(tick,lot,"1".equals(x[n-1])&&"1".equals(x[n-4])&&"1".equals(x[n-3]),freeze,x[1],"1".equals(x[n-4])&&"1".equals(x[n-3]));
    }
    synchronized void master()throws Exception{
        String today=Rules.day(System.currentTimeMillis());if(today.equals(tradingDay))return;
        HttpsURLConnection c=connect("https://growwapi-assets.groww.in/instruments/instrument.csv");
        c.setReadTimeout(20000);
        Map<String,Instrument> found=new HashMap<>();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))){
            String line=r.readLine();
            if(line==null||!line.startsWith("exchange,exchange_token,trading_symbol,")||!line.endsWith("is_intraday"))throw new Fault("Check instrument schema");
            while((line=r.readLine())!=null)if(line.startsWith("NSE,")&&line.contains(",CASH,EQ,")){
                try{Instrument i=parse(line);if(i!=null)found.put(line.split(",",4)[2],i);}catch(NumberFormatException ignored){}
            }
        }finally{c.disconnect();}
        if(found.isEmpty())throw new Fault("Master unavailable");
        symbols=Collections.unmodifiableMap(found);tradingDay=today;
    }
    JSONObject quote(String sym)throws Exception{
        JSONObject q=request(Route.QUOTE,token(),sym,null);
        data="Quote read";return q;
    }
    void estimate(String sym,boolean sell,double budget,double hard)throws Exception{
        cost="Checking margin";if(!Rules.start(System.currentTimeMillis()))throw new Fault("Check during normal entry hours");master();Instrument i=symbols.get(sym);
        if(i==null||!i.intraday)throw new Fault("MIS unavailable for symbol");
        String t=token();margin(t);JSONObject q=quote(sym);
        double b=q.getDouble("bid_price"),a=q.getDouble("offer_price");
        String why=Rules.reject(q.getLong("last_trade_time"),System.currentTimeMillis(),0,b,a,q.getLong("bid_quantity"),q.getLong("offer_quantity"));
        if(!why.isEmpty())throw new Fault(why);
        if(sell)ShortRule.from(q).require();
        double price=sell?b:a,cap=Math.min(budget,funds);int lot=i.lot;
        if(cap<=0)throw new Fault("Insufficient funds");
        long probe=Math.max(1,(long)(cap/price/lot))*lot;
        if(i.limit>0)probe=Math.min(probe,i.limit/i.lot*i.lot);
        if(probe<=0)throw new Fault("No permitted lot");
        double initial=required(t,sym,price,probe,sell);
        long qty=(long)Math.floor(cap/initial*probe/lot)*lot;
        if(i.limit>0)qty=Math.min(qty,i.limit/lot*lot);
        if(qty<=0)throw new Fault("Insufficient funds");
        double req=qty==probe?initial:required(t,sym,price,qty,sell);
        if(req>cap)throw new Fault("Requirement exceeds ceiling");
        cost=String.format(Locale.ROOT,"%s • %s • %,d shares at ₹%.2f\nValue ₹%,.2f   Required ₹%,.2f\nImplied %.2f×   Stop risk ₹%,.2f before gaps and fees\nEstimate only • no reservation",sym,sell?"SHORT":"LONG",qty,price,price*qty,req,price*qty/req,price*qty*hard);
    }
    double required(String t,String sym,double price,long qty,boolean sell)throws Exception{
        return required(t,sym,price,qty,sell,null,epoch);
    }
    double required(String t,String sym,double price,long qty,boolean sell,Network pinned,long version)throws Exception{
        return required(t,sym,price,qty,sell,pinned,version,"MIS");
    }
    double required(String t,String sym,double price,long qty,boolean sell,Network pinned,long version,String product)throws Exception{
        JSONObject order=new JSONObject().put("trading_symbol",sym).put("quantity",qty).put("price",price)
            .put("transaction_type",sell?"SELL":"BUY").put("order_type","LIMIT").put("product",product).put("exchange","NSE");
        String body=new JSONArray().put(order).toString();
        double req=(pinned==null?request(Route.COST,t,null,body):request(Route.COST,t,null,body,pinned,version,false)).getDouble("total_requirement");
        if(!Double.isFinite(req)||req<=0)throw new Fault("Unknown requirement");return req;
    }
}
