package hr.thestala.jukebox.shared

import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * HTTPS za nadogradnju s GitHuba i na starim Androidima.
 *
 * Tablet s Androidom 5–7 javljao je "Trust anchor for certification path not found":
 * Android tada nije imao korijenske certifikate kojima GitHub danas potpisuje veze.
 * Veza se zato prvo provjerava certifikatima sustava, a ako to ne prođe, ugrađenima
 * (UpdateRoots). Provjera imena poslužitelja ostaje ista kao inače.
 */
object UpdateTls {

    val socketFactory: SSLSocketFactory by lazy {
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustManager), null) }.socketFactory
    }

    private val trustManager: X509TrustManager by lazy {
        val system = runCatching { trustManagerFor(null) }.getOrNull()
        if (system == null) bundledTrustManager() else Combined(system, bundledTrustManager())
    }

    /** Samo ugrađeni korijenski certifikati (za provjeru u testu). */
    fun bundledTrustManager(): X509TrustManager {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        bundledRoots().forEachIndexed { i, c -> ks.setCertificateEntry("jukebox-root-$i", c) }
        return trustManagerFor(ks)
    }

    /** Certifikati iz UpdateRoots.PEM, svaki zasebno (stariji Androidi ne čitaju dobro više njih odjednom). */
    fun bundledRoots(): List<X509Certificate> {
        val cf = CertificateFactory.getInstance("X.509")
        return Regex("-----BEGIN CERTIFICATE-----[A-Za-z0-9+/=\\s]+?-----END CERTIFICATE-----")
            .findAll(UpdateRoots.PEM)
            .map { cf.generateCertificate(ByteArrayInputStream(it.value.toByteArray(Charsets.US_ASCII))) as X509Certificate }
            .toList()
    }

    private fun trustManagerFor(ks: KeyStore?): X509TrustManager {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(ks)
        return tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    private class Combined(private val system: X509TrustManager, private val bundled: X509TrustManager) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
            system.checkClientTrusted(chain, authType)

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            try {
                system.checkServerTrusted(chain, authType)
            } catch (e: CertificateException) {
                try {
                    bundled.checkServerTrusted(chain, authType)
                } catch (e2: CertificateException) {
                    throw e
                }
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers + bundled.acceptedIssuers
    }
}
