package app.mcreatormobile.gradle

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.cert.X509Certificate

fun interface CertificateSource {
    fun certificates(): List<X509Certificate>
}

/** A truststore file for the Java runtimes, plus how many certificates it holds. */
data class TrustStore(val file: File, val certificates: Int) {
    /** JVM options that make every Java process use it (Gradle, and the JVMs Gradle starts through JAVA_TOOL_OPTIONS). */
    fun jvmOptions(): List<String> = listOf(
        "-Djavax.net.ssl.trustStore=${file.path}",
        "-Djavax.net.ssl.trustStoreType=JKS",
        "-Djavax.net.ssl.trustStorePassword=${TrustStoreManager.PASSWORD}",
    )
}

/**
 * The Java runtimes come from Termux packages, whose certificate file lives at a path inside Termux's own prefix. Without a
 * working truststore every HTTPS download fails with `PKIX path building failed` / `trustAnchors parameter must be
 * non-empty`, on every Minecraft version. This writes a truststore from the certificates Android itself trusts
 * (system certificates plus any the user installed) and hands it to the JVMs explicitly.
 *
 * The file is written in the JKS format by hand: every JDK reads it, and Android's own `KeyStore` offers no JKS writer.
 */
class TrustStoreManager(private val layout: RuntimeLayout, private val source: CertificateSource, private val maxAgeMs: Long = 14L * 24 * 3600 * 1000) {
    companion object {
        const val PASSWORD = "changeit"

        /** Serialises [certs] as a JKS keystore holding only trusted certificate entries. */
        fun writeJks(certs: List<X509Certificate>, now: Long = System.currentTimeMillis()): ByteArray {
            val body = ByteArrayOutputStream()
            DataOutputStream(body).use { o ->
                o.writeInt(0xFEEDFEED.toInt()); o.writeInt(2); o.writeInt(certs.size)
                certs.forEachIndexed { i, c ->
                    o.writeInt(2)                    // trusted certificate entry
                    o.writeUTF("ca-$i")
                    o.writeLong(now)
                    o.writeUTF("X.509")
                    val der = c.encoded
                    o.writeInt(der.size); o.write(der)
                }
            }
            val bytes = body.toByteArray()
            val sha = MessageDigest.getInstance("SHA-1")
            // the password goes in as UTF-16BE, followed by the fixed string the format specifies
            PASSWORD.forEach { ch -> sha.update((ch.code shr 8).toByte()); sha.update(ch.code.toByte()) }
            sha.update("Mighty Aphrodite".toByteArray(Charsets.UTF_8))
            sha.update(bytes)
            return bytes + sha.digest()
        }
    }

    val file: File get() = File(layout.state, "cacerts.jks")

    /** Returns the truststore, creating or refreshing it; null when no certificate could be read (the JDK's own store is then used). */
    fun ensure(): TrustStore? {
        val f = file
        if (f.isFile && f.length() > 0 && System.currentTimeMillis() - f.lastModified() < maxAgeMs) {
            val n = runCatching { count(f) }.getOrNull()
            if (n != null && n > 0) return TrustStore(f, n)
        }
        val certs = runCatching { source.certificates() }.getOrDefault(emptyList()).distinctBy { it.encoded.contentHashCode() to it.subjectX500Principal.name }
        if (certs.isEmpty()) return f.takeIf { it.isFile && it.length() > 0 }?.let { TrustStore(it, runCatching { count(it) }.getOrDefault(0)) }
        layout.state.mkdirs()
        val tmp = File(layout.state, "cacerts.jks.part")
        tmp.writeBytes(writeJks(certs))
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        return TrustStore(f, certs.size)
    }

    private fun count(f: File): Int {
        val ks = java.security.KeyStore.getInstance("JKS")
        f.inputStream().use { ks.load(it, PASSWORD.toCharArray()) }
        return ks.size()
    }
}
