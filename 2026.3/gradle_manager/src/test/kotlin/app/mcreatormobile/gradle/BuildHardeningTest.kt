package app.mcreatormobile.gradle

import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BuildHardeningTest {
    private fun jdkCerts(n: Int = 5): List<X509Certificate> {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()); tmf.init(null as KeyStore?)
        return tmf.trustManagers.filterIsInstance<X509TrustManager>().first().acceptedIssuers.take(n)
    }
    private fun tmp(): File = java.nio.file.Files.createTempDirectory("hard").toFile()

    @Test fun heapIsNoLongerCappedBelowWhatMinecraftNeeds() {
        assertEquals(2048, MemoryBudget.wantedHeap(768))
        assertEquals(3072, MemoryBudget.wantedHeap(3072))
        val p = MemoryBudget.plan(6000, 768, 4)
        assertEquals(2048, p.heapMb); assertEquals(2, p.workers); assertTrue(p.warnings.isEmpty())
        val low = MemoryBudget.plan(2000, 2048, 1)
        assertEquals(1400, low.heapMb); assertTrue(low.warnings.isNotEmpty())
        assertEquals(1, MemoryBudget.plan(3000, 2048, 4).workers)
    }

    @Test fun jksWrittenByHandIsReadableByTheJdk() {
        val certs = jdkCerts()
        assertTrue(certs.isNotEmpty())
        val ks = KeyStore.getInstance("JKS")
        ks.load(TrustStoreManager.writeJks(certs).inputStream(), TrustStoreManager.PASSWORD.toCharArray())
        assertEquals(certs.size, ks.size())
    }

    @Test fun trustStoreIsCreatedReusedAndPassedAsJvmOptions() {
        val layout = RuntimeLayout(tmp()); layout.ensureDirs()
        var calls = 0
        val m = TrustStoreManager(layout, { calls++; jdkCerts() })
        val ts = assertNotNull(m.ensure())
        assertEquals(jdkCerts().size, ts.certificates)
        m.ensure(); assertEquals(1, calls)
        assertTrue(ts.jvmOptions().any { it == "-Djavax.net.ssl.trustStore=${ts.file.path}" })
        assertTrue(ts.jvmOptions().any { it.endsWith("trustStoreType=JKS") })
        // no certificates and no file -> null, so the JDK's own store stays in charge
        assertEquals(null, TrustStoreManager(RuntimeLayout(tmp()), { emptyList() }).ensure())
    }

    @Test fun diagnosisNamesTheRealCauses() {
        fun kinds(log: String) = BuildDiagnosis.diagnose(log).map { it.kind }
        assertTrue(DiagnosisKind.OUT_OF_MEMORY in kinds("Caused by: java.lang.OutOfMemoryError: Java heap space"))
        assertTrue(DiagnosisKind.KILLED in kinds("Gradle build daemon disappeared unexpectedly (it may have been killed or may have crashed)"))
        assertTrue(DiagnosisKind.CERTIFICATE in kinds("javax.net.ssl.SSLHandshakeException: PKIX path building failed"))
        assertTrue(DiagnosisKind.NETWORK in kinds("java.net.UnknownHostException: maven.neoforged.net"))
        assertTrue(DiagnosisKind.DISK_FULL in kinds("java.io.IOException: No space left on device"))
        assertTrue(DiagnosisKind.JAVA_VERSION in kinds("Unsupported class file major version 65"))
        val log = "src/main/java/a/Block.java:12: error: cannot find symbol\n  symbol: class Foo"
        assertTrue(DiagnosisKind.SOURCE_ERROR in kinds(log))
        assertEquals(listOf("src/main/java/a/Block.java:12: error: cannot find symbol"), BuildDiagnosis.javacErrors(log))
        assertTrue(BuildDiagnosis.report("all fine").contains("no known cause"))
    }

    @Test fun preflightStopsOnlyForRealBlockers() {
        val layout = RuntimeLayout(tmp()); layout.ensureDirs()
        fun pf(free: Long, up: Boolean) = BuildPreflight(layout, { 6000 }, { _, _ -> up }, freeBytes = { free })
        assertTrue(pf(5_000_000_000, true).run(2048, 2).ok)
        assertTrue(!pf(100_000_000, true).run(2048, 2).ok)
        val offlineEmpty = pf(5_000_000_000, false).run(2048, 2)
        assertTrue(!offlineEmpty.ok && !offlineEmpty.useOffline)
        File(layout.dependencyCache, "files-2.1/x").mkdirs()
        val offline = pf(5_000_000_000, false).run(2048, 2)
        assertTrue(offline.ok && offline.useOffline)
        assertTrue(offline.text().contains("offline"))
    }
}
