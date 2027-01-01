package com.multify.intraday;
import android.app.Notification;
import android.content.ComponentName;
import android.os.Bundle;
import android.service.notification.*;
import java.util.concurrent.*;

public final class SignalListener extends NotificationListenerService {
    static volatile boolean connected;
    static final ExecutorService ingest=Executors.newSingleThreadExecutor();
    static long lastRebind=-60000;
    @Override public void onListenerConnected(){
        super.onListenerConnected();connected=true;
        Collector.get(this).resume();Collector.get(this).logs.status("LISTENER","CONNECTED");
        Collector.get(this).daily.opened();
        var desk=Collector.get(this).real;
        if(desk.exposed()&&!desk.armed&&!desk.starting)desk.recover();
        try{StatusBarNotification[] all=getActiveNotifications();if(all!=null)for(var n:all)capture(n,false);}
        catch(Exception ignored){Journal.get(this).note("","Active notification recovery unavailable");}
    }
    @Override public void onListenerDisconnected(){
        connected=false;
        var c=Collector.get(this);c.logs.status("LISTENER","DISCONNECTED");
        if(c.real.armed){
            c.real.interruption("Multify alerts disconnected");
            c.notice.warn("New orders off. Check notification access and broker stops.");
        }
        if(c.following())c.notice.warn("Multify notifications disconnected. Check access.");
        c.desk.cancel("Listener disconnected");super.onListenerDisconnected();
        long t=android.os.SystemClock.elapsedRealtime();
        if(t-lastRebind>=30000){lastRebind=t;try{requestRebind(new ComponentName(this,SignalListener.class));}
            catch(Exception ignored){Journal.get(this).note("","Re-enable notification access");}}
    }
    @Override public void onDestroy(){connected=false;
        if(Collector.get(this).real.armed)Collector.get(this).real.interruption("Notification access interrupted");
        Collector.get(this).desk.cancel("Listener stopped");super.onDestroy();}
    @Override public void onNotificationPosted(StatusBarNotification n){capture(n,true);}
    private void capture(StatusBarNotification n,boolean fresh){
        if(n==null||!SignalParser.SOURCE.equals(n.getPackageName())||n.getNotification()==null)return;
        if((n.getNotification().flags&Notification.FLAG_GROUP_SUMMARY)!=0)return;
        long now=System.currentTimeMillis(),post=n.getPostTime();
        Bundle x=n.getNotification().extras;if(x==null)return;
        final String msg=combine(value(x,Notification.EXTRA_TITLE),value(x,Notification.EXTRA_TEXT),
            value(x,Notification.EXTRA_BIG_TEXT)),key=n.getKey();
        var context=getApplicationContext();
        ingest.execute(()->{
            Journal j=Journal.get(context);
            try{synchronized(j){var row=j.capture(SignalParser.SOURCE,key,msg,post,now,fresh);if(row!=null)Collector.get(context).onSignal(row,fresh);}}
            catch(Exception ignored){j.note("","Capture failed. Check storage and listener access.");
                Collector.get(context).notice.warn("Alert capture failed. Check storage and notification access.");}
        });
    }
    static String combine(String heading,String body,String expanded){
        String title=heading.trim(),shortText=body.trim(),big=expanded.trim();
        if(title.length()+shortText.length()+big.length()>24000)return "Oversize notification";
        String full=(title+"\n"+shortText).trim();
        if(!big.isEmpty()&&!full.endsWith(big)){
            String clipped=shortText.replaceFirst("(?:…|\\.{3})$","").trim();
            if(big.startsWith(clipped))full=(title+"\n"+big).trim();
            else if(big.startsWith(title)&&!title.isEmpty()&&big.substring(title.length()).trim().startsWith(clipped))full=big;
            else return "Inconsistent notification versions";
        }
        return full.length()<=12000?full:"Oversize notification";
    }
    private static String value(Bundle b,String key){CharSequence v=b.getCharSequence(key);return v==null?"":v.toString();}
}
