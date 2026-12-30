package com.multify.intraday;
import android.app.Notification;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
public final class SignalListener extends NotificationListenerService {
    static final String STORE = "intraday_shadow";
    static final String SOURCE = "source_package";
    static final String EVENTS = "captured_events";
    static final Object LOCK = new Object();
    @Override public void onListenerConnected() {
        super.onListenerConnected();
        getSharedPreferences(STORE, MODE_PRIVATE).edit().putBoolean("listener_connected",true).apply();
    }
    @Override public void onListenerDisconnected() {
        getSharedPreferences(STORE, MODE_PRIVATE).edit().putBoolean("listener_connected",false).apply();
        super.onListenerDisconnected();
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if(sbn==null||sbn.getNotification()==null)return;
        SharedPreferences p=getSharedPreferences(STORE,MODE_PRIVATE);
        String allowed=p.getString(SOURCE,"");
        if(allowed.trim().isEmpty()||!allowed.equals(sbn.getPackageName())||getPackageName().equals(allowed))return;
        Bundle e=sbn.getNotification().extras;
        if(e==null)return;
        String raw=value(e,Notification.EXTRA_TITLE)+"\n"+value(e,Notification.EXTRA_TEXT)+"\n"+value(e,Notification.EXTRA_BIG_TEXT);
        SignalParser.Event parsed=SignalParser.parse(raw);
        try {
            String fingerprint=hex(MessageDigest.getInstance("SHA-256").digest((sbn.getPackageName()+"\n"+sbn.getPostTime()+"\n"+raw).getBytes(StandardCharsets.UTF_8)));
            JSONObject event=new JSONObject().put("id",fingerprint).put("posted",sbn.getPostTime()).put("received",System.currentTimeMillis()).put("source",allowed).put("raw",raw).put("type",parsed.type().name()).put("symbol",parsed.symbol()==null?"":parsed.symbol());
            synchronized(LOCK){JSONArray all=new JSONArray(p.getString(EVENTS,"[]"));for(int i=0;i<all.length();i++)if(fingerprint.equals(all.getJSONObject(i).optString("id")))return;
                all.put(event); p.edit().putString(EVENTS,all.toString()).commit(); }
        }catch(Exception ex){p.edit().putString("capture_error",ex.getClass().getSimpleName()).apply();}
    }
    private static String value(Bundle b,String k){CharSequence v=b.getCharSequence(k);return v==null?"":v.toString();}
    private static String hex(byte[] bytes){StringBuilder b=new StringBuilder();for(byte v:bytes)b.append(String.format(java.util.Locale.ROOT,"%02x",v&255));return b.toString();}
}
