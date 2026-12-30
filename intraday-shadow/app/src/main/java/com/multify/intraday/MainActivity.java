package com.multify.intraday;

import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import org.json.*;
import java.util.*;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.*;
import java.io.*;

public final class MainActivity extends AppCompatActivity {
    static final String[] TABS={"Live","Signals","Trades","Analytics"};
    private final int[] icons={R.drawable.live,R.drawable.signals,R.drawable.trades,R.drawable.analytics};
    private final Handler ui=new Handler(Looper.getMainLooper());
    private static final ExecutorService files=Executors.newSingleThreadExecutor();
    private Journal j;private Collector collector;private ReadOnly api;
    private LinearLayout body;private ScrollView scroll;BottomNavigationView nav;
    private int tab,ink,muted,fg,wash,line,warn;
    private boolean forward=true;private String filter="";private long visible=-1;
    private final Runnable refresh=new Runnable(){public void run(){
        if(j.revision!=visible||tab==0)draw();
        ui.postDelayed(this,3500);
    }};
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout layout(boolean row){
        LinearLayout l=new LinearLayout(this);l.setOrientation(row?0:1);if(row)l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    void weight(LinearLayout l,View v,float n){l.addView(v,new LinearLayout.LayoutParams(0,-2,n));}
    TextView text(String s,int sp,int color,boolean bold){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(sp);v.setTextColor(color);v.setPadding(0,dp(3),0,dp(3));
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;
    }
    void note(LinearLayout l,String s){add(l,text(s,14,muted,false));}
    void heading(String s){var v=text(s,19,fg,true);v.setPadding(0,dp(20),0,dp(7));add(body,v);}
    void rule(){View v=new View(this);v.setBackgroundColor(line);body.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    void pair(String label,String value){
        LinearLayout row=layout(true);weight(row,text(label,14,muted,false),1);TextView v=text(value,14,fg,true);v.setGravity(Gravity.END);weight(row,v,1.35f);
        row.setPadding(0,dp(5),0,dp(5));add(body,row);rule();
    }
    void button(LinearLayout l,String label,Runnable cb){
        MaterialButton b=new MaterialButton(this,null,com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setText(label);b.setAllCaps(false);b.setTextSize(14);b.setTextColor(ink);b.setMinHeight(dp(52));b.setPadding(dp(9),dp(5),dp(9),dp(5));
        b.setOnClickListener(v->cb.run());if(l.getOrientation()==0)weight(l,b,1);else add(l,b);
    }
    void icon(LinearLayout l,int id,String label,Runnable cb){
        ImageButton b=new ImageButton(this);b.setImageResource(id);b.setBackgroundColor(0);b.setContentDescription(label);b.setOnClickListener(v->cb.run());
        l.addView(b,new LinearLayout.LayoutParams(dp(48),dp(48)));
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ink=getColor(R.color.ink);fg=getColor(R.color.text);muted=getColor(R.color.dim);wash=getColor(R.color.wash);line=getColor(R.color.line);warn=getColor(R.color.warn);
        if(state!=null){tab=state.getInt("tab");forward=state.getBoolean("forward",true);}
        j=Journal.get(this);collector=Collector.get(this);api=collector.api;
        var root=layout(false);root.setBackgroundColor(getColor(R.color.paper));setContentView(root);
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,i)->{
            var b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(b.left,b.top,b.right,b.bottom);return i;});
        LinearLayout top=layout(true),title=layout(false);top.setPadding(dp(18),dp(7),dp(9),dp(7));
        add(title,text("Multify Intraday",21,fg,true));add(title,text("SHADOW   /   ORDERS OFF",11,ink,true));weight(top,title,1);
        icon(top,R.drawable.budget,"Budget",this::budget);icon(top,R.drawable.settings,"Settings",this::settings);add(root,top);
        scroll=new ScrollView(this);body=layout(false);body.setPadding(dp(18),0,dp(18),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        nav=new BottomNavigationView(this);nav.setLabelVisibilityMode(1);
        for(int i=0;i<4;i++)nav.getMenu().add(0,i+1,i,TABS[i]).setIcon(icons[i]);
        nav.setSelectedItemId(tab+1);
        nav.setOnItemSelectedListener(it->{tab=it.getItemId()-1;scroll.scrollTo(0,0);draw();return true;});
        add(root,nav);note(body,"Opening your local research journal…");
        files.execute(()->{j.init();collector.resume();runOnUiThread(this::draw);});
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putInt("tab",tab);b.putBoolean("forward",forward);}
    @Override public void onResume(){super.onResume();ui.postDelayed(refresh,1000);}
    @Override public void onPause(){ui.removeCallbacks(refresh);super.onPause();}
    static String fmt(String f,Object... args){return String.format(Locale.ROOT,f,args);}
    static String money(double n){return Double.isFinite(n)?fmt("₹%,.2f",n):"Unavailable";}
    static String when(long ms){return ms==0?"—":DateTimeFormatter.ofPattern("dd MMM yy · HH:mm:ss",Locale.ROOT).format(Rules.time(ms));}
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    void draw(){
        if(isDestroyed()||isFinishing())return;
        int y=scroll.getScrollY();body.removeAllViews();visible=j.revision;
        if(!j.error.isEmpty())add(body,text(j.error,15,warn,true));
        switch(tab){case 0->live();case 1->signals();case 2->trades();case 3->analytics();}
        if(y>0)scroll.post(()->scroll.scrollTo(0,y));
    }
    void sources(){
        LinearLayout r=layout(true);
        button(r,(forward?"✓  ":"")+"Sampled",()->{forward=true;draw();});
        button(r,(!forward?"✓  ":"")+"Manual",()->{forward=false;draw();});add(body,r);
    }
    void live(){
        long now=System.currentTimeMillis();LinearLayout hero=layout(false);GradientDrawable d=new GradientDrawable();d.setColor(wash);d.setCornerRadius(dp(22));
        hero.setBackground(d);hero.setPadding(dp(18),dp(14),dp(18),dp(14));add(body,hero);
        add(hero,text("NSE EQUITY     /     "+when(now)+" IST",12,ink,true));
        add(hero,text(Rules.session(now),25,ink,true));
        note(hero,collector.allow()?"Shadow entries enabled • "+money(j.budget())+" per stock":"New shadow entries paused");
        pair("Listener",SignalListener.connected?"Connected":"Disconnected");
        pair("Groww",api.valid()?"Token stored":"Sign-in required");
        pair("Snapshots",collector.enabled()?collector.watching+" watched":"Off");
        pair("Last read",api.last);
        if(collector.lastSample>0)pair("Quote received",when(collector.lastSample));
        if(collector.busy)note(body,"Checking Groww…");
        if(api.valid()){pair("Profile",api.profile);pair("Market data",api.data);pair("IP check",api.ip);pair("MIS available",money(api.funds));pair("Positions",api.exposure);if(!api.positions.isEmpty())add(body,text(api.positions+"\nAccount snapshot only. Manage these positions in Groww.",14,warn,true));pair("Checked",when(api.checked));}
        button(body,collector.allow()?"Pause new shadow entries":"Resume shadow entries",()->{j.prefs.edit().putBoolean("pause",collector.allow()).commit();draw();});
        heading("Open experiments");sources();showLegs(false);
        heading("Replay desk");note(body,"Use bid and ask from one stock in chronological order. Each direction is a separate study.");
        var r=layout(true);button(r,"BUY alert",()->replay("BUY","",""));button(r,"Book Profit",()->replay("BOOK","",""));add(body,r);
        r=layout(true);button(r,"Next quote",()->replay("TICK","",""));button(r,"Session end",()->replay("END","",""));add(body,r);
        note(body,fmt("%.2f%% activation   /   %.2f%% trail   /   %.2f%% stop",j.pref("arm",.5),j.pref("trail",.11),j.pref("hard",1)));
        note(body,"No broker orders, account protection or realized broker P&L. Monitor actual positions in Groww.");
    }
    void showLegs(boolean closed){
        int n=0; synchronized(j){
            List<ShadowEngine.Position> all=j.engine(forward).positions();
            for(int i=all.size()-1;i>=0&&n<60;i--){
                var p=all.get(i);if(p.closed()!=closed)continue;n++;
                add(body,text(p.symbol+"   "+p.side+"  ·  "+p.leg.name().replace('_',' '),15,fg,true));
                note(body,when(p.enteredAt)+" IST  ·  "+p.qty+" × "+money(p.entry)+"  ·  "+money(p.qty*p.entry));
                if(p.reason()==ShadowEngine.Exit.UNRESOLVED)note(body,"Missing exit quote • outcome unknown");
                else{
                    if(closed)note(body,when(p.exitedAt())+" · "+p.reason()+" at "+money(p.exitPrice())+"\nGross "+money(p.gross())+"  /  Fees "+money(p.charges()));
                    else note(body,(p.armed()?"Trailing":"Hard")+" stop "+money(p.stop())+" • simulated");
                    note(body,fmt("MFE %+.2f%%   MAE %+.2f%%",p.mfe*100,p.mae*100));
                    add(body,text((closed?"Net ":"Marked net ")+money(p.net()),17,p.net()<0?warn:ink,true));
                }
                note(body,"Study "+p.campaign.substring(0,Math.min(p.campaign.length(),14)));rule();
            }
        }
        if(n==0)note(body,closed?"No completed experiments here.":"No open studies in this ledger.");
        if(n==60)note(body,"Showing the latest 60. Backup includes all records.");
    }
    void signals(){
        heading("Paid equity alerts");note(body,SignalParser.SOURCE+"   /   "+j.total("SIGNAL")+" recorded");
        button(body,"Notification access",this::permission);
        Map<String,JSONObject> quotes=new HashMap<>();
        for(var q:j.latest("OBS",250))quotes.putIfAbsent(q.optString("link"),q);
        for(var e:j.latest("SIGNAL",75)){
            String s=e.optString("symbol"),id=e.optString("id"),type=e.optString("type");
            add(body,text(s+"  "+type.replace('_',' '),16,fg,true));
            note(body,when(e.optLong("post"))+" IST  ·  "+Math.max(0,(System.currentTimeMillis()-e.optLong("at"))/1000)+"s ago  ·  "+e.optLong("lag")+" ms to phone\n"+e.optString("state")+"  ·  "+(e.optLong("processed")-e.optLong("at"))+" ms to decision");
            JSONObject q=quotes.get(id);
            if(q!=null)note(body,"Bid "+money(q.optDouble("bid"))+" / Ask "+money(q.optDouble("ask"))+" · "+q.optString("op")+" "+q.optString("reason")+"\n"+when(q.optLong("at"))+"  ·  "+q.optLong("networkMs")+" ms read");
            add(body,text(e.optString("raw"),13,muted,false));
            if((type.equals("RELEASE")||type.equals("BOOK_PROFIT"))&&e.optString("state").equals("Observed"))
                button(body,"Replay with quote",()->replay(type.equals("RELEASE")?"BUY":"BOOK",s,id));
            rule();
        }
        if(j.total("SIGNAL")==0)note(body,"Waiting for a notification. You can try the manual replay desk on Live.");
    }
    void trades(){heading("Closed experiments");sources();note(body,"Estimated Groww costs included. Separate studies cannot be added as account returns.");showLegs(true);}
    void analytics(){
        heading("Shadow outcomes");sources();
        pair("Study","Closed  /  Win  /  Net");
        synchronized(j){
            for(var leg:ShadowEngine.Leg.values()){
                int n=0,w=0;double sum=0;
                for(var p:j.engine(forward).positions())if(p.leg==leg&&p.closed()&&Double.isFinite(p.net())){n++;if(p.net()>0)w++;sum+=p.net();}
                pair(leg.name().replace('_',' '),n==0?"—":n+"  /  "+fmt("%.0f%%",w*100.0/n)+"  /  "+money(sum));
            }
        }
        note(body,"Observed quotes can miss stops between samples. These estimates assume fills at the displayed bid or ask.");
        button(body,"Compare sampled stops",()->files.execute(()->{
            try{List<String> values=j.compare();runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                var panel=layout(false);note(panel,"Activation / distance / hard stop. Three frozen shadow variants use identical sampled quotes.");
                for(String x:values)add(panel,text(x,14,fg,false));dialog("After-market comparison",panel,null,null);
            });}catch(Exception e){runOnUiThread(()->toast("Cannot replay samples"));}
        }));
        heading("Historical research");
        button(body,"Import private research JSON",()->pick(9));
        List<JSONObject> rows=j.latest("RESEARCH",1);
        if(rows.isEmpty()){note(body,"Choose the research JSON supplied with this build. The workbook stays private.");return;}
        JSONObject r=rows.get(0);note(body,r.optString("summary"));
        History h=collector.history;
        note(body,h.message+"  /  "+j.total("HISTORY")+" Groww sessions saved");
        button(body,h.running?"Pause backfill":"Fetch missing minutes",()->{
            if(h.running){h.running=false;draw();return;}
            var panel=layout(false);note(panel,"Use your Groww history entitlement for the missing stock dates. Runs outside 09:00–16:00 IST on weekdays with sampling off. Fetches remain separate from this report.");
            dialog("Read historical candles",panel,"Start",()->h.start(r));
        });
        Map<String,JSONObject> fills=new HashMap<>();
        for(var f:j.latest("HISTORY",250))fills.put(f.optString("id"),f);
        JSONArray metrics=r.optJSONArray("metrics");
        if(metrics!=null)for(int i=0;i<metrics.length();i++)pair(metrics.optJSONObject(i).optString("name"),metrics.optJSONObject(i).optString("value"));
        button(body,filter.isEmpty()?"Find a symbol":"Filter • "+filter,()->{
            var panel=layout(false);EditText v=field(panel,"Symbol or blank for all",filter,false);
            dialog("Stock history",panel,"Apply",()->{filter=value(v).toUpperCase(Locale.ROOT);draw();});
        });
        JSONArray data=r.optJSONArray("calls");int shown=0;
        if(data!=null)for(int i=0;i<data.length()&&shown<40;i++){JSONObject x=data.optJSONObject(i);
            if(filter.isEmpty()||x.optString("symbol").contains(filter)){
                add(body,text(x.optString("symbol")+"  /  "+x.optString("date"),15,fg,true));
                note(body,x.optString("detail"));JSONObject fill=fills.get(History.id(x.optString("symbol"),x.optString("date")));
                if(fill!=null)note(body,"Groww • "+fill.optInt("inside")+" interior trading minutes • high "+money(fill.optDouble("hi"))+" / low "+money(fill.optDouble("lo")));
                rule();shown++;
            }
        }
        note(body,"Showing "+shown+" calls. Search to narrow the results.");
    }
    EditText field(LinearLayout l,String label,String initial,boolean numeric){
        note(l,label);EditText e=new EditText(this);e.setSingleLine(true);e.setContentDescription(label);e.setMinHeight(dp(48));
        if(numeric)e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setText(initial);add(l,e);return e;
    }
    EditText secret(LinearLayout l,String label){
        EditText v=field(l,label,"",false);v.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        v.setSaveEnabled(false);v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);return v;
    }
    String value(EditText v){return v.getText().toString().trim();}
    double number(EditText v){double n=Double.parseDouble(value(v));if(!Double.isFinite(n)||n<=0)throw new IllegalArgumentException();return n;}
    void dialog(String title,LinearLayout content,String positive,Runnable cb){
        ScrollView sv=new ScrollView(this);content.setPadding(dp(21),dp(6),dp(21),dp(12));sv.addView(content);
        var b=new MaterialAlertDialogBuilder(this).setTitle(title).setView(sv).setNegativeButton("Close",null);
        if(positive!=null)b.setPositiveButton(positive,(d,w)->{try{cb.run();}catch(Exception e){toast("Check the entered values");}});
        var d=b.create();if(d.getWindow()!=null)d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);d.show();
    }
    void replay(String op,String symbol,String id){
        var c=layout(false);EditText s=field(c,"NSE symbol",symbol,false);s.setEnabled(symbol.isEmpty());
        EditText b=field(c,"Bid (₹)","",true),a=field(c,"Ask (₹)","",true),tick=field(c,"Replay tick size (₹)","0.05",true);
        note(c,"Manual study • "+money(j.budget())+" per leg, no leverage.");
        dialog(op,c,"Record",()->{try{
            String sym=value(s).toUpperCase(Locale.ROOT);double bid=number(b),ask=number(a),step=number(tick);
            if(!SignalParser.valid(sym)||ask<bid||step>bid||op.equals("BUY")&&(!collector.allow()||ask/bid>1.003))throw new IllegalArgumentException();
            if(!j.step(false,op,sym,id.isEmpty()?UUID.randomUUID().toString():id,System.currentTimeMillis(),bid,ask,step,collector.allow())){toast("Check budget, duplicate or active study");return;}
            forward=false;nav.setSelectedItemId(1);draw();
        }catch(Exception e){toast("Check the symbol, pause, bid, ask and spread");}});
    }
    void budget(){
        var c=layout(false);EditText b=field(c,"Capital ceiling per stock (₹)",Double.toString(j.budget()),true);
        note(c,"Replay uses cash only. Estimates use the last saved ceiling and require Groww access.");
        EditText symbol=field(c,"NSE symbol for estimate","",false);CheckBox sell=new CheckBox(this);sell.setText("Estimate short margin");add(c,sell);
        button(c,"Check MIS margin",()->{
            String sym=value(symbol).toUpperCase(Locale.ROOT);boolean shortSide=sell.isChecked();
            if(!SignalParser.valid(sym)||!api.valid()){toast("Enter a symbol and connect Groww");return;}
            collector.run(()->{try{api.estimate(sym,shortSide,j.budget(),j.pref("hard",1)/100);}
                catch(Exception e){api.cost="Estimate unavailable";throw e;}finally{runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){var v=layout(false);note(v,api.cost);dialog("MIS estimate",v,null,null);}});}});
        });
        note(c,api.cost);dialog("Budget",c,"Save",()->{double n=number(b);if(n>1e12)throw new IllegalArgumentException();j.prefs.edit().putString("budget",""+n).commit();draw();});
    }
    void permission(){startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
    void settings(){
        var c=layout(false);note(c,"2.0.0-shadow   /   Live orders disabled\n"+api.last);
        button(c,"Notification access",this::permission);
        button(c,"Groww read-only access",this::login);
        button(c,collector.enabled()?"Stop sampling":"Start sampling",()->{
            if(!collector.enabled()&&!api.valid()){toast("Sign in first");return;}
            boolean on=!collector.enabled();j.prefs.edit().putBoolean("sample",on).commit();collector.resume();toast(on?"Quote studies enabled":"Sampling stopped");draw();
        });
        button(c,"Disarm and forget session",()->{j.prefs.edit().putBoolean("pause",true).commit();collector.stop();toast("Disarmed");draw();});
        button(c,"Shadow parameters",this::strategy);
        button(c,"Encrypted backup",()->pick(7));button(c,"Restore into empty journal",()->pick(8));
        note(c,"Sampling records top-of-book quotes about every five seconds per watched symbol while connected. Stop it to end collection.\nJournal • "+j.count()+" rows   /   "+j.total("OBS")+" observations\nLegacy archive • "+j.total("LEGACY")+" rows\nGroww calls this process • "+api.requests);
        for(var q:j.latest("FAULT",4))note(c,when(q.optLong("at"))+"  "+q.optString("reason"));
        dialog("Settings",c,null,null);
    }
    void login(){
        var c=layout(false);note(c,"Use today's access token alone or your approved API key and a fresh authenticator code. Never enter your TOTP seed. Only the session token is saved, encrypted on this device.");
        EditText key=secret(c,"Access token or API key"),otp=secret(c,"Six-digit TOTP for API key only"),ip=field(c,"Optional expected IP","",false);
        note(c,"An IP check contacts api.ipify.org without Groww credentials. A match does not confirm broker approval. Leave credentials empty to recheck your session.");
        note(c,"Profile • "+api.profile+"\nIP • "+api.ip+"\nQuotes • "+api.data+"\n"+api.last);
        dialog("Groww • read only",c,"Check",()->{
            String k=value(key),o=value(otp),address=value(ip);key.setText("");otp.setText("");
            if(collector.busy){toast("Check already running");return;}
            collector.run(()->{if(!k.isEmpty()){j.prefs.edit().putBoolean("sample",false).commit();api.login(k,o);}api.verify(address);api.master();});
            toast("See Live for results");nav.setSelectedItemId(1);
        });
    }
    void strategy(){
        var c=layout(false);EditText a=field(c,"Activation %",""+j.pref("arm",.5),true),t=field(c,"Distance %",""+j.pref("trail",.11),true),h=field(c,"Hard stop %",""+j.pref("hard",1),true);
        note(c,"New experiments only. No configuration is approved for real orders.");
        dialog("Shadow parameters",c,"Save",()->{double x=number(a),y=number(t),z=number(h);if(Math.max(x,Math.max(y,z))>10)throw new IllegalArgumentException();
            j.prefs.edit().putString("arm",""+x).putString("trail",""+y).putString("hard",""+z).commit();draw();});
    }
    void pick(int code){
        Intent i=new Intent(code==7?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(code==7?"application/octet-stream":"*/*");if(code==7)i.putExtra(Intent.EXTRA_TITLE,"Multify-"+System.currentTimeMillis()+".mib");
        startActivityForResult(i,code);
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();if(!"content".equals(uri.getScheme()))return;
        if(code==9){transfer(code,uri,new char[0]);return;}
        if(code==8&&j.count()>0){toast("Restore requires an empty journal. Current data kept.");return;}
        var c=layout(false);EditText p=secret(c,"Backup passphrase • 10+ characters");
        note(c,"Keep a separate copy of the passphrase. Groww credentials are excluded.");
        dialog(code==7?"Encrypt backup":"Restore backup",c,"Continue",()->{char[] pwd=p.getText().toString().toCharArray();p.setText("");if(pwd.length<10)throw new IllegalArgumentException();transfer(code,uri,pwd);});
    }
    void transfer(int code,Uri uri,char[] pwd){
        files.execute(()->{try{
            if(code==7)j.backup(getContentResolver().openOutputStream(uri,"wt"),pwd);
            else if(code==8)j.restore(getContentResolver().openInputStream(uri),pwd);
            else{
                String data=ReadOnly.read(getContentResolver().openInputStream(uri),800000);
                JSONObject r=new JSONObject(data);if(!"multify.study.2".equals(r.getString("schema")))throw new IOException();
                for(String group:new String[]{"metrics","calls"}){
                    JSONArray list=r.getJSONArray(group);if(list.length()>2000)throw new IOException();
                    for(int i=0;i<list.length();i++)list.getJSONObject(i);
                }
                String id="report-"+Journal.hash(data);if(!j.has(id))j.save(r.put("id",id).put("at",System.currentTimeMillis()).put("kind","RESEARCH").put("symbol",""));
            }
            runOnUiThread(()->{toast("Completed");draw();});
        }catch(Exception e){runOnUiThread(()->toast("Could not complete. Check the file, passphrase or destination."));}
        finally{Arrays.fill(pwd,'\0');}});
    }
}
