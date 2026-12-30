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
        Collector.get(this).resume();
        try{StatusBarNotification[] all=getActiveNotifications();if(all!=null)for(var n:all)onNotificationPosted(n);}
        catch(Exception ignored){Journal.get(this).note("","Active notification recovery unavailable");}
    }
    @Override public void onListenerDisconnected(){
        connected=false;super.onListenerDisconnected();
        long t=android.os.SystemClock.elapsedRealtime();
        if(t-lastRebind>=30000){lastRebind=t;try{requestRebind(new ComponentName(this,SignalListener.class));}
            catch(Exception ignored){Journal.get(this).note("","Re-enable notification access");}}
    }
    @Override public void onDestroy(){connected=false;super.onDestroy();}
    @Override public void onNotificationPosted(StatusBarNotification n){
        if(n==null||!SignalParser.SOURCE.equals(n.getPackageName())||n.getNotification()==null)return;
        long now=System.currentTimeMillis(),post=n.getPostTime();
        Bundle x=n.getNotification().extras;if(x==null)return;
        String raw=value(x,Notification.EXTRA_TITLE)+"\n"+value(x,Notification.EXTRA_TEXT);
        String big=value(x,Notification.EXTRA_BIG_TEXT);
        if(!big.isEmpty()&&!raw.endsWith(big))raw+="\n"+big;
        final String msg=raw.substring(0,Math.min(12000,raw.length())).trim(),key=n.getKey();
        var context=getApplicationContext();
        ingest.execute(()->{
            Journal j=Journal.get(context);
            try{synchronized(j){var row=j.capture(SignalParser.SOURCE,key,msg,post,now);if(row!=null)Collector.get(context).onSignal(row);}}
            catch(Exception ignored){j.note("","Capture failed. Check storage and listener access.");}
        });
    }
    private static String value(Bundle b,String key){CharSequence v=b.getCharSequence(key);return v==null?"":v.toString();}
}
