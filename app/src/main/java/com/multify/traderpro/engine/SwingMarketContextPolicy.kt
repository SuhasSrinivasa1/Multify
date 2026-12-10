package com.multify.traderpro.engine

/** Display-only market alignment from same-date official EOD evidence. Never authorizes orders. */
object SwingMarketContextPolicy {
    data class Context(val code:String,val label:String)
    fun classify(features:Map<String,Double?>):Context {
        val nifty=features["nifty_eod_move_pct"]?.takeIf{it.isFinite()}
        val sector=features["sector_eod_move_pct"]?.takeIf{it.isFinite()}
        val nifty5=features["nifty_5d_move_pct"]?.takeIf{it.isFinite()}
        val sector5=features["sector_5d_move_pct"]?.takeIf{it.isFinite()}
        val breadth=features["sector_peer_breadth_pct"]?.takeIf{it.isFinite()}
        if(nifty==null || sector==null) return Context("UNKNOWN","INSUFFICIENT MARKET DATA")
        if(nifty<0.0 && sector<0.0) return Context("HEADWIND","MARKET / SECTOR HEADWIND")
        if(nifty>=0.0 && sector>=0.0 && nifty5!=null && sector5!=null && breadth!=null &&
            nifty5>=0.0 && sector5>=0.0 && breadth>=50.0)
            return Context("SUPPORTIVE","MARKET / SECTOR ALIGNED")
        return Context("MIXED","MIXED MARKET CONDITIONS")
    }
}
