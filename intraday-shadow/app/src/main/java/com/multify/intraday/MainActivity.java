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
import com.google.android.material.materialswitch.MaterialSwitch;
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
        ui.postDelayed(this,tab==0&&collector.enabled()&&j.fast()?900:3500);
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
        Actions act=j.actions();
        TextView summary=text("BUY   "+act.buyLabel()+"\nSELL   "+act.bookLabel(),14,fg,true);
        summary.setPadding(0,dp(8),0,dp(6));add(hero,summary);
        button(hero,"Alert actions",this::actions);
        button(hero,"Groww & real trading",this::broker);
        var desk=collector.desk;
        pair("Real money","Locked · no orders");
        pair("Alert checks",desk.enabled()?"On · read only":"Off");
        if(desk.updated!=0){
            add(body,text(desk.result,15,fg,true));note(body,when(desk.updated)+" IST · last check");
        }
        pair("Listener",SignalListener.connected?"Connected":"Disconnected");
        pair("Groww",api.valid()?"Token stored":"Sign-in required");
        pair("Quote sampling",collector.enabled()?(j.fast()?"Fast":"Standard")+" · "+collector.watching+" watched":"Off");
        if(!collector.lastAction.isEmpty())pair("Alert to simulation",collector.lastAction+" · "+collector.lastActionMs+" ms");
        pair("Last read",api.last);
        if(collector.lastSample>0)pair("Quote received",when(collector.lastSample)+" · "+collector.lastReadMs+" ms");
        if(collector.busy)note(body,"Checking Groww…");
        if(api.valid()){pair("Profile",api.profile);pair("Market data",api.data);pair("IP check",api.ipStatus());pair("MIS available",money(api.funds));pair("Positions",api.exposure);if(!api.orders.equals("Not checked"))pair("Cash orders",api.orders);if(!api.positions.isEmpty())add(body,text(api.positions+"\nAccount snapshot only. Manage these positions in Groww.",14,warn,true));pair("Checked",when(api.checked));}
        button(body,collector.allow()?"Pause new shadow entries":"Resume shadow entries",()->{collector.desk.cancel("Entry setting changed");j.prefs.edit().putBoolean("pause",collector.allow()).commit();draw();});
        heading("Open experiments");sources();showLegs(false);
        heading("Replay desk");note(body,"Use bid and ask from one stock in chronological order. Each direction is a separate study.");
        var r=layout(true);button(r,"BUY alert",()->replay("BUY","",""));button(r,"Book Profit",()->replay("BOOK","",""));add(body,r);
        r=layout(true);button(r,"Next quote",()->replay("TICK","",""));button(r,"Session end",()->replay("END","",""));add(body,r);
        if(act.on(Actions.DIRECT))button(body,"Bearish release",()->replay("SHORT","",""));
        note(body,act.on(Actions.TRAILING)?fmt("%.2f%% activation   /   %.2f%% trail   /   %.2f%% stop",j.pref("arm",.5),j.pref("trail",.11),j.pref("hard",1)):fmt("Fixed hard stop %.2f%% · trailing off",j.pref("hard",1)));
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
            JSONObject outcome=j.action(id);
            if(outcome!=null){
                String action=outcome.optString("op");
                Actions atEvent=new Actions(outcome.optInt("actions",-1));
                if("BUY".equals(action))action=atEvent.buyLabel();
                if("BOOK".equals(action))action=atEvent.on(Actions.CLOSE)?"Book close":"Book held";
                if(action.isEmpty())action=outcome.optString("reason");
                add(body,text(action+" · "+(outcome.optLong("at")-e.optLong("at"))+" ms from receipt",14,ink,true));
            }
            JSONObject q=quotes.get(id);
            if(q!=null)note(body,"Bid "+money(q.optDouble("bid"))+" / Ask "+money(q.optDouble("ask"))+" · "+q.optString("op")+" "+q.optString("reason")+"\n"+when(q.optLong("at"))+"  ·  "+q.optLong("networkMs")+" ms read");
            add(body,text(e.optString("raw"),13,muted,false));
            if((type.equals("RELEASE")||type.equals("BOOK_PROFIT")||type.equals("SHORT_OBSERVATION"))&&e.optString("state").equals("Observed"))
                button(body,"Replay with quote",()->replay(type.equals("RELEASE")?"BUY":type.equals("SHORT_OBSERVATION")?"SHORT":"BOOK",s,id));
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
    androidx.appcompat.app.AlertDialog dialog(String title,LinearLayout content,String positive,Runnable cb){
        ScrollView sv=new ScrollView(this);content.setPadding(dp(21),dp(6),dp(21),dp(12));sv.addView(content);
        var b=new MaterialAlertDialogBuilder(this).setTitle(title).setView(sv).setNegativeButton("Close",null);
        if(positive!=null)b.setPositiveButton(positive,(d,w)->{try{cb.run();}catch(Exception e){toast("Check the entered values");}});
        var d=b.create();if(d.getWindow()!=null)d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);d.show();return d;
    }
    void replay(String op,String symbol,String id){
        var c=layout(false);EditText s=field(c,"NSE symbol",symbol,false);s.setEnabled(symbol.isEmpty());
        EditText b=field(c,"Bid (₹)","",true),a=field(c,"Ask (₹)","",true),tick=field(c,"Replay tick size (₹)","0.05",true);
        note(c,"Manual study · "+j.actions().buyLabel()+" on BUY. Saved stock limits apply. No leverage.");
        dialog(op,c,"Record",()->{try{
            String sym=value(s).toUpperCase(Locale.ROOT);double bid=number(b),ask=number(a),step=number(tick);
            if(!SignalParser.valid(sym)||ask<bid||step>=bid||(op.equals("BUY")||op.equals("SHORT"))&&(!collector.allow()||ask/bid>1.003))throw new IllegalArgumentException();
            if(!j.step(false,op,sym,id.isEmpty()?UUID.randomUUID().toString():id,System.currentTimeMillis(),bid,ask,step,collector.allow())){toast("Check alert actions, budget or active study");return;}
            forward=false;nav.setSelectedItemId(1);draw();
        }catch(Exception e){toast("Check the symbol, pause, bid, ask and spread");}});
    }
    void budget(){
        var c=layout(false);EditText b=field(c,"Default budget per stock (₹)",Double.toString(j.budget()),true);
        note(c,j.actions().both()?"A dual BUY splits this amount equally between LONG and SHORT.":"One direction can use the full budget. Whole shares only.");
        if(!j.overrides().isEmpty())note(c,"Stock budgets\n"+j.overrides());
        EditText symbol=field(c,"NSE symbol (optional)","",false);
        EditText custom=field(c,"Budget for this symbol (₹)","",true);
        note(c,"Enter a symbol and amount to override the default. Save a symbol with a blank amount to remove its override. Existing quantities stay fixed.");
        CheckBox sell=new CheckBox(this);sell.setText("Estimate short margin");add(c,sell);
        button(c,"Check MIS margin",()->{
            String sym=value(symbol).toUpperCase(Locale.ROOT);boolean shortSide=sell.isChecked();
            if(!SignalParser.valid(sym)||!api.valid()){toast("Enter a symbol and connect Groww");return;}
            final double amount;
            try{
                amount=value(custom).isEmpty()?j.budget(sym):number(custom);
                if(amount>1e12)throw new IllegalArgumentException();
            }catch(Exception e){toast("Check the stock budget");return;}
            collector.run(()->{try{api.estimate(sym,shortSide,amount,j.pref("hard",1)/100);}
                catch(Exception e){api.cost="Estimate unavailable";throw e;}finally{runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){var v=layout(false);note(v,api.cost);dialog("MIS estimate",v,null,null);}});}});
        });
        note(c,"MIS estimates use a single direction and the stock amount or saved budget. Shadow uses cash only.");
        note(c,api.cost);dialog("Budget",c,"Save",()->{
            try{j.limits(number(b),value(symbol).toUpperCase(Locale.ROOT),value(custom).isEmpty()?0:number(custom));}
            catch(Exception e){throw new IllegalArgumentException();}
            collector.desk.cancel("Budget changed");toast("Budget saved");draw();
        });
    }
    MaterialSwitch toggle(LinearLayout c,String label,boolean checked){
        var sw=new MaterialSwitch(this);
        sw.setText(label);sw.setContentDescription(label);sw.setTextColor(fg);sw.setTextSize(15);
        sw.setMinHeight(dp(52));sw.setSwitchPadding(dp(12));sw.setChecked(checked);add(c,sw);return sw;
    }
    void group(LinearLayout l,String title){
        var v=text(title,12,ink,true);v.setPadding(0,dp(15),0,dp(2));add(l,v);
    }
    androidx.appcompat.app.AlertDialog actions(){
        var c=layout(false);Actions a=j.actions();
        note(c,"Shadow only · switches control simulated trades. Enable notification access and Groww sampling for new alerts.");
        group(c,"ON A BUY ALERT");
        var buy=toggle(c,"Open LONG",a.on(Actions.BUY));
        var counter=toggle(c,"Open SHORT on BUY",a.on(Actions.COUNTER));
        var hint=text("",14,muted,false);add(c,hint);
        Runnable update=()->{boolean both=buy.isChecked()&&counter.isChecked();
            hint.setText(both?"Both open on the same quote. Half the stock budget goes to each.":
                buy.isChecked()?"Buy at the first eligible ask.":counter.isChecked()?"Short at the first eligible bid.":"Log this alert without an entry.");};
        buy.setOnCheckedChangeListener((v,b)->update.run());counter.setOnCheckedChangeListener((v,b)->update.run());update.run();
        group(c,"ON SELL / BOOK PROFIT");
        var close=toggle(c,"Close matching positions",a.on(Actions.CLOSE));
        var post=toggle(c,"Open SHORT after closing",a.on(Actions.POST));
        post.setEnabled(close.isChecked());
        close.setOnCheckedChangeListener((v,b)->{if(!b)post.setChecked(false);post.setEnabled(b);});
        note(c,"Closing sells a long or covers a short. With closing off, stops and session exits still apply. A new short requires a matching BUY campaign.");
        var direct=toggle(c,"Short a bearish release",a.on(Actions.DIRECT));
        note(c,"Only the verified paid layout with a target below entry and a stop above it qualifies.");
        group(c,"RISK AND SPEED");
        var trail=toggle(c,"Trailing stop",a.on(Actions.TRAILING));
        note(c,fmt("Activate %.2f%% · trail %.2f%% · hard stop %.2f%%. The hard stop stays on.",j.pref("arm",.5),j.pref("trail",.11),j.pref("hard",1)));
        button(c,"Edit stop percentages",this::strategy);
        var fast=toggle(c,"Fast quote checks",j.fast());
        note(c,"Prioritize alerts and target 350 ms between request starts for one open stock. More symbols, network time and broker limits can slow this down.");
        group(c,"OPTIONAL RESEARCH");
        var extra=toggle(c,"Confirmation and reversal studies",a.on(Actions.EXTRA));
        note(c,"Separate experiments use their own simulated budgets. Stop settings apply to new positions. Disabling entries never disables exits.");
        return dialog("Alert actions",c,"Save",()->{
            int flags=(buy.isChecked()?Actions.BUY:0)|(counter.isChecked()?Actions.COUNTER:0)|
                (close.isChecked()?Actions.CLOSE:0)|(post.isChecked()?Actions.POST:0)|(direct.isChecked()?Actions.DIRECT:0)|
                (trail.isChecked()?Actions.TRAILING:0)|(extra.isChecked()?Actions.EXTRA:0);
            if(!j.configure(flags,fast.isChecked())){toast("Unable to save settings");return;}
            collector.desk.cancel("Alert actions changed");collector.paceChanged();toast("Shadow actions saved");draw();
        });
    }
    void permission(){startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
    void settings(){
        var c=layout(false);note(c,"2.2.0-control   /   Live orders disabled\n"+api.last);
        button(c,"Alert actions",this::actions);
        button(c,"Notification access",this::permission);
        button(c,"Groww & real trading",this::broker);
        button(c,collector.enabled()?"Stop sampling":"Start sampling",()->{
            if(!collector.enabled()&&!api.valid()){toast("Sign in first");return;}
            if(collector.busy||collector.history.running){toast("Finish account checks or pause backfill first");return;}
            boolean on=!collector.enabled();j.prefs.edit().putBoolean("sample",on).commit();collector.resume();toast(on?"Quote studies enabled":"Sampling stopped");draw();
        });
        button(c,"Disarm and forget session",()->{j.prefs.edit().putBoolean("pause",true).commit();collector.stop();toast("Disarmed");draw();});
        button(c,"Shadow parameters",this::strategy);
        button(c,"Encrypted backup",()->pick(7));button(c,"Restore into empty journal",()->pick(8));
        note(c,"Fast checks prioritize open stocks. Standard checks target five seconds. Stopping sampling also stops simulated exit monitoring.\nJournal • "+j.count()+" rows   /   "+j.total("OBS")+" observations\nLegacy archive • "+j.total("LEGACY")+" rows\nGroww calls this process • "+api.requests);
        for(var q:j.latest("FAULT",4))note(c,when(q.optLong("at"))+"  "+q.optString("reason"));
        settingsPanel=dialog("Settings",c,null,null);
    }
    androidx.appcompat.app.AlertDialog brokerPanel,settingsPanel;
    void closeSetup(){
        if(brokerPanel!=null)brokerPanel.dismiss();
        if(settingsPanel!=null)settingsPanel.dismiss();
        brokerPanel=null;settingsPanel=null;
    }
    androidx.appcompat.app.AlertDialog broker(){
        var c=layout(false);BrokerDesk desk=collector.desk;
        group(c,"REAL MONEY");
        var live=toggle(c,"Automatic broker orders",false);
        live.setEnabled(false);
        note(c,"Locked in this build. A sign-in or IP match cannot enable orders. MIS fills, stop changes, cancellation and restart recovery still need broker testing.");
        group(c,"GROWW CONNECTION");
        note(c,(api.valid()?api.profile:"Sign-in required")+"\n"+api.ipStatus()+"\n"+api.last);
        button(c,api.valid()?"Sign in or recheck IP":"Connect Groww",this::login);
        if(api.saved())button(c,"Use saved TOTP login",()->connect("","","",true,false,true));
        if(!SignalListener.connected)button(c,"Notification access",this::permission);
        group(c,"READ-ONLY CHECKS");
        note(c,"Check your fixed network, cash, margin, MIS positions, today’s cash orders and active OCOs. No funds are reserved.");
        button(c,"Check Groww account",()->{desk.check(false);returnLive();});
        var check=toggle(c,"Check new Multify alerts",desk.enabled());
        note(c,"Checks new releases against a fresh quote and your stock budget. Choose LONG or a bearish release under Alert actions. Book Profit is exit only. Results appear on Live.");
        note(c,"The switch resets on sign-out, restart, listener disconnect or changes to your settings. Switch it on again after a network change. No order or protective stop is sent.");
        var d=dialog("Groww & real trading",c,null,null);brokerPanel=d;
        check.setOnCheckedChangeListener((v,active)->{
            if(active)desk.check(true);else desk.cancel("Stopped");
            d.dismiss();returnLive();
        });
        return d;
    }
    void returnLive(){
        closeSetup();nav.setSelectedItemId(1);draw();toast("See Live for the latest result");
    }
    void connect(String k,String o,String address,boolean pair,boolean save,boolean useSaved){
        if(collector.busy||collector.history.running){toast("Finish other account checks first");return;}
        if(collector.enabled()&&(!k.isEmpty()||useSaved)){toast("Stop sampling before changing credentials");return;}
        collector.desk.cancel("Groww login changed");
        collector.run(()->{
            if(!k.isEmpty()||useSaved)j.prefs.edit().putBoolean("sample",false).commit();
            api.signIn(k,o,address,pair,save,useSaved);api.master();
        });
        returnLive();
    }
    androidx.appcompat.app.AlertDialog login(){
        var c=layout(false);
        var mode=new RadioGroup(this);
        var pair=new RadioButton(this);pair.setText("Trader Pro · TOTP token and secret");pair.setId(View.generateViewId());mode.addView(pair);
        var daily=new RadioButton(this);daily.setText("Daily access token");daily.setId(View.generateViewId());mode.addView(daily);
        var code=new RadioButton(this);code.setText("API key and six-digit code");code.setId(View.generateViewId());mode.addView(code);
        pair.setChecked(true);add(c,mode);
        note(c,"Complete any required daily approval in Groww. Enter credentials on this phone only. Keep automatic date and time on.");
        EditText key=secret(c,"Groww token or key");
        LinearLayout part=layout(false);add(c,part);
        EditText seed=secret(part,"TOTP secret from Groww (Base32)");
        var save=toggle(part,"Remember TOTP pair on this device",false);
        note(part,"Optional. Android Keystore protects the saved login. Disarm and forget removes it.");
        LinearLayout OTP=layout(false);add(c,OTP);
        EditText otp=secret(OTP,"Current six-digit code");OTP.setVisibility(View.GONE);
        EditText ip=secret(c,"Registered static IP");
        mode.setOnCheckedChangeListener((v,id)->{
            key.setText("");seed.setText("");otp.setText("");save.setChecked(false);
            part.setVisibility(pair.isChecked()?View.VISIBLE:View.GONE);
            OTP.setVisibility(code.isChecked()?View.VISIBLE:View.GONE);
        });
        note(c,"For new alert checks enter the IP registered with Groww. The address is compared using api.ipify.org, which receives no Groww credentials. Only the TOTP pair requires an IP for sign-in.");
        return dialog("Connect Groww",c,"Check",()->{
            String k=value(key),o=pair.isChecked()?value(seed):code.isChecked()?value(otp):"",address=value(ip);
            key.setText("");seed.setText("");otp.setText("");ip.setText("");
            if(code.isChecked()&&!o.matches("[0-9]{6}")){toast("Enter the current six-digit code");return;}
            if(k.isEmpty()&&(pair.isChecked()||!api.valid())){toast("Enter your Groww credentials");return;}
            connect(k,o,address,pair.isChecked(),save.isChecked(),false);
        });
    }
    void strategy(){
        var c=layout(false);EditText a=field(c,"Activation %",""+j.pref("arm",.5),true),t=field(c,"Distance %",""+j.pref("trail",.11),true),h=field(c,"Hard stop %",""+j.pref("hard",1),true);
        note(c,"New experiments only. No configuration is approved for real orders.");
        dialog("Shadow parameters",c,"Save",()->{double x=number(a),y=number(t),z=number(h);if(Math.max(x,Math.max(y,z))>10)throw new IllegalArgumentException();
            collector.desk.cancel("Stop settings changed");j.prefs.edit().putString("arm",""+x).putString("trail",""+y).putString("hard",""+z).commit();draw();});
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
