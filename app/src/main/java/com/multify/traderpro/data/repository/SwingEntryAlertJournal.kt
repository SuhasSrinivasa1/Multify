package com.multify.traderpro.data.repository

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.multify.traderpro.engine.SwingEntryAlertPolicy
import java.time.LocalDate

/** Persistent, backup-compatible event ledger for swing entry-zone touches. */
internal object SwingEntryAlertJournal {
    data class Setup(val symbol:String,val setupDay:String,val lower:Double,val upper:Double,val preferred:Double,val distantPullback:Boolean)
    data class Alert(val symbol:String,val setupDay:String,val lower:Double,val upper:Double,val preferred:Double,val price:Double,val observedAtMs:Long,val distantPullback:Boolean)
    data class Evaluation(val setupCount:Int=0,val quotesSeen:Int=0,val missingQuotes:Int=0,val zoneObservations:Int=0,val newZoneEntries:Int=0,val invalidated:Int=0,val stale:Boolean=false,val alerts:List<Alert> = emptyList())

    fun create(db:SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS swing_entry_alert_v1(
            symbol TEXT NOT NULL,setup_day TEXT NOT NULL,zone_lower REAL NOT NULL,zone_upper REAL NOT NULL,
            preferred REAL NOT NULL,distant_pullback INTEGER NOT NULL,state TEXT NOT NULL DEFAULT 'WATCHING',
            first_touch_ms INTEGER,first_touch_price REAL,alerted_ms INTEGER,alerted_price REAL,invalidated_ms INTEGER,
            last_sample_ms INTEGER,last_sample_price REAL,PRIMARY KEY(symbol,setup_day))""".trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_swing_entry_day_state ON swing_entry_alert_v1(setup_day,state)")
    }

    fun upsertSetups(db:SQLiteDatabase,day:String,setups:List<Setup>,universeReady:Boolean):Int {
        if(day.isBlank()||!universeReady)return 0
        val valid=setups.filter{it.symbol.isNotBlank()&&it.setupDay==day&&it.lower.isFinite()&&it.upper.isFinite()&&it.preferred.isFinite()&&it.lower>0.0&&it.upper>=it.lower&&it.preferred in it.lower..it.upper}
        db.beginTransaction()
        try {
            val active=valid.map{it.symbol}.toSet()
            val existing=db.rawQuery("SELECT symbol,state FROM swing_entry_alert_v1 WHERE setup_day=?",arrayOf(day)).use{c->
                buildList{while(c.moveToNext())add(c.getString(0) to c.getString(1))}
            }
            for((symbol,state) in existing){
                if(symbol !in active&&state !in setOf("ALERTED","ALERTED_THEN_INVALIDATED"))
                    db.update("swing_entry_alert_v1",ContentValues().apply{put("state","INVALIDATED_SETUP_CHANGED")},"symbol=? AND setup_day=?",arrayOf(symbol,day))
            }
            for(s in valid){
                db.insertWithOnConflict("swing_entry_alert_v1",null,ContentValues().apply{
                    put("symbol",s.symbol);put("setup_day",s.setupDay);put("zone_lower",s.lower);put("zone_upper",s.upper)
                    put("preferred",s.preferred);put("distant_pullback",if(s.distantPullback)1 else 0)
                },SQLiteDatabase.CONFLICT_IGNORE)
                // Refresh EOD geometry only; never reset alert or invalidation state.
                db.update("swing_entry_alert_v1",ContentValues().apply{
                    put("zone_lower",s.lower);put("zone_upper",s.upper);put("preferred",s.preferred)
                    put("distant_pullback",if(s.distantPullback)1 else 0)
                },"symbol=? AND setup_day=?",arrayOf(s.symbol,day))
            }
            val cutoff=runCatching{LocalDate.parse(day).minusDays(120).toString()}.getOrNull()
            if(cutoff!=null)db.delete("swing_entry_alert_v1","setup_day<?",arrayOf(cutoff))
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
        return valid.size
    }

    fun evaluate(db:SQLiteDatabase,day:String,completedAtMs:Long,nowMs:Long,completedSweep:Boolean,prices:Map<String,Double>):Evaluation {
        val count=db.rawQuery("SELECT COUNT(*) FROM swing_entry_alert_v1 WHERE setup_day=?",arrayOf(day)).use{if(it.moveToFirst())it.getInt(0)else 0}
        if(!completedSweep)return Evaluation(setupCount=count)
        val age=nowMs-completedAtMs
        if(completedAtMs<=0L||age !in 0L..SwingEntryAlertPolicy.MAX_SWEEP_AGE_MS)return Evaluation(setupCount=count,stale=true)
        data class Current(val symbol:String,val lower:Double,val upper:Double,val preferred:Double,
            val distant:Boolean,val state:String,val firstTouch:Long?,val alerted:Boolean)
        val rows=db.rawQuery("SELECT symbol,zone_lower,zone_upper,preferred,distant_pullback,state,first_touch_ms,alerted_ms FROM swing_entry_alert_v1 WHERE setup_day=?",arrayOf(day)).use{c->
            buildList{while(c.moveToNext())add(Current(c.getString(0),c.getDouble(1),c.getDouble(2),c.getDouble(3),
                c.getInt(4)!=0,c.getString(5),if(c.isNull(6))null else c.getLong(6),!c.isNull(7)))}
        }
        val alerts=mutableListOf<Alert>();var quotes=0;var missing=0;var touches=0;var entries=0;var invalidated=0
        db.beginTransaction()
        try{
            for(row in rows){
                val price=prices[row.symbol]
                if(price==null||!price.isFinite()||price<=0.0){missing++;continue}
                quotes++
                val decision=SwingEntryAlertPolicy.decide(completedSweep,completedAtMs,nowMs,price,row.lower,row.upper,row.state)
                val next=when(decision){
                    SwingEntryAlertPolicy.Decision.INVALIDATED->{
                        if(row.state !in setOf("INVALIDATED_BELOW_EMA20","INVALIDATED_SETUP_CHANGED","ALERTED_THEN_INVALIDATED"))invalidated++
                        if(row.alerted)"ALERTED_THEN_INVALIDATED" else "INVALIDATED_BELOW_EMA20"
                    }
                    SwingEntryAlertPolicy.Decision.ZONE_REACHED->{
                        touches++;if(row.state!="ZONE_REACHED")entries++
                        if(!row.alerted)alerts+=Alert(row.symbol,day,row.lower,row.upper,row.preferred,price,completedAtMs,row.distant)
                        "ZONE_REACHED"
                    }
                    SwingEntryAlertPolicy.Decision.WATCHING->if(row.state=="ZONE_REACHED")"WATCHING" else row.state
                    else->row.state
                }
                val values=ContentValues().apply{
                    put("state",next);put("last_sample_ms",completedAtMs);put("last_sample_price",price)
                    if(decision==SwingEntryAlertPolicy.Decision.INVALIDATED&&!row.alerted&&row.state!="INVALIDATED_BELOW_EMA20")put("invalidated_ms",completedAtMs)
                    if(decision==SwingEntryAlertPolicy.Decision.ZONE_REACHED&&row.firstTouch==null){put("first_touch_ms",completedAtMs);put("first_touch_price",price)}
                }
                db.update("swing_entry_alert_v1",values,"symbol=? AND setup_day=?",arrayOf(row.symbol,day))
            }
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
        return Evaluation(count,quotes,missing,touches,entries,invalidated,false,alerts)
    }

    fun markAlertPosted(db:SQLiteDatabase,a:Alert,postedAtMs:Long):Boolean =
        db.update("swing_entry_alert_v1",ContentValues().apply{
            put("state","ALERTED");put("alerted_ms",postedAtMs);put("alerted_price",a.price)
        },"symbol=? AND setup_day=? AND alerted_ms IS NULL AND state='ZONE_REACHED'",arrayOf(a.symbol,a.setupDay))==1

    fun forwardWatches(db:SQLiteDatabase,earliest:String):List<com.multify.traderpro.engine.SectionDailyOutcomePolicy.Watch>{
        val p=com.multify.traderpro.engine.SectionDailyOutcomePolicy
        return db.rawQuery("SELECT symbol,first_touch_ms,first_touch_price FROM swing_entry_alert_v1 WHERE setup_day>=? AND first_touch_ms IS NOT NULL AND first_touch_price>0",arrayOf(earliest)).use{c->
            buildList{while(c.moveToNext()){
                val symbol=c.getString(0);val at=c.getLong(1);val price=c.getDouble(2)
                val day=p.signalDay(at)?:continue
                if(!p.positive(price))continue
                for(h in listOf(3,5,10,20))add(com.multify.traderpro.engine.SectionDailyOutcomePolicy.Watch("Swing observed zone · "+h+" sessions",symbol,at,day,"SWING_OBSERVED_"+h,price))
            }}
        }
    }
    fun states(db:SQLiteDatabase,day:String):Map<String,String>{
        if(day.isBlank())return emptyMap()
        return db.rawQuery("SELECT symbol,state FROM swing_entry_alert_v1 WHERE setup_day=?",arrayOf(day)).use{c->
            buildMap{while(c.moveToNext())put(c.getString(0),c.getString(1))}
        }
    }
}
