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
            c.real.pause("Multify alerts disconnected");
            c.notice.warn("New orders off. Check notification access and broker stops.");
        }
        if(c.following())c.notice.warn("Multify notifications disconnected. Check access.");
        c.desk.cancel("Listener disconnected");super.onListenerDisconnected();
        long t=android.os.SystemClock.elapsedRealtime();
        if(t-lastRebind>=30000){lastRebind=t;try{requestRebind(new ComponentName(this,SignalListener.class));}
            catch(Exception ignored){Journal.get(this).note("","Re-enable notification access");}}
    }
    @Override public void onDestroy(){connected=false;
        if(Collector.get(this).real.armed)Collector.get(this).real.pause("Notification access interrupted");
        Collector.get(this).desk.cancel("Listener stopped");super.onDestroy();}
    @Override public void onNotificationPosted(StatusBarNotification n){capture(n,true);}
    private void capture(StatusBarNotification n,boolean fresh){
        if(n==null||!SignalParser.SOURCE.equals(n.getPackageName())||n.getNotification()==null)return;
        if((n.getNotification().flags&Notification.FLAG_GROUP_SUMMARY)!=0)return;
        long now=System.currentTimeMillis(),post=n.getPostTime();
        Bundle x=n.getNotification().extras;if(x==null)return;
        String raw=value(x,Notification.EXTRA_TITLE)+"\n"+value(x,Notification.EXTRA_TEXT);
        String big=value(x,Notification.EXTRA_BIG_TEXT);
        if(!big.isEmpty()&&!raw.endsWith(big))raw+="\n"+big;
        final String msg=raw.substring(0,Math.min(12000,raw.length())).trim(),key=n.getKey();
        var context=getApplicationContext();
        ingest.execute(()->{
            Journal j=Journal.get(context);
            try{synchronized(j){var row=j.capture(SignalParser.SOURCE,key,msg,post,now,fresh);if(row!=null)Collector.get(context).onSignal(row,fresh);}}
            catch(Exception ignored){j.note("","Capture failed. Check storage and listener access.");
                Collector.get(context).notice.warn("Alert capture failed. Check storage and notification access.");}
        });
    }
    private static String value(Bundle b,String key){CharSequence v=b.getCharSequence(key);return v==null?"":v.toString();}
}
