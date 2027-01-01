package com.multify.intraday;

import android.content.Context;
import androidx.work.*;
import java.util.concurrent.*;
import static com.multify.intraday.MarketStudy.*;

/** Dated recovery jobs for the phone's own local study. They carry only an IST date and due time. */
public final class ReviewWorker extends Worker {
    static final String TAG="multify-close-review";
    public ReviewWorker(Context c,WorkerParameters p){super(c,p);}
    static OneTimeWorkRequest request(String day,long due,long now){
        return new OneTimeWorkRequest.Builder(ReviewWorker.class)
            .setInputData(new Data.Builder().putString("day",day).putLong("due",due).build())
            .setInitialDelay(Math.max(0,due-now),TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,10,TimeUnit.MINUTES).addTag(TAG).build();
    }
    static void schedule(Context ctx,String day,long now){
        if(!Rules.start(stamp(day,0)))return;
        dates(ctx).edit().putBoolean(day,true).apply();
        var work=WorkManager.getInstance(ctx);
        for(int minute:new int[]{LENGTH+2,LENGTH+90}){
            long due=stamp(day,minute);
            if(now>due&&minute==LENGTH+2)continue;
            work.enqueueUniqueWork(TAG+"-"+day+"-"+minute,ExistingWorkPolicy.KEEP,request(day,due,now));
        }
    }
    static android.content.SharedPreferences dates(Context ctx){
        return ctx.getSharedPreferences("pendingClose37",0);
    }
    static void catchUp(Context ctx,long now){
        if(LiveFlow.inSession(now))return;
        String today=Rules.day(now);
        for(String date:dates(ctx).getAll().keySet()){
            if(date.compareTo(today)>=0)continue;
            WorkManager.getInstance(ctx).enqueueUniqueWork(TAG+"-catchup-"+date,ExistingWorkPolicy.KEEP,request(date,now,now));
        }
    }
    private Result pending(){return getRunAttemptCount()<6?Result.retry():Result.failure();}
    public Result doWork(){
        String day=getInputData().getString("day");
        if(day==null||isStopped())return Result.success();
        try{
            var c=Collector.get(getApplicationContext());long now=c.now();
            if(now<getInputData().getLong("due",0))return Result.retry();
            if(!Rules.start(stamp(day,0)))return Result.success();
            boolean same=day.equals(Rules.day(now));
            if(!same&&!dates(getApplicationContext()).contains(day)&&!c.logs.store.report(day).isEmpty())return Result.success();
            if(LiveFlow.inSession(now)||c.real.priority()||c.logs.exporting.get()||c.busy)
                return pending();
            // The existing login controller alone can reconnect. No permission to start trading.
            if(same&&c.api.saved()&&!c.signingOut&&!c.logs.source.ready())c.daily.refresh(false);
            if(isStopped())return Result.success();
            boolean retry=c.logs.afterClose(day).get(200,TimeUnit.SECONDS);
            if(c.logs.store.report(day).isEmpty())return pending();
            if(retry&&same&&getRunAttemptCount()<3)return Result.retry();
            return Result.success();
        }catch(Exception e){return getRunAttemptCount()<3?Result.retry():Result.failure();}
    }
}
