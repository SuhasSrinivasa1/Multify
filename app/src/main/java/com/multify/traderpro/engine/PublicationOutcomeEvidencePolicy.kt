package com.multify.traderpro.engine
/** Diagnostic time gates only. No order or protection authority. */
object PublicationOutcomeEvidencePolicy {
    fun anchor(scanStartedAtMs:Long,actualPublishedAtMs:Long?):Long? =
        actualPublishedAtMs?.takeIf{scanStartedAtMs>0L&&it>=scanStartedAtMs}
    // A receipt alone cannot prove the request began after publication.
    // Leave margin for the 1-second LTP cache.
    fun acceptsLive(publicationAtMs:Long?,requestStartedAtMs:Long,receiptAtMs:Long):Boolean =
        publicationAtMs!=null&&requestStartedAtMs-publicationAtMs>1_000L&&receiptAtMs>=requestStartedAtMs
    // Official scan start is a proxy; a staged sweep may predate it.
    fun acceptsBroadProxy(publicationAtMs:Long?,officialScanStart:Long,completion:Long):Boolean =
        publicationAtMs!=null&&officialScanStart>publicationAtMs&&completion>=officialScanStart
}
