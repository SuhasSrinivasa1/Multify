package com.multify.intraday;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import org.json.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.*;


/** Append-only. Credentials, HTTP payloads and Android notification IDs are never exported. */
final class Journal extends SQLiteOpenHelper {
    private static Journal instance;
    static synchronized Journal get(Context ctx) {
        if(instance==null)instance=new Journal(ctx.getApplicationContext());
        return instance;
    }
    final SharedPreferences prefs;
    private ShadowEngine manual=new ShadowEngine(), sampled=new ShadowEngine();
    private boolean ready;
    volatile String error="";
    volatile long revision;
    Journal(Context c){super(c,"study.db",null,1); prefs=c.getSharedPreferences("intraday_shadow",0);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE journal(id TEXT PRIMARY KEY, at INTEGER NOT NULL, kind TEXT, sym TEXT, body TEXT NOT NULL)");
        db.execSQL("CREATE INDEX kind_time ON journal(kind,at)");
        db.execSQL("CREATE INDEX ticker ON journal(sym,at)");
    }
    @Override public void onOpen(SQLiteDatabase db){
        super.onOpen(db);
        if(!db.isReadOnly())db.execSQL("CREATE INDEX IF NOT EXISTS journal_kind ON journal(kind)");
    }
    @Override public void onUpgrade(SQLiteDatabase d,int old,int now){throw new IllegalStateException("Unsupported journal");}
    static String hash(String s)throws Exception{
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        return android.util.Base64.encodeToString(digest,android.util.Base64.NO_WRAP|android.util.Base64.URL_SAFE);
    }
    static void insert(SQLiteDatabase db,JSONObject e)throws Exception{
        String id=e.getString("id"),kind=e.getString("kind"),s=e.optString("symbol");
        if(id.isEmpty()||id.length()>180||s.length()>40||e.getLong("at")<1||!kind.matches("SIGNAL|OBS|MANUAL|SAMPLE|RESEARCH|LEGACY|FAULT|HISTORY|LIVE"))throw new IOException();
        db.execSQL("INSERT INTO journal(id,at,kind,sym,body) VALUES(?,?,?,?,?)",new Object[]{id,e.getLong("at"),kind,s,e.toString()});
    }
    private void migrate()throws Exception{
        SQLiteDatabase db=getWritableDatabase();
        if(count()!=0)return;
        db.beginTransaction();
        try{
            for(String key:new String[]{"captured_events","replay"}){
                JSONArray items=new JSONArray(prefs.getString(key,"[]"));
                for(int i=0;i<items.length();i++){
                    JSONObject item=items.getJSONObject(i);
                    if(key.equals("captured_events")&&!SignalParser.SOURCE.equals(item.optString("source")))continue;
                    insert(db,new JSONObject().put("kind","LEGACY").put("symbol",item.optString("symbol")).put("at",Math.max(1,item.optLong("received",i+1)))
                        .put("id",key+i).put("archive",item));
                }
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    synchronized int count(){return (int)android.database.DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT count(*) FROM journal",null);}
    synchronized long total(String kind){return android.database.DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT count(*) FROM journal WHERE kind=?",new String[]{kind});}
    synchronized List<JSONObject> latest(String kind,int limit){
        List<JSONObject> rows=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM journal WHERE kind=? ORDER BY rowid DESC LIMIT ?",new String[]{kind,Integer.toString(limit)})){
            while(c.moveToNext())rows.add(new JSONObject(c.getString(0)));
        }catch(Exception e){error="Cannot read evidence";}
        return rows;
    }
    List<String> compare()throws Exception{
        List<AfterMarket.Observation> events=new ArrayList<>();
        long end=android.database.DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT coalesce(max(rowid),0) FROM journal",null);
        try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM journal WHERE kind='SAMPLE' AND rowid<=? ORDER BY rowid",new String[]{""+end})){
            while(c.moveToNext()){
                JSONObject x=new JSONObject(c.getString(0));
                events.add(new AfterMarket.Observation(x.getString("symbol"),x.getString("op"),x.getString("id"),x.getLong("at"),x.optDouble("bid"),x.optDouble("ask"),x.optDouble("budget"),x.optDouble("tick"),x.optBoolean("allow"),x.optInt("actions",-1)));
            }
        }
        if(events.isEmpty())return Collections.singletonList("No eligible sampled experiments yet.");
        return AfterMarket.evaluate(events);
    }
    synchronized JSONObject action(String event){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM journal WHERE id IN (?,?,?,?) ORDER BY rowid DESC LIMIT 1",new String[]{"event-"+event,"skip-"+event,"post-"+event,"pass-"+event})){
            if(c.moveToNext())return new JSONObject(c.getString(0));
        }catch(Exception ignored){}
        return null;
    }
    synchronized List<JSONObject> unfinished(long before)throws Exception{
        List<JSONObject> todo=new ArrayList<>();
        String sql="SELECT s.body FROM journal s LEFT JOIN journal a ON a.id='event-'||s.id "+
            "WHERE s.kind='SIGNAL' AND s.at<=? AND NOT EXISTS(SELECT 1 FROM journal b WHERE b.id='skip-'||s.id) "+
            "AND (a.id IS NULL OR (a.body LIKE '%\"retryUntil\"%' AND NOT EXISTS(SELECT 1 FROM journal c WHERE c.id IN ('pass-'||s.id,'post-'||s.id))))";
        try(Cursor c=getReadableDatabase().rawQuery(sql,new String[]{""+before})){
            while(c.moveToNext()){
                JSONObject e=new JSONObject(c.getString(0));
                if("Observed".equals(e.optString("state")))todo.add(e);
            }
        }
        return todo;
    }
    /** Read-only review scope. Never used to start or replay a trade. */
    synchronized Set<String> releasedToday(long now)throws Exception{
        long from=Rules.time(now).toLocalDate().atStartOfDay(Rules.IST).toInstant().toEpochMilli();
        Set<String> names=new TreeSet<>();
        try(Cursor cur=getReadableDatabase().rawQuery(
                "SELECT body FROM journal WHERE kind='SIGNAL' AND at>=? AND at<=?",
                new String[]{Long.toString(from),Long.toString(now)})){
            while(cur.moveToNext()){
                JSONObject e=new JSONObject(cur.getString(0));
                if(Collector.eligible(e,now)&&e.optString("type").matches("RELEASE|SHORT_OBSERVATION")
                    &&e.optLong("post")>=from)names.add(e.getString("symbol"));
            }
        }
        return Collections.unmodifiableSet(names);
    }
    synchronized JSONObject monitor(String symbol)throws Exception{
        try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM journal WHERE kind='SIGNAL' AND sym=? ORDER BY rowid DESC",new String[]{symbol})){
            while(c.moveToNext()){
                JSONObject e=new JSONObject(c.getString(0));
                if(has("event-"+e.getString("id")))return e;
            }
        }
        return null;
    }
    synchronized boolean has(String id){return android.database.DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT count(*) FROM journal WHERE id=?",new String[]{id})>0;}
    synchronized void save(JSONObject e)throws Exception{
        try{insert(getWritableDatabase(),e);revision++;}
        catch(Exception ex){error="Write failed. Review storage.";throw ex;}
    }
    synchronized boolean init(){
        if(ready)return true;
        try{
            migrate();manual=new ShadowEngine();sampled=new ShadowEngine();
            try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM journal WHERE kind IN ('MANUAL','SAMPLE') ORDER BY rowid",null)){
                while(c.moveToNext())if(!apply(new JSONObject(c.getString(0))))throw new IOException();
            }
            ready=true;error="";revision++;return true;
        }catch(Exception ex){error="Replay blocked. Original records retained.";return false;}
    }
    synchronized ShadowEngine engine(boolean live){init();return live?sampled:manual;}
    double pref(String k,double fallback){
        try{double v=Double.parseDouble(prefs.getString(k,""));if(Double.isFinite(v)&&v>0)return v;}catch(Exception ignored){}
        return fallback;
    }
    double budget(){return pref("budget",20000);}
    double budget(String symbol){
        try{
            double v=new JSONObject(prefs.getString("overrides","{}")).optDouble(symbol);
            if(Double.isFinite(v)&&v>0&&v<=1e12)return v;
        }catch(Exception ignored){}
        return budget();
    }
    Actions actions(){return Actions.parse(prefs.getString("actions",""+Actions.SIMPLE)).forNewOrders();}
    private record Start(String raw,int bps){}
    private volatile Start cachedStart=new Start("0.30",StepStop.ARM);
    int trailStartBps(){
        String raw=prefs.getString("arm","0.30");Start saved=cachedStart;
        if(!saved.raw.equals(raw))cachedStart=saved=new Start(raw,StepStop.parseStart(raw));
        return saved.bps;
    }
    synchronized void simpleSettings(boolean shortOnSell)throws Exception{
        simpleSettings(shortOnSell,trailStartBps());
    }
    synchronized void simpleSettings(boolean shortOnSell,int startBps)throws Exception{
        StepStop.validateStart(startBps);
        int bits=Actions.PRODUCTS|(shortOnSell?Actions.SIMPLE:Actions.SIMPLE&~(Actions.POST|Actions.DIRECT));
        if(!prefs.edit().putString("actions",""+bits).putString("hard","2")
             .putString("arm",StepStop.percent(startBps)).putString("trail","0.10").putString("fast","1").commit())throw new IOException();
        revision++;
    }
    boolean fast(){return !"0".equals(prefs.getString("fast","1"));}
    synchronized boolean configure(int bits,boolean fast){
        if(bits<0)return false;
        bits=new Actions(bits).forNewOrders().bits();
        boolean saved=prefs.edit().putString("actions",""+bits).putString("fast",fast?"1":"0").commit();
        revision++;return saved;
    }
    synchronized void limits(double base,String sym,double custom)throws Exception{
        if(!Double.isFinite(base+custom)||base<=0||base>1e12||custom<0||custom>1e12||
            (!sym.isEmpty()&&!SignalParser.valid(sym))||(custom>0&&sym.isEmpty()))throw new IllegalArgumentException();
        JSONObject map=new JSONObject(prefs.getString("overrides","{}"));
        if(custom>0)map.put(sym,custom);else if(!sym.isEmpty())map.remove(sym);
        if(!prefs.edit().putString("budget",""+base).putString("overrides",map.toString()).commit())throw new IOException();
        revision++;
    }
    String overrides(){
        try{
            JSONObject map=new JSONObject(prefs.getString("overrides","{}"));StringBuilder summary=new StringBuilder();
            for(Iterator<String> keys=map.keys();keys.hasNext();){
                String key=keys.next();summary.append(key).append("   ₹").append(map.getDouble(key)).append("\n");
            }
            return summary.toString().trim();
        }catch(Exception e){return "";}
    }
    synchronized boolean apply(JSONObject j)throws Exception{
        String s=j.getString("symbol"),id=j.getString("id"),op=j.getString("op");
        boolean forward=j.getString("kind").equals("SAMPLE");
        ShadowEngine e=forward?sampled:manual;
        if(!SignalParser.valid(s))return false;
        if(op.equals("GAP")){e.expire(s);return true;}
        ShadowEngine.Quote q=new ShadowEngine.Quote(j.getLong("at"),j.getDouble("bid"),j.getDouble("ask"));
        boolean allow=j.getBoolean("allow");
        if(!op.equals("BUY")&&!op.equals("SHORT")&&!e.active(s))return false;
        Actions actions=new Actions(j.optInt("actions",-1));
        switch(op){
            case "BUY":case "SHORT":return allow&&e.release(id,s,q,j.getDouble("budget"),new ShadowEngine.Plan(j.getDouble("tick"),j.getDouble("arm"),j.getDouble("trail"),j.getDouble("hard")),actions,op.equals("SHORT"),j.optBoolean("skipCounter"));
            case "BOOK":return e.book(id,s,q,allow,actions,j.getDouble("budget"),new ShadowEngine.Plan(j.getDouble("tick"),j.getDouble("arm"),j.getDouble("trail"),j.getDouble("hard")));
            case "POST":return allow&&e.retryShort(id,s,j.getString("parent"),q,j.getDouble("budget"),new ShadowEngine.Plan(j.getDouble("tick"),j.optDouble("arm",.003),.001,StepStop.HARD));
            case "TICK":e.tick(s,q,allow);return true;
            case "END":e.end(s,q);return true;
            case "LOSS":e.dailyExit(s,q);return true;
            default:return false;
        }
    }
    synchronized boolean step(boolean forward,String op,String symbol,String id,long at,double bid,double ask,double tick,boolean allow)throws Exception{
        return step(forward,op,symbol,id,at,bid,ask,tick,allow,actions());
    }
    synchronized boolean step(boolean forward,String op,String symbol,String id,long at,double bid,double ask,double tick,boolean allow,Actions act)throws Exception{
        return step(forward,op,symbol,id,at,bid,ask,tick,allow,act,"",0,"");
    }
    synchronized boolean step(boolean forward,String op,String symbol,String id,long at,double bid,double ask,double tick,boolean allow,Actions act,String why,long retryUntil,String parent)throws Exception{
        return step(forward,op,symbol,id,at,bid,ask,tick,allow,act,why,retryUntil,parent,trailStartBps());
    }
    synchronized boolean step(boolean forward,String op,String symbol,String id,long at,double bid,double ask,double tick,boolean allow,Actions act,String why,long retryUntil,String parent,int startBps)throws Exception{
        if(!init()||!error.isEmpty()||has(id))return false;
        act=act.forNewOrders();
        if("TICK".equals(op))allow=false; // Never create a legacy counter-position from a new quote.
        JSONObject row=new JSONObject().put("kind",forward?"SAMPLE":"MANUAL").put("at",at).put("id",id)
            .put("symbol",symbol).put("op",op).put("bid",bid).put("ask",ask).put("tick",tick).put("budget",budget(symbol)).put("actions",act.bits())
            .put("arm",act.simple()?StepStop.validateStart(startBps)/10000.:pref("arm",.5)/100).put("trail",act.simple()?.001:pref("trail",.11)/100)
            .put("hard",act.simple()?StepStop.HARD:pref("hard",1)/100).put("allow",allow);
        if(!parent.isEmpty())row.put("parent",parent);
        if(!apply(row)){ready=false;init();return false;}
        try{
            if(op.equals("BUY")||op.equals("SHORT")||op.equals("BOOK")||op.equals("POST")){
                ShadowEngine e=engine(forward);
                String summary=e.result(symbol,op,at);
                if(op.equals("BOOK")&&act.simple()&&act.on(Actions.POST)&&!e.direct(symbol)&&!e.hasSide(symbol,ShadowEngine.Side.SHORT)){
                    if(retryUntil>at){
                        row.put("retryUntil",retryUntil);
                        summary+=" · Short waiting for price";
                    }else summary+=" · Short skipped · "+(why.isEmpty()?"Budget limit":why);
                }
                if(op.equals("POST"))summary="SELL processed · Short opened on next eligible quote";
                row.put("result",summary);
            }
            save(row);return true;
        }catch(Exception ex){ready=false;init();throw ex;}
    }
    synchronized JSONObject capture(String pkg,String key,String text,long post,long now)throws Exception{
        return capture(pkg,key,text,post,now,true);
    }
    synchronized JSONObject capture(String pkg,String key,String text,long post,long now,boolean fresh)throws Exception{
        if(!SignalParser.SOURCE.equals(pkg)||text==null||text.isEmpty())return null;
        init();
        String id=hash(pkg+"|"+key+"|"+post+"|"+text);
        if(has(id))return null;
        var ev=SignalParser.parse(text);
        String s=ev.symbol()==null?"":ev.symbol(),fp=hash(Rules.day(post)+ev.signature());
        String state=ev.reason();
        if(ev.release()||ev.type()==SignalParser.Type.BOOK_PROFIT){
            state=!fresh?"Recovered • no trade":now-post>30000||post>now+1000?"Stale signal":"Observed";
            if(state.equals("Observed")){
                for(var prev:latest("SIGNAL",128))if(fp.equals(prev.optString("fingerprint"))&&Math.abs(post-prev.optLong("post"))<120000){state="Duplicate update";break;}
            }
        }
        if(ev.type()==SignalParser.Type.SAFETY_PAUSE)prefs.edit().putBoolean("pause",true).commit();
        JSONObject row=new JSONObject().put("kind","SIGNAL").put("id",id).put("fingerprint",fp).put("symbol",s)
            .put("at",now).put("post",post).put("lag",now-post).put("raw",text).put("type",ev.type().name())
            .put("low",ev.low()).put("high",ev.high()).put("target",ev.target()).put("sl",ev.stop()).put("exit",ev.exit())
            .put("trailStartBps",trailStartBps()).put("state",state).put("receivedWhileOn",prefs.getBoolean("sample",false)).put("actions",actions().bits()).put("paused",prefs.getBoolean("pause",false)).put("processed",System.currentTimeMillis());
        if(SignalParser.valid(s)){
            Actions a=actions();
            double cap=ev.type()==SignalParser.Type.BOOK_PROFIT&&!a.products()?budget(s)/2:
                a.allocation(budget(s),ev.type()==SignalParser.Type.SHORT_OBSERVATION);
            if(Double.isFinite(cap)&&cap>0)row.put("study_cap",cap);
        }
        save(row);return row;
    }
    synchronized void note(String sym,String reason){
        try{save(new JSONObject().put("at",System.currentTimeMillis()).put("id",UUID.randomUUID().toString()).put("kind","FAULT").put("symbol",sym).put("reason",reason));}
        catch(Exception ignored){error="Diagnostic write failed";}
    }
    // Every chunk is authenticated independently. The final count is mandatory.
    private static final String[] CONFIG={"budget","arm","trail","hard","actions","fast","overrides"};
    private static byte[] iv(byte[] prefix,int counter){return java.nio.ByteBuffer.allocate(12).put(prefix).putInt(counter).array();}
    private static Cipher chunk(SecretKey key,byte[] prefix,int i,int mode)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(mode,key,new GCMParameterSpec(128,iv(prefix,i)));return c;
    }
    static SecretKey derive(char[] pwd,byte[] salt)throws Exception{
        if(pwd.length<10)throw new IOException();
        PBEKeySpec spec=new PBEKeySpec(pwd,salt,310000,256);
        try{return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(),"AES");}
        finally{spec.clearPassword();Arrays.fill(pwd,'\0');}
    }
    static void part(DataOutputStream out,SecretKey k,byte[] prefix,int index,byte[] body)throws Exception{
        byte[] b=chunk(k,prefix,index,Cipher.ENCRYPT_MODE).doFinal(body);out.writeInt(b.length);out.write(b);
    }
    void backup(OutputStream dst,char[] pwd)throws Exception{
        byte[] salt=new byte[16],prefix=new byte[8];SecureRandom rng=new SecureRandom();rng.nextBytes(salt);rng.nextBytes(prefix);
        SecretKey k=derive(pwd,salt);
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(dst))){
            out.writeInt(0x4D493202);out.write(salt);out.write(prefix);int index=0;
            JSONObject cfg=new JSONObject();for(String key:CONFIG)cfg.put(key,prefs.getString(key,""));
            part(out,k,prefix,index++,cfg.toString().getBytes(StandardCharsets.UTF_8));
            long end=android.database.DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT coalesce(max(rowid),0) FROM journal",null);
            try(Cursor c=getReadableDatabase().rawQuery("SELECT body FROM journal WHERE rowid<=? ORDER BY rowid",new String[]{""+end})){
                while(c.moveToNext())part(out,k,prefix,index++,c.getString(0).getBytes(StandardCharsets.UTF_8));
            }
            part(out,k,prefix,index,new byte[0]);
        }
    }
    synchronized void restore(InputStream source,char[] pwd)throws Exception{
        if(count()!=0)throw new IOException("Nonempty");
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();JSONObject settings=null;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(source))){
            if(in.readInt()!=0x4D493202)throw new IOException();
            byte[] salt=new byte[16],prefix=new byte[8];in.readFully(salt);in.readFully(prefix);SecretKey k=derive(pwd,salt);
            for(int i=0;;i++){
                int n=in.readInt();if(n<16||n>1500000)throw new IOException();
                byte[] b=new byte[n];in.readFully(b);byte[] plain=chunk(k,prefix,i,Cipher.DECRYPT_MODE).doFinal(b);
                if(plain.length==0){if(i==0||in.read()!=-1)throw new IOException();break;}
                JSONObject row=new JSONObject(new String(plain,StandardCharsets.UTF_8));
                if(i==0){
                    settings=row;
                    if(!settings.optString("arm").isEmpty())
                        settings.put("arm",StepStop.percent(StepStop.parseStart(settings.getString("arm"))));
                    continue;
                }
                insert(db,row);
                if((row.getString("kind").equals("SAMPLE")||row.getString("kind").equals("MANUAL"))&&!apply(row))throw new IOException();
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();ready=false;init();}
        var edit=prefs.edit().putBoolean("pause",true).putBoolean("sample",false);
        for(String name:CONFIG){
            String value=settings.optString(name);
            if(name.equals("actions")&&!value.isEmpty())value=""+Actions.parse(value).forNewOrders().bits();
            if(value.isEmpty())edit.remove(name);else edit.putString(name,value);
        }
        edit.commit();
    }
}
