package af.shizuku.manager.plugin

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** FORK: only the size-limited copy is left of upstream's add-on package; the script modules use it. */
class AddOnPackageTest {
    @Test
    fun `a copy within the limit is exact`() {
        val data = ByteArray(50_000) { it.toByte() }
        val out = ByteArrayOutputStream()
        AddOnPackage.copyCapped(ByteArrayInputStream(data), out, 50_000)
        assertArrayEquals(data, out.toByteArray())
    }

    @Test
    fun `an oversized input is stopped while copying`() {
        assertThrows(java.io.IOException::class.java) {
            AddOnPackage.copyCapped(ByteArrayInputStream(ByteArray(100_000)), ByteArrayOutputStream(), 50_000)
        }
    }
}
