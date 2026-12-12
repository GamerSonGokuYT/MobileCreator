package app.mcreatormobile

import app.mcreatormobile.gradle.CertificateSource
import java.security.KeyStore
import java.security.cert.X509Certificate

/** The certificates Android trusts (system store plus certificates the user installed). */
object AndroidCertificateSource : CertificateSource {
    override fun certificates(): List<X509Certificate> {
        val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        return ks.aliases().toList().mapNotNull { ks.getCertificate(it) as? X509Certificate }
    }
}
