package com.multify.intraday;

import android.content.Context;
import androidx.work.*;

/** One authenticated account check per morning, independent of order permission. */
public final class SessionWorker extends Worker {
    public SessionWorker(Context context,WorkerParameters params){super(context,params);}
    public Result doWork(){
        Collector c=Collector.get(getApplicationContext());
        if(isStopped()||!c.api.saved()||c.signingOut)return Result.success();
        if(c.now()<getInputData().getLong("due",0))return Result.retry();
        boolean planned=c.daily.schedule();
        if(isStopped())return Result.success();
        var result=c.daily.refresh(true);
        if(!planned||result==DailySession.Outcome.RETRY&&getRunAttemptCount()<4)return Result.retry();
        return Result.success();
    }
}
