package com.multify.intraday;

import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import androidx.appcompat.app.AlertDialog;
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
    static final String[] TABS={"Home","Alerts","Trades"};
    private final int[] icons={R.drawable.live,R.drawable.signals,R.drawable.trades};
    private final Handler ui=new Handler(Looper.getMainLooper());
    private static final ExecutorService files=Executors.newSingleThreadExecutor();
    private Journal j;private Collector collector;private ReadOnly api;
    private LinearLayout body;private ScrollView scroll;BottomNavigationView nav;
    private int tab,ink,muted,fg,wash,line,warn;
    private String feedback="";private long visible=-1;
    static final int LOG_EXPORT=310;
    private String exportDay="";
    private final Runnable refresh=new Runnable(){public void run(){
        if(j.revision!=visible||tab==0)draw();
        ui.postDelayed(this,tab==0&&collector.enabled()?1000:2300);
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
        if(state!=null){tab=Math.min(2,state.getInt("tab"));exportDay=state.getString("exportDay","");}
        j=Journal.get(this);collector=Collector.get(this);api=collector.api;
        if(!j.prefs.contains("actions"))try{j.simpleSettings(true);}catch(Exception e){toast("Check trade settings");}
        var root=layout(false);root.setBackgroundColor(getColor(R.color.paper));setContentView(root);
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,i)->{
            var b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(b.left,b.top,b.right,b.bottom);return i;});
        LinearLayout top=layout(true),title=layout(false);top.setPadding(dp(18),dp(7),dp(9),dp(7));
        add(title,text("Multify 3.9.0",23,fg,true));modeLine=text("REAL MONEY OFF",11,warn,true);add(title,modeLine);weight(top,title,1);
        var logs=new MaterialButton(this,null,com.google.android.material.R.attr.materialButtonOutlinedStyle);
        logs.setText("Logs");logs.setTextColor(ink);logs.setTextSize(14);logs.setAllCaps(false);logs.setMinWidth(0);
        logs.setPadding(dp(8),0,dp(8),0);logs.setOnClickListener(v->logs());
        top.addView(logs,new LinearLayout.LayoutParams(dp(64),dp(48)));
        icon(top,R.drawable.budget,"Budget",this::budget);icon(top,R.drawable.settings,"Trade rules",this::actions);add(root,top);
        scroll=new ScrollView(this);body=layout(false);body.setPadding(dp(18),0,dp(18),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        nav=new BottomNavigationView(this);nav.setLabelVisibilityMode(1);
        for(int i=0;i<3;i++)nav.getMenu().add(0,i+1,i,TABS[i]).setIcon(icons[i]);
        nav.setSelectedItemId(tab+1);
        nav.setOnItemSelectedListener(it->{tab=it.getItemId()-1;scroll.scrollTo(0,0);draw();return true;});
        add(root,nav);note(body,"Opening trades…");
        files.execute(()->{j.init();collector.resume();if(collector.real.exposed()&&!collector.real.armed)collector.real.recover();runOnUiThread(this::draw);});
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putInt("tab",tab);b.putString("exportDay",exportDay);}
    @Override public void onResume(){super.onResume();if(j!=null){draw();collector.logs.resume();collector.daily.opened();}ui.postDelayed(refresh,1000);}
    @Override public void onPause(){ui.removeCallbacks(refresh);super.onPause();}
    static String fmt(String f,Object... args){return String.format(Locale.ROOT,f,args);}
    static String money(double n){return Double.isFinite(n)?fmt("₹%,.2f",n):"Unavailable";}
    static String when(long ms){return ms==0?"—":DateTimeFormatter.ofPattern("dd MMM · HH:mm:ss",Locale.ROOT).format(Rules.time(ms));}
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    void draw(){
        if(isDestroyed()||isFinishing())return;
        modeLine.setText(collector.real.armed?(Rules.start(collector.now())?"REAL MONEY · LIVE":"REAL MONEY · EXITS ONLY"):collector.real.starting?"CHECKING GROWW":
            collector.real.standby.enabled()?"24/7 STANDBY · ENTRIES WAITING":collector.real.exposed()?"REAL POSITIONS · ENTRIES OFF":collector.following()?"SIMULATION · REAL MONEY OFF":"REAL MONEY OFF");
        int y=scroll.getScrollY();body.removeAllViews();visible=j.revision;
        if(!j.error.isEmpty())add(body,text(j.error,15,warn,true));
        switch(tab){case 0->live();case 1->signals();case 2->trades();}
        if(y>0)scroll.post(()->scroll.scrollTo(0,y));
    }

    LinearLayout panel(){
        var c=layout(false);GradientDrawable bg=new GradientDrawable();
        bg.setColor(wash);bg.setCornerRadius(dp(22));c.setBackground(bg);
        c.setPadding(dp(17),dp(12),dp(17),dp(12));add(body,c);return c;
    }
    void headline(LinearLayout l,String left,String right,int color){
        LinearLayout r=layout(true);weight(r,text(left,16,fg,true),1);
        TextView a=text(right,15,color,true);a.setGravity(Gravity.END);weight(r,a,1);add(l,r);
    }
    void primary(LinearLayout l,String label,Runnable action){
        MaterialButton b=new MaterialButton(this);
        b.setText(label);b.setAllCaps(false);b.setTextSize(15);b.setMinHeight(dp(54));
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ink));
        b.setTextColor(getColor(R.color.paper));b.setCornerRadius(dp(15));b.setOnClickListener(v->action.run());
        add(l,b);
    }
    boolean connected(){return api.valid()&&api.profile.equals("NSE cash enabled")&&api.sameNetwork();}

    private TextView modeLine;
    AlertDialog logs(){
        var data=collector.logs;
        var box=layout(false);String today=Rules.day(collector.now());
        final java.time.LocalDate[] day={java.time.LocalDate.parse(today)};
        add(box,text("Daily trading log",18,fg,true));
        note(box,"Multify alerts, order changes, stops, errors and 50 stock and market measurements are recorded on this phone when available.");
        var date=text(today+" · IST",17,ink,true);add(box,date);
        button(box,"Choose day",()->{
            var t=day[0];
            var picker=new android.app.DatePickerDialog(this,(p,y,m,d)->{
                day[0]=java.time.LocalDate.of(y,m+1,d);date.setText(day[0]+" · IST");
            },t.getYear(),t.getMonthValue()-1,t.getDayOfMonth());
            picker.getDatePicker().setMaxDate(java.time.LocalDate.parse(today).atTime(23,59,59)
                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
            picker.show();
        });
        note(box,"The study starts after 3:32 pm IST. Open it again to refresh missing data. Trading takes priority.");
        button(box,"Daily review",()->showReview(day[0].toString()));
        note(box,"The ZIP includes quantities and trade results. Login details, broker IDs and your IP are excluded. Nothing is uploaded automatically.");
        if(!data.progress.isEmpty())add(box,text(data.progress,14,ink,true));
        return dialog("Logs",box,data.exporting.get()?null:"Save ZIP",()->{
            exportDay=day[0].toString();
            Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip").putExtra(Intent.EXTRA_TITLE,"Multify-Logs-"+exportDay+".zip");
            startActivityForResult(save,LOG_EXPORT);
        });
    }
    void showReview(String day){
        var box=layout(false);var data=collector.logs;
        var state=text("Reading the local review…",15,fg,false);add(box,state);
        var body=text("",14,fg,false);body.setTextIsSelectable(true);add(box,body);
        final Runnable refresh=()->{
            state.setText("Checking available records…");
            data.study(day,(ok,summary)->runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                state.setText(ok?"Study only · live rules unchanged":summary);
                if(ok)body.setText(summary);
            }));
        };
        if(collector.now()>=MarketStudy.stamp(day,MarketStudy.LENGTH+2)){
            button(box,"Contract note charges",()->{
                var fees=layout(false);
                note(fees,"Optional. Enter total charges for this app’s completed live trades on "+day+" only. Leave blank to use estimates.");
                long current=data.store.charges(day);
                var input=field(fees,"Charges in ₹",current<0?"":fmt("%.2f",current/100.),true);
                dialog("Daily charges",fees,"Save",()->{
                    try{data.store.setCharges(day,value(input));refresh.run();}
                    catch(Exception ignored){throw new IllegalArgumentException();}
                });
            });
        }
        button(box,"Refresh review",refresh);
        dialog("Daily review · "+day,box,null,null);
        files.execute(()->{
            String saved="";
            try{saved=data.store.report(day);}catch(Exception ignored){}
            String local=saved;
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                if(local.isEmpty())refresh.run();
                else{state.setText("Saved on this phone · use Refresh for newer records");body.setText(local);}
            });
        });
    }
    @Override protected void onActivityResult(int code,int result,Intent response){
        super.onActivityResult(code,result,response);
        if(code!=LOG_EXPORT||result!=RESULT_OK||response==null||response.getData()==null||exportDay.isEmpty())return;
        var uri=response.getData();
        if(!"content".equals(uri.getScheme())){toast("Select a document folder");return;}
        String day=exportDay;exportDay="";
        var resolver=getApplicationContext().getContentResolver();
        collector.logs.export(day,()->resolver.openOutputStream(uri,"wt"),(ok,msg)->runOnUiThread(()->{
            if(!isDestroyed()&&!isFinishing()){
                feedback=msg;Toast.makeText(this,msg,Toast.LENGTH_LONG).show();draw();
            }
        }));
        toast("Preparing logs…");draw();
    }
    void confirmLive(){
        if(!connected()){login();return;}
        if(!SignalListener.connected){permission();return;}
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                !=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},30);
            toast("Allow warnings, then enable real money");return;
        }
        if(!getSystemService(android.app.NotificationManager.class).areNotificationsEnabled()){
            toast("Allow trade warnings in Android settings");return;
        }
        if(!api.ddpi){toast("Groww DDPI required for overnight delivery protection");return;}
        if(!collector.real.safeToConnect()){toast("Verify open positions in Groww first");return;}
        if(hasOpen()){toast("Finish open simulations or recover existing positions first");return;}
        boolean flip=j.actions().on(Actions.POST);
        var box=layout(false);
        add(box,text("Real NSE orders",18,warn,true));
        note(box,"Only Multify alerts can open trades. A personal order or position in the same stock can block that stock.");
        note(box,"Budget per order  "+money(j.budget()));
        if(!j.overrides().isEmpty())note(box,j.overrides());
        int count=1+(flip?1:0);
        note(box,"Up to "+count+" orders per stock · "+money(j.budget()*count)+" at this budget. Each stock override applies per order.");
        note(box,"BUY opens delivery only, with an overnight GTT sell stop.");
        note(box,flip?"A bearish release or matching Book Profit can open an MIS short. Delivery stays protected.":"New shorts are off. Delivery stays protected.");
        note(box,"Trailing limits allow one tick beyond the trigger. A triggered order can remain unfilled. Verify DDPI, GTT status and holdings in Groww each day. MIS exits start at 15:10 IST.");
        var continuous=toggle(box,"Keep enabled 24/7",!Rules.start(collector.now()));
        note(box,"Standby remembers this account and budget across days. New orders require a verified session and fresh alerts from 09:15 to 15:00 IST. Groww may require daily approval.");
        note(box,"Across app trades, skip orders that exceed the ₹2,000 daily allowance. At an estimated ₹2,000 net loss, request exits and lock new entries for the day. Fills and final losses can be worse.");
        note(box,"No new shorts above +3% today or without a verified daily change. Exits stay available.");
        note(box,"New trades start trailing at +"+StepStop.percent(j.trailStartBps())+"% in 0.10% steps.");
        note(box,"The 2% stop uses a broker stop-limit. Orders may stay unfilled. A disconnected phone cannot advance the trail or guarantee an exit.");
        note(box,"Use only your approved account and fixed network. Avoid other order apps. Switch off to stop future entries. Check positions directly in Groww.");
        var verified=toggle(box,"I verified separate CNC and MIS fills, GTT, stop resizing, cancellations and recovery with Groww",false);
        var d=dialog("Enable real money?",box,"Confirm real trading",()->{
            if(!verified.isChecked()||!collector.real.safeToConnect()||collector.busy||!connected()||!SignalListener.connected)throw new IllegalArgumentException();
            feedback="";
            try{
                if(continuous.isChecked())collector.real.standby.activate();
                else if(Rules.start(collector.now()))collector.real.arm();
                else toast("Select Keep enabled 24/7 for pre-market standby");
            }catch(Exception ex){toast(ex instanceof ReadOnly.Fault f?f.label:"Check Groww setup and monitoring permission");}
            draw();
        });
        var ok=d.getButton(DialogInterface.BUTTON_POSITIVE);ok.setEnabled(false);
        verified.setOnCheckedChangeListener((v,on)->ok.setEnabled(on));
    }
    void confirmExit(){
        var box=layout(false);
        note(box,"Stop new entries, cancel remaining app entry orders and close only verified app-owned positions with limit orders. Check Groww until all fills are confirmed.");
        dialog("Exit all live trades?",box,"Request exits",()->{collector.real.exitAll();draw();});
    }
    void actualPositions(boolean history){
        var rows=history?collector.real.closed:collector.real.open;
        for(var x:rows){
            var cell=layout(false);cell.setPadding(0,dp(9),0,dp(9));
            long qty=x.optLong("filled")-x.optLong("closed");
            headline(cell,x.optString("symbol"),x.optBoolean("short")?"MIS SHORT":"CNC DELIVERY",warn);
            note(cell,x.optString("phase")+" · "+when(x.optLong("updated")));
            note(cell,fmt("%d filled · %d open · Avg %s",x.optLong("filled"),qty,money(x.optDouble("average"))));
            long sold=x.optLong("fillS")+x.optLong("fillX");
            if(sold>0)note(cell,"Exit fill · "+sold+" at "+money((x.optLong("fillS")*x.optDouble("avgS",0)+x.optLong("fillX")*x.optDouble("avgX",0))/sold));
            if(!history){
                boolean checked=x.optLong("covered")==qty&&qty>0&&!x.has("cancelS")&&!x.has("amend")&&!x.optBoolean("risk");
                note(cell,checked?"Broker trigger "+money(x.optDouble("confirmed"))+" · Limit "+money(x.optDouble("priceS")):"Broker stop · verify in Groww");
                if(!checked&&qty>0)note(cell,"Last verified coverage "+x.optLong("covered")+" of "+qty);
                if(x.has("desired"))note(cell,"Desired stop "+money(x.optDouble("desired"))+
                    (x.optInt("locked")>0?" · Trail +"+StepStop.percent(x.optInt("locked"))+"%":
                    " · Trail starts at +"+StepStop.percent(x.optInt("trailStartBps",StepStop.ARM))+"%"));
                if("CNC".equals(x.optString("product")))note(cell,"GTT · "+x.optString("gttState","Awaiting verification")+
                    (x.optLong("gttExpiry")>0?" · expires "+Rules.day(x.optLong("gttExpiry")):""));
                if(qty>0&&!checked)add(cell,text("Verify protection in Groww now",14,warn,true));
            }else note(cell,"Gross before fees "+money(x.optDouble("gross")));
            add(body,cell);rule();
        }
        if(!history&&rows.isEmpty())note(body,collector.real.needsRecovery?"Match the original account to recover.":"No app-owned live trades open.");
    }
    void live(){
        boolean ready=connected(),listening=SignalListener.connected,active=collector.following();
        LiveDesk real=collector.real;
        LinearLayout c=panel();
        add(c,text("BUDGET PER ORDER",12,ink,true));add(c,text(money(j.budget()),29,fg,true));
        long now=collector.now();String today=Rules.day(now);
        var liveView=real.loss.view;
        DayRisk risk=active&&today.equals(collector.paperDay)?collector.paperRisk:
            !active&&liveView!=null&&liveView.day().equals(today)&&liveView.account().equals(api.accountKey)?liveView.risk():null;
        note(c,"Daily loss limit  ₹2,000"+(risk==null?"":risk.incomplete?"   ·   Check fills":
            "   ·   "+(active?"Sim":"Live")+" est. net  "+money(risk.net())+(risk.stale?"  (stale)":"")));
        if(real.locked())add(c,text("Real entries locked today · check exits in Groww",14,warn,true));
        if(!InstallGuard.single(this))add(c,text(InstallGuard.MESSAGE,14,warn,true));
        MaterialSwitch money=toggle(c,"Real money",real.armed||real.starting||real.standby.enabled());money.setTextSize(18);
        money.setEnabled(!real.locked()||real.armed||real.starting||real.standby.enabled());
        if(real.standby.enabled())note(c,"24/7 enabled · verified market sessions only");
        money.setOnCheckedChangeListener((v,on)->{
            if(on){draw();confirmLive();}
            else{real.pause("New live entries off · monitor open orders");draw();}
        });
        if(!real.operating()){
            boolean simLock=collector.paperLocked(now);
            MaterialSwitch follow=toggle(c,simLock?"Simulation locked today":"Paper trading (optional)",active);
            note(c,"Tests Multify alerts with virtual money. Sends no Groww orders.");
            follow.setEnabled(!simLock);
            follow.setOnCheckedChangeListener((v,on)->{
                if(on&&!ready){draw();login();return;}
                if(on&&!listening){draw();permission();return;}
                if(!collector.follow(on))toast("Check Groww and notification access");
                else feedback=on?"Simulation on":"New simulations paused";
                draw();
            });
        }
        if(collector.busy)note(c,"Connecting to Groww…");
        else if(!ready){
            if(api.saved())primary(c,"Connect with saved login",()->connect("","","",Mode.SAVED));
            else primary(c,"Connect Groww",this::login);
        }else if(!listening)primary(c,"Allow Multify notifications",this::permission);
        if(real.armed&&!Rules.start(collector.now()))note(c,"Exits only · no new positions after 15:00 IST");
        if(!real.banner.isEmpty()&&!(real.armed&&!Rules.start(collector.now())&&real.banner.startsWith("Live on")))
            add(c,text(real.banner,14,real.armed?fg:warn,true));
        if(real.exposed()){
            if(!real.armed&&ready)button(c,"Recheck live positions",real::recover);
            button(c,"Exit all live trades",this::confirmExit);
        }
        if(!real.operating()&&!feedback.isEmpty()&&!collector.busy)add(body,text(feedback,14,ink,true));
        if(api.saved()&&!collector.busy){
            if(!collector.daily.message.isEmpty())note(body,collector.daily.message);
            else if(!ready)note(body,"TOTP and IP saved · daily sign-in enabled");
        }
        if(!api.last.isEmpty()&&(api.last.contains("failed")||api.last.contains("401")||api.last.contains("403")||
                 api.last.contains("429")||api.last.contains("interrupted")||api.last.contains("mismatch")))
            add(body,text(api.last,14,warn,true));
        if(ready&&!api.ddpi)note(c,"DDPI not active · required for automated overnight delivery sales");
        if(active||collector.watching>0||real.priority())note(c,collector.feed.state);
        else if(ready&&!collector.feed.diagnostic().isEmpty())note(c,collector.feed.diagnostic());
        if(collector.logs.exporting.get())note(c,collector.logs.progress);
        if(!collector.notice.message.isEmpty()&&!collector.notice.message.equals(real.banner))
            add(body,text("Last warning · "+collector.notice.message,14,warn,true));
        LinearLayout status=layout(true);status.setPadding(0,dp(7),0,dp(7));
        button(status,ready?"Groww · Connected":api.saved()?"Groww · Saved":"Groww setup",this::login);
        button(status,listening?"Alerts · Connected":"Allow alerts",this::permission);add(body,status);
        Actions a=j.actions();
        note(body,"BUY → Delivery only"+(a.on(Actions.POST)?"    SELL → MIS short":"    Shorts off"));
        note(body,"Up to "+(1+(a.on(Actions.POST)?1:0))+"× per stock · delivery GTT overnight");
        note(body,"New trades · 2% stop · Trail at +"+StepStop.percent(j.trailStartBps())+"% in 0.10% steps");
        heading("Open positions");
        if(real.operating()||!active&&!hasOpen())actualPositions(false);else positions(false);
        if(!real.last.isEmpty())note(body,"Real · "+real.last);
        if(active&&!collector.lastAction.isEmpty())note(body,collector.lastAction+"  ·  "+collector.lastActionMs+" ms");
    }
    String exitName(ShadowEngine.Exit reason){
        return switch(reason){
            case HARD_STOP->"Stop loss";case TRAIL_STOP->"Trailing stop";case BOOK_PROFIT->"Multify exit";
            case DAILY_LIMIT->"Daily loss limit";case SESSION_END->"Market close";case UNRESOLVED->"Exit price unavailable";
        };
    }
    void positions(boolean closed){
        int count=0;
        synchronized(j){
            List<ShadowEngine.Position> all=j.engine(true).positions();
            for(int i=all.size()-1;i>=0;i--){
                ShadowEngine.Position p=all.get(i);if(p.closed()!=closed)continue;
                if(closed&&count>=80)break;
                count++;
                LinearLayout cell=layout(false);cell.setPadding(0,dp(8),0,dp(10));
                headline(cell,p.symbol+"  ·  "+p.side,Double.isFinite(p.gain())?fmt("%+.2f%%",p.gain()):"—",p.gain()<0?warn:ink);
                note(cell,fmt("%,d shares   ·   Average %s",p.qty,money(p.entry)));
                if(closed){
                    note(cell,exitName(p.reason())+"   ·   "+money(p.exitPrice()));
                    note(cell,when(p.enteredAt)+" → "+(p.exitedAt()>0?when(p.exitedAt()):"—"));
                    if(Double.isFinite(p.net()))add(cell,text("Est. net "+money(p.net()),15,p.net()<0?warn:ink,true));
                }else{
                    note(cell,"Last exit quote "+money(p.mark()));
                    String label=p.armed()?"Trailing stop":"Stop loss";
                    if(p.ladder!=null&&p.armed())label+=fmt("  +%.2f%%",p.ladder.lockedBps()/100.0);
                    headline(cell,label,money(p.stop()),ink);
                    long age=System.currentTimeMillis()-p.lastQuoteAt();
                    if(!collector.enabled()||age>5000||age<0)
                        add(cell,text("Waiting for a fresh price · stop may be missed",13,warn,true));
                }
                add(body,cell);rule();
            }
        }
        if(count==0)note(body,closed?"No completed trades yet.":"No positions open.");
    }
    void signals(){
        heading("Multify alerts");
        int count=0;
        for(JSONObject e:j.latest("SIGNAL",100)){
            String type=e.optString("type");
            String side=switch(type){
                case "RELEASE"->"BUY";case "BOOK_PROFIT"->"SELL";case "SHORT_OBSERVATION"->"SHORT";
                case "SAFETY_PAUSE"->"Paused";case "UNKNOWN"->"Skipped";default->"";
            };
            if(side.isEmpty())continue;
            count++;
            String symbol=e.optString("symbol");headline(body,symbol.isEmpty()?"Multify":symbol,side,side.equals("BUY")?ink:warn);
            note(body,when(e.optLong("post"))+" IST");
            JSONObject outcome=j.action(e.optString("id"));String state=e.optString("state");
            if(outcome!=null){
                String result=outcome.optString("result",outcome.optString("reason",outcome.optString("op")));
                long decision=outcome.optLong("at");
                if("LIVE".equals(outcome.optString("kind"))){
                    result=collector.real.ledger.getString("outcome."+e.optString("id"),result);
                    decision=collector.real.ledger.getLong("decision."+e.optString("id"),decision);
                }
                add(body,text(result+"  ·  "+Math.max(0,decision-e.optLong("at"))+" ms",14,outcome.has("reason")||result.contains("skipped")?warn:ink,true));
            }else if(!state.equals("Observed"))note(body,state);
            else if(!e.optBoolean("receivedWhileOn")||e.optBoolean("paused"))note(body,"New entries were off");
            else note(body,System.currentTimeMillis()-e.optLong("at")<30000?"Waiting for a price":"No eligible price");
            rule();
        }
        if(count==0)note(body,"New BUY and SELL alerts will appear here.");
    }
    void trades(){
        heading("Closed trades");note(body,"Real · confirmed broker fills");actualPositions(true);
        if(collector.real.closed.isEmpty())note(body,"No confirmed live exits yet.");
        if(!j.engine(true).positions().isEmpty()){heading("Simulation");positions(true);}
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
        if(positive!=null)b.setPositiveButton(positive,null);
        var d=b.create();if(d.getWindow()!=null)d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);d.show();
        if(positive!=null)d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            try{cb.run();d.dismiss();}catch(Exception e){toast("Check your inputs and try again");}
        });
        return d;
    }
    MaterialSwitch toggle(LinearLayout c,String label,boolean checked){
        var sw=new MaterialSwitch(this);
        sw.setText(label);sw.setContentDescription(label);sw.setTextColor(fg);sw.setTextSize(15);
        sw.setMinHeight(dp(52));sw.setSwitchPadding(dp(12));sw.setChecked(checked);add(c,sw);return sw;
    }

    void permission(){startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
    AlertDialog budget(){
        if(collector.real.operating()){toast("Finish live trading before changing the budget");return null;}
        var c=layout(false);
        var base=field(c,"Budget per order (₹)",Double.toString(j.budget()),true);
        note(c,"Each order uses this budget. A delivery BUY and a later SELL short can use up to twice this amount.");
        if(!j.overrides().isEmpty())note(c,j.overrides());
        var s=field(c,"Stock symbol (optional)","",false);
        var custom=field(c,"Amount for this stock (₹)","",true);
        note(c,"Leave the stock amount empty to remove an override.");
        return dialog("Budget",c,"Save",()->{
            try{j.limits(number(base),value(s).toUpperCase(Locale.ROOT),value(custom).isEmpty()?0:number(custom));}
            catch(Exception e){throw new IllegalArgumentException();}
            feedback="Budget saved";draw();
        });
    }
    private void adjustStart(EditText input,int delta){
        try{
            int bps=delta==0?StepStop.ARM:StepStop.parseStart(value(input))+delta;
            input.setText(StepStop.percent(StepStop.validateStart(bps)));
            input.setSelection(input.length());
        }catch(IllegalArgumentException e){input.setError("Use 0.01 to 10.00");}
    }
    AlertDialog actions(){
        var real=collector.real;
        if(real.armed||real.starting){toast("Pause new live entries to edit Trade rules");return null;}
        boolean keep=real.standby.enabled();
        var c=layout(false);var a=j.actions();
        add(c,text("Trailing stop",17,ink,true));
        var start=field(c,"Start trailing at (%)",StepStop.percent(j.trailStartBps()),true);
        start.setSelectAllOnFocus(true);
        var row=layout(true);add(c,row);
        button(row,"−0.10",()->adjustStart(start,-StepStop.STEP));
        button(row,"0.30%",()->adjustStart(start,0));
        button(row,"+0.10",()->adjustStart(start,StepStop.STEP));
        var preview=text("",15,ink,true);add(c,preview);
        Runnable update=()->{
            try{
                int n=StepStop.parseStart(value(start));
                preview.setText("+"+StepStop.percent(n)+"%  →  +"+StepStop.percent(n+StepStop.STEP)+
                    "%  →  +"+StepStop.percent(n+2*StepStop.STEP)+"%");
                preview.setTextColor(ink);
            }catch(IllegalArgumentException invalid){
                preview.setText("Enter 0.01 to 10.00 with up to two decimals.");preview.setTextColor(warn);
            }
        };
        start.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int count,int after){}
            public void onTextChanged(CharSequence s,int st,int before,int count){}
            public void afterTextChanged(android.text.Editable e){update.run();}
        });update.run();
        add(c,text("2% stop from average entry",16,ink,true));
        note(c,"New longs and shorts trail in 0.10% steps. Open positions keep their original settings. A stop can fill beyond its trigger.");
        if(keep)note(c,"Saving keeps 24/7 standby on for the same account and budget.");
        add(c,text("BUY opens delivery only",16,ink,true));
        note(c,"A GTT sell stop protects delivery shares.");
        var post=toggle(c,"Open a short on SELL",a.on(Actions.POST));
        post.setEnabled(!keep&&!real.exposed());
        if(!post.isEnabled())note(c,"The SELL switch stays fixed while standby or trade monitoring is active.");
        note(c,"A bearish equity intraday release or matching Book Profit can open one intraday short. Book Profit on a direct short covers it.");
        note(c,"Each entry uses the full budget, up to 2× per stock. New shorts require a verified day change of +3% or less.");
        var panel=dialog("Trade rules",c,keep?"Save & keep 24/7":"Save",()->{});
        panel.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            int n;
            try{n=StepStop.parseStart(value(start));}
            catch(IllegalArgumentException invalid){start.setError("Enter 0.01 to 10.00 with up to two decimals");start.requestFocus();return;}
            try{real.standby.saveRules(post.isChecked(),n,keep);}
            catch(ReadOnly.Fault failure){toast(failure.label);return;}
            catch(Exception e){toast("Unable to save. Check rules and standby.");return;}
            feedback="Saved · Trail starts at +"+StepStop.percent(n)+"%";
            if(real.operating())toast(feedback);
            panel.dismiss();draw();
        });
        return panel;
    }
    private enum Mode { PAIR, SAVED, DAILY, RECHECK }
    private void savedField(LinearLayout parent,String label){
        headline(parent,label,"••••••  Saved",ink);
    }
    private void forget(){
        var c=layout(false);note(c,"This removes your encrypted Groww login, IP and session from this phone.");
        dialog("Forget Groww login?",c,"Remove",()->{
            if(collector.busy||hasOpen()||collector.real.operating()){toast("Finish existing trades or checks first");return;}
            collector.stop();feedback="Removing saved login…";draw();
            collector.lane.execute(()->runOnUiThread(()->{
                feedback=api.saved()||api.savedIp()||api.valid()?"Check saved login":"Saved login removed";draw();
            }));
        });
    }
    boolean hasOpen(){
        synchronized(j){
            var e=j.engine(true);for(String s:e.symbols())if(e.open(s))return true;
            return false;
        }
    }
    void orderCheck(){
        if(!connected()||collector.busy||collector.real.operating()){
            toast("Connect Groww and finish the current session first");return;
        }
        var box=layout(false);var state=text("Checking stocks from today’s Multify releases…",15,fg,false);add(box,state);
        note(box,"Read only. Personal trades in other stocks are ignored. This check cannot change an order.");
        var panel=dialog("Multify stock check",box,null,null);
        collector.run(()->{
            String message;
            try{
                message=OrderReview.preview(api,j.releasedToday(collector.now()));
            }catch(Exception e){
                message=e instanceof ReadOnly.Fault f?f.label:"Order check incomplete · verify in Groww";
                collector.logs.status("ORDER_CHECK",message);
            }
            String result=message;
            ui.post(()->{if(!isFinishing()&&!isDestroyed()&&panel.isShowing())state.setText(result);});
        });
    }
    AlertDialog login(){
        if(collector.real.armed||collector.real.starting){toast("Pause real entries before changing login");return null;}
        var c=layout(false);boolean saved=api.saved(),address=api.savedIp();
        if(saved||address||api.valid()){
            add(c,text(connected()?"Connected to Groww":api.valid()?"Check your connection":"Sign-in required",17,fg,true));
            if(saved){
                savedField(c,"TOTP token");savedField(c,"TOTP secret");
                note(c,"Daily sign-in after 6:05 am IST · real trading stays off until you enable it");
                long last=api.credentials.getLong("lastVerifiedAt",0);
                if(last>0)note(c,"Last verified "+Rules.day(last)+" · "+when(last));
                if(!collector.daily.message.isEmpty())note(c,collector.daily.message);
            }else if(api.valid())savedField(c,"Daily token");
            if(address)savedField(c,"Static IP");
            note(c,api.ipStatus());
            if(!feedback.isEmpty())note(c,feedback);
            final AlertDialog[] panel={null};
            if(connected()&&!collector.real.operating()&&!collector.following()&&collector.watching==0)
                button(c,"Check price stream",()->{panel[0].dismiss();collector.feed.checkConnection();draw();});
            if(connected()&&!collector.real.operating())button(c,"Check broker orders",()->{panel[0].dismiss();orderCheck();});
            if(api.valid())primary(c,"Check connection",()->{panel[0].dismiss();connect("","","",Mode.RECHECK);});
            else if(saved)primary(c,"Connect with saved login",()->{panel[0].dismiss();connect("","","",Mode.SAVED);});
            else primary(c,"Enter daily token",()->{panel[0].dismiss();entry(true);});
            button(c,saved?"Edit saved details":"Set up TOTP",()->{panel[0].dismiss();entry(false);});
            button(c,"Forget login",()->{panel[0].dismiss();forget();});
            panel[0]=dialog("Groww",c,null,null);return panel[0];
        }
        return entry(false);
    }
    AlertDialog entry(boolean daily){
        LinearLayout c=layout(false);boolean keep=api.saved()&&!daily;
        if(!daily)note(c,"Enter your TOTP details once. Daily sign-in uses the saved details on your registered network. Groww may ask for approval.");
        if(keep)note(c,"Only type the values you want to change. Masked values stay saved.");
        var key=secret(c,daily?"Daily access token":"TOTP token");
        var seed=daily?null:secret(c,"TOTP secret");
        var ip=secret(c,"Registered static IP");
        if(keep){key.setHint("••••••  Saved");seed.setHint("••••••  Saved");}
        if(api.savedIp())ip.setHint("••••••  Saved");
        note(c,"Saved encrypted on this phone. The IP check uses api.ipify.org without sending your Groww credentials.");
        final AlertDialog[] d={null};
        if(!keep)button(c,daily?"Use TOTP instead":"Use a daily token",()->{d[0].dismiss();entry(!daily);});
        d[0]=dialog(daily?"Daily Groww login":"Connect Groww",c,daily?"Connect":"Save & connect",()->{
            String k=value(key),s=daily?"":value(seed),address=value(ip);
            if((!keep&&k.isEmpty())||(!keep&&!daily&&s.isEmpty())||(!api.savedIp()&&address.isEmpty()))
                throw new IllegalArgumentException();
            if(!address.isEmpty()&&!android.util.Patterns.IP_ADDRESS.matcher(address).matches())throw new IllegalArgumentException();
            if(!k.isEmpty())GrowwLogin.key(k);
            if(!s.isEmpty())try{GrowwLogin.otp(s,System.currentTimeMillis()/1000);}catch(Exception e){throw new IllegalArgumentException();}
            if(collector.busy||hasOpen()||collector.real.armed||collector.real.starting){toast("Finish the current connection or open trades first");throw new IllegalArgumentException();}
            key.setText("");ip.setText("");if(!daily)seed.setText("");
            connect(k,s,address,daily?Mode.DAILY:Mode.PAIR);
        });
        return d[0];
    }
    private void connect(String key,String second,String address,Mode mode){
        if(collector.busy){toast("Connecting…");return;}
        if(mode!=Mode.RECHECK&&hasOpen()&&connected()){toast("Keep the current login while trades are open");return;}
        if(mode!=Mode.RECHECK)collector.follow(false);
        feedback="";draw();
        collector.run(()->{
            try{
                if(mode==Mode.PAIR)api.updatePair(key,second,address);
                if(mode==Mode.DAILY)api.useDaily(key,address);
                else if(mode==Mode.RECHECK)api.signIn("","","",false,false,false);
                else api.signIn("","","",true,false,true);
                collector.daily.connectedManually();
                showFeedback((api.saved()?"Login saved":"Daily token saved")+" · Groww connected");
                collector.resume();if(collector.real.exposed())collector.real.recover();
            }catch(Exception e){
                String detail=e instanceof ReadOnly.Fault f?f.label:"Check the network and Groww login";
                showFeedback((api.saved()?"Login saved · ":"")+detail);
                throw e;
            }finally{
                if(api.saved())collector.daily.schedule();
            }
        });
    }
    private void showFeedback(String value){
        ui.post(()->{if(!isDestroyed()&&!isFinishing()){feedback=value;draw();}});
    }
}
