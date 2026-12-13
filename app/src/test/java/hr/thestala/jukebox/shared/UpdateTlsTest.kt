package hr.thestala.jukebox.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Calendar
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext

/** Ugrađeni korijenski certifikati za nadogradnju na starim Androidima (UpdateTls). */
class UpdateTlsTest {

    private fun cn(dn: String) = Regex("CN=([^,]+)").find(dn)?.groupValues?.get(1)?.trim()

    @Test
    fun bundledRootsAreTheListedOnes() {
        val roots = UpdateTls.bundledRoots()
        assertEquals(UpdateRoots.FINGERPRINTS.size, roots.size)
        val year2034 = Calendar.getInstance().apply { set(2034, 0, 1) }.time
        for (c in roots) {
            val name = cn(c.subjectX500Principal.name)
            val fp = MessageDigest.getInstance("SHA-256").digest(c.encoded).joinToString("") { "%02x".format(it) }
            assertEquals("otisak za $name", UpdateRoots.FINGERPRINTS[name], fp)
            assertEquals("$name je korijenski (sam sebe potpisuje)", c.subjectX500Principal, c.issuerX500Principal)
            assertTrue("$name je CA", c.basicConstraints >= 0)
            c.checkValidity()
            c.checkValidity(year2034)
        }
        // trust manager se iz njih može složiti (isto radi aplikacija)
        assertEquals(roots.size, UpdateTls.bundledTrustManager().acceptedIssuers.size)
    }

    /**
     * GitHubovi poslužitelji s kojih se preuzima nadogradnja moraju proći SAMO s ugrađenim
     * certifikatima (kao na tabletu bez njih u sustavu). Treba internet: u CI-ju
     * JUKEBOX_NET_TESTS=1 (lokalno iza proxyja s vlastitim certifikatom ne bi prošlo).
     */
    @Test
    fun githubDownloadsPassWithBundledRootsOnly() {
        assumeTrue(System.getenv("JUKEBOX_NET_TESTS") == "1")
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(UpdateTls.bundledTrustManager()), null) }
        val base = "https://github.com/dfranje/Jukebox/releases/download/jukebox-latest/"
        for (file in listOf("version.json", "jukebox.apk", "jukebox-tablet.apk")) {
            var url = URL(base + file)
            var hops = 0
            while (true) {
                val c = url.openConnection() as HttpsURLConnection
                c.sslSocketFactory = ctx.socketFactory
                c.instanceFollowRedirects = false
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.setRequestProperty("User-Agent", "Jukebox/1.0 (Android)")
                c.setRequestProperty("Range", "bytes=0-15")
                val code = c.responseCode
                println("$file: ${url.host} -> $code")
                if (code in 300..399) {
                    url = URL(url, c.getHeaderField("Location"))
                    c.disconnect()
                    assertTrue("previše preusmjeravanja", ++hops < 6)
                    continue
                }
                assertTrue("$file: HTTP $code s ${url.host}", code == HttpURLConnection.HTTP_OK || code == HttpURLConnection.HTTP_PARTIAL)
                c.inputStream.use { it.read(ByteArray(16)) }
                c.disconnect()
                break
            }
        }
    }
}
