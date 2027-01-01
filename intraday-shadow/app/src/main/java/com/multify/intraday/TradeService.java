package com.multify.intraday;

import android.app.*;
import android.content.*;
import android.os.*;

/** Started only by the user's live session or to supervise an already-owned position. */
public final class TradeService extends Service {
    static volatile boolean active;
    static final String CHANNEL="groww-live-account-v3";
    private PowerManager.WakeLock lock;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private void supervise(){
        if(!active)return;
        var c=Collector.get(this);
        long now=c.now();boolean market=LiveFlow.inSession(now);
        if(lock!=null){
            if((market||Standby.preOpen(now))&&!lock.isHeld())lock.acquire(8*60*60*1000L);
            if(!market&&!Standby.preOpen(now)&&lock.isHeld())lock.release();
        }
        // A protected holding can need supervision even with permission for new entries switched off.
        if(market&&c.real.exposed()&&!c.real.armed&&!c.real.starting&&!c.real.standby.enabled()&&
            c.real.open.stream().anyMatch(x->"CNC".equals(x.optString("product"))&&!Rules.day(now).equals(x.optString("day")))){
            if(c.api.sameNetwork())c.real.recover();else c.daily.opened();
        }
        timer.postDelayed(this::supervise,20000);
    }
    public IBinder onBind(Intent intent){return null;}
    public void onCreate(){
        super.onCreate();
        var manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Real-money session",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,32,new Intent(this,MainActivity.class),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        var note=new Notification.Builder(this,CHANNEL).setContentTitle("Multify 3.9.0 · Groww live monitor")
            .setContentText("Open to check orders, pause entries or exit trades").setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setSmallIcon(R.drawable.live).setOngoing(true).build();
        startForeground(301,note);active=true;
        var pm=getSystemService(PowerManager.class);
        if(pm!=null)lock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Multify:TradeSession");
        supervise();
    }
    public int onStartCommand(Intent intent,int flags,int id){
        var desk=Collector.get(this).real;
        desk.standby.resume();
        if(intent==null){
            if(!desk.exposed()&&!desk.standby.enabled()){stopSelf();return START_NOT_STICKY;}
            desk.recover();
        }
        return START_STICKY;
    }
    public void onDestroy(){
        active=false;timer.removeCallbacksAndMessages(null);if(lock!=null&&lock.isHeld())lock.release();
        var c=Collector.get(this);
        if(c.real.armed||c.real.starting||!c.real.safeToConnect()){
            c.real.interruption("Real trading service stopped");
            if(c.real.exposed())c.notice.warn("Monitor stopped · check orders in Groww immediately");
        }
        super.onDestroy();
    }
}
