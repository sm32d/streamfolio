package uk.sume.streamfolio.util

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

/** Largest import files accepted. Backups carry saved article text, so they can be big. */
const val MAX_BACKUP_BYTES = 50L * 1024 * 1024
const val MAX_OPML_BYTES = 5L * 1024 * 1024

/** Throws [IOException] once more than [maxBytes] have been read from this stream. */
fun InputStream.limitedTo(maxBytes: Long): InputStream = object : FilterInputStream(this) {
    private var total = 0L

    override fun read(): Int = super.read().also { if (it >= 0) count(1) }

    override fun read(b: ByteArray, off: Int, len: Int): Int =
        super.read(b, off, len).also { if (it > 0) count(it) }

    private fun count(bytes: Int) {
        total += bytes
        if (total > maxBytes) throw IOException("File is larger than ${maxBytes / (1024 * 1024)} MB")
    }
}
