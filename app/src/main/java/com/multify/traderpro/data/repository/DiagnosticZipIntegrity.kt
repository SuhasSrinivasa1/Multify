package com.multify.traderpro.data.repository

import java.io.File
import java.security.MessageDigest
import com.google.gson.JsonParser
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Validates the closed ZIP central directory, every entry stream, size and CRC before export. */
internal object DiagnosticZipIntegrity {
    data class Summary(val entries: Int, val uncompressedBytes: Long)

    fun verify(
        file: File,
        expectedEntries: Int? = null,
        requiredEntry: String = "export_manifest.json"
    ): Summary {
        require(file.isFile && file.length() > 22L) { "Diagnostic ZIP is missing or empty" }
        ZipFile(file).use { zip ->
            val names = linkedSetOf<String>()
            var count = 0
            var totalBytes = 0L
            var factorRows = 0L
            var factorBytes = 0L
            var factorHash: String? = null
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                require(names.add(entry.name)) { "Duplicate ZIP entry: ${entry.name}" }
                count++
                if (entry.isDirectory) continue
                val crc = CRC32()
                var bytes = 0L
                val factorDigest = if (entry.name == "fixed_factor_snapshots.jsonl") MessageDigest.getInstance("SHA-256") else null
                zip.getInputStream(entry).use { input ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        crc.update(buffer, 0, read)
                        if (factorDigest != null) {
                            factorDigest.update(buffer, 0, read)
                            for (i in 0 until read) if (buffer[i] == 10.toByte()) factorRows++
                        }
                        bytes += read
                    }
                }
                if (entry.size >= 0L) require(bytes == entry.size) {
                    "ZIP entry size mismatch: ${entry.name}"
                }
                if (entry.crc >= 0L) require(crc.value == entry.crc) {
                    "ZIP entry checksum mismatch: ${entry.name}"
                }
                if (factorDigest != null) {
                    factorBytes = bytes
                    factorHash = factorDigest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
                }
                totalBytes += bytes
            }
            // Old research ZIPs predate this manifest and remain readable.
            zip.getEntry("fixed_factor_export_evidence.json")?.let { evidenceEntry ->
                require(evidenceEntry.size in 1L..65_536L) { "Invalid factor evidence metadata size" }
                val evidence = zip.getInputStream(evidenceEntry).bufferedReader().use {
                    JsonParser.parseReader(it).asJsonObject
                }
                require(factorHash != null && evidence.get("schema")?.asString == "fixed_factor_export_evidence_v1" &&
                    evidence.get("exported_jsonl_lines")?.asLong == factorRows &&
                    evidence.get("exported_bytes")?.asLong == factorBytes &&
                    evidence.get("sha256")?.asString == factorHash) {
                    "Fixed factor evidence count or checksum mismatch"
                }
            }
            require(count > 0) { "Diagnostic ZIP contains no entries" }
            require(requiredEntry in names) { "Diagnostic ZIP is missing $requiredEntry" }
            if (expectedEntries != null) require(count == expectedEntries) {
                "Diagnostic ZIP entry count mismatch: $count/$expectedEntries"
            }
            return Summary(count, totalBytes)
        }
    }
}
