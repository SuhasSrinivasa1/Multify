package com.multify.traderpro.engine

/** Fail closed on dropped/failed observations, without blocking existing broker-intent reconciliation. */
object WorkingRangeEvidenceGate {
    fun ready(latestProcessedScan:Long,failedScan:Long)=failedScan==0L||latestProcessedScan>failedScan
    fun canConfirm(firstQualifiedScan:Long,failedScan:Long)=failedScan==0L||firstQualifiedScan>failedScan
}
