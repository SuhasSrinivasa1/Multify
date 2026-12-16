package com.multify.traderpro.engine

import java.util.Locale

/** Fail-closed symbol-level gate for fresh broker-confirmed active Groww GTTs before BUY. */
object BuyGttConflictPolicy {
    fun hasActiveConflict(symbol: String, activeGttSymbols: Set<String>): Boolean {
        val key = symbol.trim().uppercase(Locale.US)
        if (key.isBlank()) return true
        return activeGttSymbols.any { it.trim().equals(key, ignoreCase = true) }
    }
}
