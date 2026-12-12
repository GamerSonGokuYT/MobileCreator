package app.mcreatormobile.gradle

/** One thing first-run setup installs. */
data class SetupItem(val id: String, val java: Int? = null, val gradle: String? = null)

data class SetupSummary(val failed: Map<String, FailureKind>, val unavailable: Set<String>, val ready: Set<String>) {
    val complete: Boolean get() = failed.isEmpty()
}

/**
 * First-run plan: every Java major, then one bootstrap Gradle. Items that are already READY (verified
 * by executing them) are skipped, so calling [run] again after an interruption resumes where it left off.
 * Generator-specific Gradle versions are installed on demand from the project's wrapper (see
 * [WrapperProperties]); they are not guessed here.
 */
class SetupOrchestrator(
    private val java: JavaRuntimeManager,
    private val gradle: GradleDistManager,
    private val bootstrapGradle: String = DEFAULT_BOOTSTRAP_GRADLE,
    private val javaMajors: List<Int> = JavaRuntimeManager.REQUIRED_MAJORS,
) {
    companion object {
        /** Only used to host-run Gradle tooling; real projects use the version in their own wrapper. */
        const val DEFAULT_BOOTSTRAP_GRADLE = "8.10.2"
    }

    val items: List<SetupItem> = javaMajors.map { SetupItem("java-$it", java = it) } +
        SetupItem("gradle-$bootstrapGradle", gradle = bootstrapGradle)

    fun status(): Map<String, ProgressEvent> = items.associate { item ->
        item.id to when {
            item.java != null -> {
                val i = java.inspect(item.java)
                when (i.status) {
                    JavaStatus.READY -> ProgressEvent(item.id, Phase.DONE, detail = i.versionLine.orEmpty())
                    JavaStatus.NO_SOURCE, JavaStatus.UNSUPPORTED_DEVICE ->
                        ProgressEvent(item.id, Phase.UNAVAILABLE, failure = FailureKind.NOT_SUPPORTED, detail = i.detail)
                    JavaStatus.BROKEN -> ProgressEvent(item.id, Phase.FAILED, failure = FailureKind.BROKEN_INSTALL, detail = i.detail)
                    JavaStatus.NOT_INSTALLED -> ProgressEvent(item.id, Phase.WAITING)
                }
            }
            else -> {
                val g = gradle.inspect(item.gradle!!)
                when {
                    g.verified -> ProgressEvent(item.id, Phase.DONE)
                    g.installed -> ProgressEvent(item.id, Phase.FAILED, failure = FailureKind.BROKEN_INSTALL, detail = g.detail)
                    else -> ProgressEvent(item.id, Phase.WAITING)
                }
            }
        }
    }

    /** True when everything that *can* be installed on this device is READY. */
    fun isComplete(): Boolean = status().values.none { it.phase == Phase.WAITING || it.phase == Phase.FAILED }

    fun run(listener: ProgressListener, cancelled: () -> Boolean = { false }): SetupSummary {
        val failed = LinkedHashMap<String, FailureKind>()
        val unavailable = LinkedHashSet<String>()
        val ready = LinkedHashSet<String>()
        for (item in items) {
            if (cancelled()) break
            try {
                if (item.java != null) {
                    if (!java.hasSource(item.java)) {
                        unavailable += item.id
                        listener.on(ProgressEvent(item.id, Phase.UNAVAILABLE, failure = FailureKind.NOT_SUPPORTED,
                            detail = "No configured Android JDK source for Java ${item.java}"))
                        continue
                    }
                    java.install(item.java, listener, cancelled)
                } else {
                    gradle.install(item.gradle!!, listener, cancelled)
                }
                ready += item.id
            } catch (e: Exception) {
                val kind = e.toFailureKind()
                if (kind == FailureKind.NOT_SUPPORTED) unavailable += item.id
                else if (kind != FailureKind.CANCELLED) failed[item.id] = kind
                if (kind == FailureKind.CANCELLED) break
            }
        }
        return SetupSummary(failed, unavailable, ready)
    }
}
