package com.multify.traderpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

/** Presentation only: no orders, requests, calculator or new strategy thresholds. */
@Composable
internal fun CompactTradePrices(entry: Double?, target: Double?, stop: Double?, entryLabel: String = "Entry price") {
    Row(Modifier.fillMaxWidth().testTag("compact-trade-prices"),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(entryLabel, style = MaterialTheme.typography.labelMedium)
            Text(displayTradePrice(entry), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text("Target price", style = MaterialTheme.typography.labelMedium)
            Text(displayTradePrice(target), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text("Stop loss", style = MaterialTheme.typography.labelMedium)
            Text(displayTradePrice(stop), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error)
        }
    }
}

internal fun displayTradePrice(value: Double?): String =
    value?.takeIf { it.isFinite() && it > 0.0 }?.let { String.format(Locale.US, "₹%,.2f", it) } ?: "—"
