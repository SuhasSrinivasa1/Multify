package com.multify.traderpro.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.multify.traderpro.data.repository.DailyTopFiveRepository
import com.multify.traderpro.engine.DailyTopFivePolicy
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltWorker
class DailyTopFiveWorker @AssistedInject constructor(
    @Assisted context:Context,@Assisted params:WorkerParameters,
    private val research:DailyTopFiveRepository
):CoroutineWorker(context,params){
    override suspend fun doWork():Result=withContext(Dispatchers.IO){
        try{
            research.backgroundCycle()
            Result.success()
        }catch(e:CancellationException){throw e}
        catch(e:Exception){Result.success()}
        finally{if(inputData.getBoolean("morning",false))DailyTopFiveScheduler.nextMorning(applicationContext,true)}
    }
}
object DailyTopFiveScheduler{
    fun schedule(context:Context){
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("daily-top-five-capture-v1",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DailyTopFiveWorker>(15,TimeUnit.MINUTES).build())
        nextMorning(context,false)
    }
    fun nextMorning(context:Context,afterRun:Boolean){
        val now=ZonedDateTime.now(DailyTopFivePolicy.india)
        var date=now.toLocalDate()
        var target=date.atTime(9,0).atZone(now.zone)
        if(afterRun||now.toLocalTime()>=java.time.LocalTime.of(9,15)){
            date=date.plusDays(1);target=date.atTime(9,0).atZone(now.zone)
        }
        while(!DailyTopFivePolicy.morning(target)){
            date=date.plusDays(1);target=date.atTime(9,0).atZone(now.zone)
        }
        WorkManager.getInstance(context).enqueueUniqueWork("daily-top-five-morning-"+date,
            ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<DailyTopFiveWorker>()
                .setInitialDelay(Duration.between(now,target).toMillis().coerceAtLeast(0L),TimeUnit.MILLISECONDS)
                .setInputData(workDataOf("morning" to true)).build())
    }
}
