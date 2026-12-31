package com.multify.intraday;

import android.content.Context;
import androidx.work.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Authentication only. Standby independently checks consent and the verified account. */
final class DailySession {
    static final String TAG="multify-daily-login";
    static final String NEEDS_APPROVAL="Groww sign-in needs attention. Check approval, then connect with your saved login.";
    static final String CONNECTION="Daily login waiting for the registered network. Open Groww setup to reconnect.";
    static final String REVIEW="Check open orders in Groww before reconnecting.";
    enum Outcome {IDLE, CONNECTED, RETRY, ATTENTION}
    private final Collector c;
    private final ReadOnly api;
    private final Context app;
    private final AtomicBoolean queued=new AtomicBoolean();
    private volatile long scheduled;
    volatile String message="";
    DailySession(Collector collector,Context ctx){
        c=collector;api=c.api;app=ctx.getApplicationContext();
    }
    static long next(long now){
        var time=Rules.time(now);
        var due=time.toLocalDate().atTime(6,5).atZone(Rules.IST);
        return (due.isAfter(time)?due:due.plusDays(1)).toInstant().toEpochMilli();
    }
    static OneTimeWorkRequest request(long now,long target){
        return new OneTimeWorkRequest.Builder(SessionWorker.class)
            .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(new Data.Builder().putLong("due",target).build())
            .setInitialDelay(Math.max(0,target-now),TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,10,TimeUnit.MINUTES)
            .addTag(TAG).build();
    }
    /** A dated name keeps one scheduled run per morning. No credential goes to WorkManager. */
    synchronized boolean schedule(){
        if(!api.saved()||c.signingOut)return true;
        long now=c.now(),due=next(now);
        if(scheduled==due)return true;
        try{
            WorkManager.getInstance(app).enqueueUniqueWork(TAG+"-"+Rules.day(due),ExistingWorkPolicy.KEEP,request(now,due))
                .getResult().get(6,TimeUnit.SECONDS);
            scheduled=due;return true;
        }catch(Exception e){
            c.logs.status("LOGIN","Daily schedule unavailable");
            message="Open the app to refresh Groww. Background scheduling unavailable.";
            c.db.revision++;return false;
        }
    }
    synchronized void remove(){
        scheduled=0;message="";c.notice.login("");
        try{WorkManager.getInstance(app).cancelAllWorkByTag(TAG);}catch(RuntimeException ignored){}
    }
    void opened(){
        if(!api.saved()||c.signingOut||!queued.compareAndSet(false,true))return;
        try{
            c.account.execute(()->{
                try{refresh(false);schedule();}
                finally{queued.set(false);}
            });
        }catch(RejectedExecutionException e){queued.set(false);}
    }
    private boolean connected(){
        return api.valid()&&api.sameNetwork()&&api.profile.equals("NSE cash enabled")&&!api.accountKey.isEmpty();
    }
    void connectedManually(){
        if(api.saved())recordSuccess();
    }
    private void recordSuccess(){
        long now=c.now();
        api.credentials.edit().putLong("lastVerifiedAt",now).remove("holdUntil").remove("lastFailure").apply();
        message="";c.notice.login("");c.db.revision++;
    }
    private void issue(String text,long until){
        api.credentials.edit().putLong("holdUntil",until).putString("lastFailure",text).apply();
        message=text;c.logs.status("LOGIN",text);c.notice.login(text);c.db.revision++;
    }
    Outcome refresh(boolean scheduledRun){
        long now=c.now();
        synchronized(c){
            if(!api.saved()||c.signingOut||connected())return Outcome.IDLE;
            if(c.busy)return Outcome.RETRY;
            if(!c.real.safeToConnect()){
                if(c.real.exposed()&&scheduledRun){message=REVIEW;c.notice.login(REVIEW);c.db.revision++;}
                return Outcome.IDLE;
            }
            if(api.credentials.getLong("holdUntil",0)>now){
                message=api.credentials.getString("lastFailure",NEEDS_APPROVAL);
                c.db.revision++;
                return CONNECTION.equals(message)?Outcome.RETRY:Outcome.ATTENTION;
            }
            c.busy=true;c.db.revision++;
        }
        try{
            // A restarted Android process can reuse today's access token after checking
            // the registered address and account. A fresh code is needed only on expiry.
            if(api.valid()){
                try{api.signIn("","","",false,false,false);}
                catch(ReadOnly.Fault ex){
                    if(!ex.label.startsWith("401")||api.valid())throw ex;
                }
            }
            if(!api.valid()){
                if(!api.saved()||c.signingOut||!c.real.safeToConnect())return Outcome.IDLE;
                if(!c.db.prefs.edit().putBoolean("pause",true).commit())throw new ReadOnly.Fault("Local storage");
                api.signIn("","","",true,false,true);
            }
            if(!connected()){api.clear();throw new ReadOnly.Fault("Account identity unavailable");}
            recordSuccess();c.logs.status("LOGIN","Saved login verified");
            return Outcome.CONNECTED;
        }catch(Exception e){
            String label=e instanceof ReadOnly.Fault f?f.label:"";
            boolean transientError=e instanceof java.io.IOException||label.contains("network")||label.contains("Network")||
                label.contains("IP mismatch")||label.contains("Transport")||label.contains("Cooling")||
                label.startsWith("429")||label.startsWith("HTTP 5")||label.startsWith("Wait for a new code");
            issue(transientError?CONNECTION:NEEDS_APPROVAL,transientError?now+60000:Rules.expiry(now));
            return transientError?Outcome.RETRY:Outcome.ATTENTION;
        }finally{
            synchronized(c){c.busy=false;c.db.revision++;}
        }
    }
}
