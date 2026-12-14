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

    fun upsertSetups(db:SQLiteDatabase,day:String,setups:List<Setup>):Int {
        if(day.isBlank())return 0
        val valid=setups.filter{it.symbol.isNotBlank()&&it.setupDay==day&&it.lower.isFinite()&&it.upper.isFinite()&&it.preferred.isFinite()&&it.lower>0.0&&it.upper>=it.lower&&it.preferred in it.lower..it.upper}
        db.beginTransaction()
        try {
            val active=valid.map{it.symbol}.toSet()
            db.rawQuery("SELECT symbol,state FROM swing_entry_alert_v1 WHERE setup_day=?",arrayOf(day)).use{c->
                while(c.moveToNext()){
                    val symbol=c.getString(0);val state=c.getString(1)
                    if(symbol !in active&&state !in setOf("ALERTED","ALERTED_THEN_INVALIDATED"))
                        db.update("swing_entry_alert_v1",ContentValues().apply{put("state","INVALIDATED_SETUP_CHANGED")},"symbol=? AND setup_day=?",arrayOf(symbol,day))
                }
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
        val alerts=mutableListOf<Alert>();var quotes=0;var missing=0;var touches=0;var entries=0;var invalidated=0
        db.beginTransaction()
        try{
            db.rawQuery("SELECT symbol,zone_lower,zone_upper,preferred,distant_pullback,state,first_touch_ms,alerted_ms FROM swing_entry_alert_v1 WHERE setup_day=?",arrayOf(day)).use{c->
                while(c.moveToNext()){
                    val symbol=c.getString(0);val price=prices[symbol]
                    if(price==null||!price.isFinite()||price<=0.0){missing++;continue}
                    quotes++
                    val lower=c.getDouble(1);val upper=c.getDouble(2);val preferred=c.getDouble(3)
                    val distant=c.getInt(4)!=0;val state=c.getString(5)
                    val firstTouch=if(c.isNull(6))null else c.getLong(6);val alerted=!c.isNull(7)
                    val decision=SwingEntryAlertPolicy.decide(completedSweep,completedAtMs,nowMs,price,lower,upper,state)
                    val next=when(decision){
                        SwingEntryAlertPolicy.Decision.INVALIDATED->{invalidated++;if(alerted)"ALERTED_THEN_INVALIDATED" else "INVALIDATED_BELOW_EMA20"}
                        SwingEntryAlertPolicy.Decision.ZONE_REACHED->{
                            touches++;if(state!="ZONE_REACHED")entries++
                            if(!alerted)alerts+=Alert(symbol,day,lower,upper,preferred,price,completedAtMs,distant)
                            "ZONE_REACHED"
                        }
                        SwingEntryAlertPolicy.Decision.WATCHING->if(state=="ZONE_REACHED")"WATCHING" else state
                        else->state
                    }
                    val values=ContentValues().apply{
                        put("state",next);put("last_sample_ms",completedAtMs);put("last_sample_price",price)
                        if(decision==SwingEntryAlertPolicy.Decision.INVALIDATED&&c.isNull(7))put("invalidated_ms",completedAtMs)
                        if(decision==SwingEntryAlertPolicy.Decision.ZONE_REACHED&&firstTouch==null){put("first_touch_ms",completedAtMs);put("first_touch_price",price)}
                    }
                    db.update("swing_entry_alert_v1",values,"symbol=? AND setup_day=?",arrayOf(symbol,day))
                }
            }
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
        return Evaluation(count,quotes,missing,touches,entries,invalidated,false,alerts)
    }

    fun markAlertPosted(db:SQLiteDatabase,a:Alert,postedAtMs:Long):Boolean =
        db.update("swing_entry_alert_v1",ContentValues().apply{
            put("state","ALERTED");put("alerted_ms",postedAtMs);put("alerted_price",a.price)
        },"symbol=? AND setup_day=? AND alerted_ms IS NULL AND state='ZONE_REACHED'",arrayOf(a.symbol,a.setupDay))==1

    fun states(db:SQLiteDatabase,day:String):Map<String,String>{
        if(day.isBlank())return emptyMap()
        return db.rawQuery("SELECT symbol,state FROM swing_entry_alert_v1 WHERE setup_day=?",arrayOf(day)).use{c->
            buildMap{while(c.moveToNext())put(c.getString(0),c.getString(1))}
        }
    }
}
