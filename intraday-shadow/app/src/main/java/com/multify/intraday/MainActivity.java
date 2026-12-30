package com.multify.intraday;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.TimeZone;

/** Offline Android research shell. No Internet permission, no Groww credentials, no orders. */
public final class MainActivity extends Activity {
    private static final int BG=0xff101418, CARD=0xff1a222b, FG=0xfff1f5f9, MUTED=0xff94a3b8, ACCENT=0xff5eead4;
    private SharedPreferences prefs;
    private ShadowEngine engine;
    private LinearLayout root, body;
    private String tab="Live";
    private long clock=1;
    private String replayError="";
    private int dp(float v){return (int)(getResources().getDisplayMetrics().density*v+.5f);}
    @Override public void onCreate(Bundle state){super.onCreate(state);prefs=getSharedPreferences(SignalListener.STORE,MODE_PRIVATE);restore();render();}
    @Override public void onResume(){super.onResume();if(root!=null)render();}
    private double budget(){try{return Math.max(1,Double.parseDouble(prefs.getString("budget","20000")));}catch(Exception e){return 20000;}}
    private double leverage(){try{return Math.max(1,Math.min(5,Double.parseDouble(prefs.getString("leverage","1"))));}catch(Exception e){return 1;}}
    private void restore(){engine=new ShadowEngine();clock=1;replayError="";try{JSONArray a=new JSONArray(prefs.getString("replay","[]"));for(int i=0;i<a.length();i++)apply(a.getJSONObject(i));}catch(Exception ex){replayError="Replay failed; retained ledger requires review. New replay blocked.";}}
    private boolean apply(JSONObject j)throws Exception{long t=j.getLong("at");clock=Math.max(clock,t);String s=j.getString("symbol");ShadowEngine.Quote q=new ShadowEngine.Quote(t,j.getDouble("bid"),j.getDouble("ask"));return switch(j.getString("kind")){
        case "RELEASE" -> engine.release(j.getString("id"),s,q,j.getDouble("budget"),j.getDouble("leverage"));
        case "BOOK" -> engine.book(j.getString("id"),s,q,j.getDouble("budget"),j.getDouble("leverage"));
        case "TICK" -> {engine.tick(s,q);yield true;}
        case "END" -> {engine.end(s,q);yield true;}
        default -> throw new IllegalArgumentException("Unknown replay event");};}
    private TextView text(String s,int size,int color,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextColor(color);v.setTextSize(size);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
    private LinearLayout col(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private void add(LinearLayout layout,View v){layout.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void pad(LinearLayout layout){layout.setPadding(dp(13),dp(13),dp(13),dp(13));}
    private LinearLayout card(String title){LinearLayout c=col();pad(c);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(CARD);bg.setCornerRadius(dp(12));c.setBackground(bg);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(9),0,dp(3));body.addView(c,p);if(!title.isEmpty())add(c,text(title,15,FG,true));return c;}
    private void btn(LinearLayout layout,String label,Runnable click){Button b=new Button(this);b.setAllCaps(false);b.setText(label);b.setTextColor(FG);b.setOnClickListener(v->click.run());layout.addView(b,new LinearLayout.LayoutParams(0,-2,1));}
    private void render(){root=col();root.setBackgroundColor(BG);root.setPadding(dp(12),dp(12),dp(12),dp(7));setContentView(root);
        if(android.os.Build.VERSION.SDK_INT>=35){root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());v.setPadding(dp(12)+bars.left,dp(12)+bars.top,dp(12)+bars.right,dp(7)+bars.bottom);return insets;});root.requestApplyInsets();}
        LinearLayout header=row();LinearLayout title=col();add(title,text("Multify Intraday",22,FG,true));add(title,text("OFFLINE SHADOW • no real orders",12,ACCENT,true));header.addView(title,new LinearLayout.LayoutParams(0,-2,2));btn(header,"Budget",this::budgetDialog);btn(header,"Settings",this::settingsDialog);add(root,header);
        ScrollView scroll=new ScrollView(this);body=col();scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(!replayError.isEmpty())add(card("Recovery required"),text(replayError,14,0xfff87171,false));
        switch(tab){case "Signals"->signals();case "Trades"->trades();case "Analytics"->analytics();default->live();}
        LinearLayout nav=row();for(String t:new String[]{"Live","Signals","Trades","Analytics"})btn(nav,t,()->{tab=t;render();});add(root,nav);
    }
    private String money(double n){return String.format(Locale.ROOT,"₹%,.2f",n);}
    private void live(){double longP=0,shortP=0,bookP=0;int open=0;for(var p:engine.positions()){if(!p.closed()){open++;continue;}if(p.leg==ShadowEngine.Leg.RELEASE_LONG)longP+=p.gross();else if(p.leg==ShadowEngine.Leg.RELEASE_SHORT)shortP+=p.gross();else bookP+=p.gross();}
        LinearLayout c=card("Independent simulated gross outcomes");add(c,text("LONG "+money(longP),22,FG,true));add(c,text("Initial SHORT "+money(shortP)+"\nBook Profit SHORT "+money(bookP),14,MUTED,false));add(c,text("Budget "+money(budget())+" • illustrative "+leverage()+"×",13,MUTED,false));
        c=card("Active virtual positions • "+open);if(open==0)add(c,text("Waiting for a manual replay event",14,MUTED,false));for(var p:engine.positions())if(!p.closed())position(c,p);
        c=card("Replay controls");add(c,text("Enter bid/ask quotes manually. No live market feed. Each virtual leg is an independent counterfactual, not a simultaneous real exposure.",13,MUTED,false));LinearLayout r=row();btn(r,"BUY alert",()->replayDialog("RELEASE",null,null));btn(r,"Book Profit",()->replayDialog("BOOK",null,null));add(c,r);r=row();btn(r,"Next quote",()->replayDialog("TICK",null,null));btn(r,"Session end",()->replayDialog("END",null,null));add(c,r);
        c=card("Strategy");add(c,text("0.50% arm • 0.11% trail • 1.00% hard stop\nSeparate release LONG, release SHORT, and post-exit SHORT studies",14,MUTED,false));
        c=card("Broker integration not connected");add(c,text("This prototype cannot authenticate Groww, access margin, stream quotes or send orders. It does not collect credentials.",14,MUTED,false));
    }
    private void position(LinearLayout c,ShadowEngine.Position p){add(c,text(p.symbol+"  "+p.leg+"  "+p.qty+" shares",14,FG,true));add(c,text("Entry "+money(p.entry)+"  •  "+(p.closed()?"Exit "+money(p.exitPrice())+"  "+p.reason()+"  "+money(p.gross()):"Stop "+money(p.stop())+"  "+(p.armed()?"TRAILING":"HARD STOP")),13,MUTED,false));}
    private void signals(){LinearLayout c=card("Notification capture");add(c,text("Only the explicitly allowed source package is stored. To capture, grant notification access in Settings. Signals do not execute or open virtual legs without a replay quote.",13,MUTED,false));try{JSONArray a=new JSONArray(prefs.getString(SignalListener.EVENTS,"[]"));if(a.length()==0)add(c,text("No captured notifications",14,MUTED,false));for(int i=a.length()-1;i>=0;i--){JSONObject j=a.getJSONObject(i);String type=j.optString("type"),s=j.optString("symbol"),id=j.optString("id");LinearLayout e=card(type+"  "+s);add(e,text(ist(j.optLong("received"))+" IST\n"+j.optString("raw"),13,MUTED,false));if(!s.isEmpty()&&(type.equals("RELEASE")||type.equals("BOOK_PROFIT"))){LinearLayout r=row();btn(r,"Replay with quote",()->replayDialog(type.equals("RELEASE")?"RELEASE":"BOOK",s,id));add(e,r);}}}catch(Exception ex){add(c,text("Cannot read capture ledger",14,0xfff87171,false));}}
    private static String ist(long ms){SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS",Locale.ROOT);f.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));return f.format(new Date(ms));}
    private void trades(){LinearLayout c=card("Closed virtual legs");int n=0;for(var p:engine.positions())if(p.closed()){position(c,p);n++;}if(n==0)add(c,text("No closed replay legs",14,MUTED,false));}
    private void analytics(){for(var leg:ShadowEngine.Leg.values()){LinearLayout c=card(leg.name());int closed=0,wins=0;double sum=0;for(var p:engine.positions())if(p.leg==leg&&p.closed()){closed++;if(p.gross()>0)wins++;sum+=p.gross();}add(c,text("Closed "+closed+" • positive gross "+wins+" • gross "+money(sum),14,MUTED,false));}add(card("Limitations"),text("Manual replay only. No charges or depth-based slippage model. Do not combine independent counterfactual legs as realizable portfolio profit.",14,MUTED,false));}
    private EditText field(LinearLayout c,String label,String initial,boolean numeric){add(c,text(label,13,MUTED,false));EditText e=new EditText(this);e.setTextColor(FG);e.setText(initial);e.setSingleLine(true);if(numeric)e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);add(c,e);return e;}
    private LinearLayout dialogBody(){LinearLayout c=col();pad(c);return c;}
    private void budgetDialog(){LinearLayout c=dialogBody();EditText b=field(c,"Per-stock virtual capital (₹)",Double.toString(budget()),true),l=field(c,"Illustrative leverage (1–5, not broker-verified)",Double.toString(leverage()),true);new AlertDialog.Builder(this).setTitle("Budget").setView(c).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{try{double x=Double.parseDouble(b.getText().toString()),y=Double.parseDouble(l.getText().toString());if(!Double.isFinite(x)||x<=0||!Double.isFinite(y)||y<1||y>5)throw new IllegalArgumentException();prefs.edit().putString("budget",Double.toString(x)).putString("leverage",Double.toString(y)).apply();render();}catch(Exception e){toast("Invalid budget or leverage");}}).show();}
    private void settingsDialog(){LinearLayout c=dialogBody();EditText p=field(c,"Allowed Multify source package (exact Android package name)",prefs.getString(SignalListener.SOURCE,""),false);add(c,text("Groww token/TOTP and static IP: not implemented in this offline prototype. No credentials are requested or stored.",14,MUTED,false));LinearLayout r=row();btn(r,"Notification access",()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));add(c,r);new AlertDialog.Builder(this).setTitle("Settings").setView(c).setPositiveButton("Save",(d,w)->{String x=p.getText().toString().trim();if(x.isEmpty()||x.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")){prefs.edit().putString(SignalListener.SOURCE,x).apply();render();}else toast("Invalid package name");}).setNegativeButton("Cancel",null).show();}
    private void replayDialog(String kind,String symbol,String id){if(!replayError.isEmpty()){toast(replayError);return;}LinearLayout c=dialogBody();EditText s=field(c,"NSE symbol",symbol==null?"":symbol,false),b=field(c,"Bid (₹)","",true),a=field(c,"Ask (₹)","",true);add(c,text("Manual quote, independent replay only",13,MUTED,false));new AlertDialog.Builder(this).setTitle(kind).setView(c).setNegativeButton("Cancel",null).setPositiveButton("Replay",(d,w)->{try{long t=clock+1;String key=id==null?"manual-"+t:id;JSONObject j=new JSONObject().put("kind",kind).put("id",key).put("symbol",s.getText().toString().trim().toUpperCase(Locale.ROOT)).put("at",t).put("bid",Double.parseDouble(b.getText().toString())).put("ask",Double.parseDouble(a.getText().toString())).put("budget",budget()).put("leverage",leverage());if(!j.getString("symbol").matches("[A-Z0-9&._-]+"))throw new IllegalArgumentException("Invalid symbol");if(!apply(j)){toast("Duplicate, missing campaign or conflicting event");return;}JSONArray ledger=new JSONArray(prefs.getString("replay","[]"));ledger.put(j);if(!prefs.edit().putString("replay",ledger.toString()).commit())throw new IllegalStateException("Storage failed");tab="Live";render();}catch(Exception ex){restore();toast("Replay rejected: "+ex.getMessage());}}).show();}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
