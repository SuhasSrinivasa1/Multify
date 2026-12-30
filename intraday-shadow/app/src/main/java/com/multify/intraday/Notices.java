package com.multify.intraday;

import android.app.*;
import android.content.*;

/** No credentials, raw signal payloads, prices or order identifiers on the lock screen. */
final class Notices {
    static final String CHANNEL="multify31.failures";
    private final Context context;
    volatile String message="";
    MarketLogs logs;
    private long last;
    Notices(Context ctx){context=ctx.getApplicationContext();}
    synchronized void warn(String label){
        long now=android.os.SystemClock.elapsedRealtime();
        if(message.equals(label)&&now-last<60000)return;
        last=now;message=label;
        if(logs!=null)logs.status("WARNING",label);
        try{
            var manager=context.getSystemService(NotificationManager.class);
            if(manager==null||!manager.areNotificationsEnabled())return;
            var channel=new NotificationChannel(CHANNEL,"Trade warnings",NotificationManager.IMPORTANCE_HIGH);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);manager.createNotificationChannel(channel);
            var launch=PendingIntent.getActivity(context,41,new Intent(context,MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            var n=new Notification.Builder(context,CHANNEL).setSmallIcon(R.drawable.signals)
                .setContentTitle("Multify 3.1 · Check alerts").setContentText(label)
                .setStyle(new Notification.BigTextStyle().bigText(label)).setAutoCancel(true)
                .setContentIntent(launch).setVisibility(Notification.VISIBILITY_PRIVATE).build();
            manager.notify(24,n);
        }catch(RuntimeException ignored){/* The same message is always available in the app. */}
    }
}
