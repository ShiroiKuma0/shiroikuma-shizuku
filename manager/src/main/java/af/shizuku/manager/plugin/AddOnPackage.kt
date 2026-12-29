package af.shizuku.manager.plugin

import java.io.InputStream
import java.io.OutputStream

/**
 * FORK: what is left of upstream's add-on file. The downloadable add-ons themselves (one signed
 * crash reporter, loaded as foreign code into this process) are not in this fork; the script
 * modules only borrow the size-limited copy.
 */
object AddOnPackage {
    /** Sizes written in a ZIP can lie, so the limit applies to what is really read. */
    fun copyCapped(
        input: InputStream,
        output: OutputStream,
        maxBytes: Long,
    ) {
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read < 0) return
            total += read
            if (total > maxBytes) throw java.io.IOException("Larger than ${maxBytes / 1024} KB")
            output.write(buf, 0, read)
        }
    }
}
