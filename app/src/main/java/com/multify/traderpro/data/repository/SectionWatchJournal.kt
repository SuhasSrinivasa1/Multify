package com.multify.traderpro.data.repository

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.multify.traderpro.engine.SectionDailyOutcomePolicy as P
import java.time.LocalDate

/** Additive, research-only table inside the existing portable EOD database. */
internal object SectionWatchJournal {
    fun create(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS section_watch_v1(section TEXT NOT NULL,symbol TEXT NOT NULL,anchor_day TEXT NOT NULL,mode TEXT NOT NULL,captured_ms INTEGER NOT NULL,reference REAL,side INTEGER NOT NULL,result_day TEXT,result_pct REAL,state TEXT NOT NULL DEFAULT 'WAIT',PRIMARY KEY(section,symbol,anchor_day,mode))")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_section_watch_pending ON section_watch_v1(state,anchor_day)")
    }
    fun capture(db:SQLiteDatabase,rows:List<P.Watch>) {
        if(rows.isEmpty())return
        db.beginTransaction()
        try {
            for(w in rows.sortedBy{it.capturedAt}) {
                if(w.symbol.isBlank()||w.capturedAt<=0||w.anchorDay.isBlank()||
                    (w.mode!="NEXT_SESSION"&&!P.positive(w.reference)))continue
                db.insertWithOnConflict("section_watch_v1",null,ContentValues().apply{
                    put("section",w.section);put("symbol",w.symbol);put("anchor_day",w.anchorDay)
                    put("mode",w.mode);put("captured_ms",w.capturedAt);put("reference",w.reference)
                    put("side",w.side)
                },SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }
    // Caller holds the EOD repository lock. One actual observed rank cohort
    // per category/side/day, never reclassify a symbol as the rank changes.
    fun captureFrozenRankCohort(db:SQLiteDatabase,prefix:String,day:String,rows:List<P.Watch>){
        if(rows.isEmpty())return
        val exists=db.rawQuery("SELECT 1 FROM section_watch_v1 WHERE anchor_day=? AND section LIKE ? LIMIT 1",
            arrayOf(day,prefix+"%")).use{it.moveToFirst()}
        if(!exists)capture(db,rows)
    }
    private fun read(db:SQLiteDatabase,where:String,args:Array<String>):List<P.Result> =
        db.rawQuery("SELECT section,symbol,captured_ms,anchor_day,mode,reference,side,result_day,result_pct,state FROM section_watch_v1 WHERE "+where,args).use { c ->
            buildList {while(c.moveToNext()){
                add(P.Result(P.Watch(c.getString(0),c.getString(1),c.getLong(2),c.getString(3),c.getString(4),
                    if(c.isNull(5))null else c.getDouble(5),c.getInt(6)),c.getString(7),if(c.isNull(8))null else c.getDouble(8),c.getString(9)))
            }}
        }
    fun bars(db:SQLiteDatabase,day:String):Map<String,P.Bar> =
        db.rawQuery("SELECT symbol,open,high,low,close FROM eod WHERE day=?",arrayOf(day)).use{c->
            buildMap {while(c.moveToNext()) {
                val close=c.getDouble(4)
                if(P.positive(close))put(c.getString(0),P.Bar(day,
                    if(c.isNull(1))null else c.getDouble(1),if(c.isNull(2))null else c.getDouble(2),
                    if(c.isNull(3))null else c.getDouble(3),close))
            }}
        }
    fun refresh(db:SQLiteDatabase,latest:String):List<P.Result> {
        if(latest.isBlank())return emptyList()
        val cutoff=LocalDate.parse(latest).minusDays(45).toString()
        val sessions=db.rawQuery("SELECT day FROM eod_days WHERE day>=? AND day<=? ORDER BY day",arrayOf(cutoff,latest)).use { c ->
            buildList {while(c.moveToNext())add(c.getString(0))}
        }
        val pending=read(db,"state='WAIT' AND anchor_day>=? AND anchor_day<=? ORDER BY anchor_day DESC LIMIT 6000",arrayOf(cutoff,latest))
        val needed=pending.flatMap{r-> if(r.watch.mode=="SIGNAL_CLOSE")listOf(r.watch.anchorDay) else
            sessions.filter{it>r.watch.anchorDay}.take(P.forwardHorizon(r.watch.mode)?:if(r.watch.mode=="SWING_TOUCH")3 else 1)}.distinct()
        val data=needed.filter{it in sessions}.associateWith{bars(db,it)}
        val completed=pending.map{r->P.resolve(r.watch,data.values.mapNotNull{it[r.watch.symbol]},sessions)}.filter{it.state!="WAIT"}
        if(completed.isNotEmpty()){
            db.beginTransaction()
            try{
                for(r in completed)db.update("section_watch_v1",ContentValues().apply{
                    put("result_day",r.day);put("result_pct",r.pct);put("state",r.state)
                },"section=? AND symbol=? AND anchor_day=? AND mode=? AND state='WAIT'",
                    arrayOf(r.watch.section,r.watch.symbol,r.watch.anchorDay,r.watch.mode))
                db.setTransactionSuccessful()
            }finally{db.endTransaction()}
        }
        return read(db,"anchor_day>=? ORDER BY anchor_day DESC,captured_ms DESC LIMIT 20000",arrayOf(cutoff))
    }
}
