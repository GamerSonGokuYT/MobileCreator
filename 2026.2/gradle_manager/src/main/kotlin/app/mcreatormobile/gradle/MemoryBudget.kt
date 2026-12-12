package app.mcreatormobile.gradle

/** What the Gradle JVM gets for one build, and what to tell the user when that is less than Minecraft needs. */
data class MemoryPlan(val heapMb: Int, val metaspaceMb: Int, val workers: Int, val warnings: List<String>) {
    fun summary(availableMb: Int) = "available=${availableMb}MB, Gradle heap=${heapMb}MB, metaspace=${metaspaceMb}MB, workers=$workers"
}

/**
 * Decides the Gradle heap. Building a Minecraft mod decompiles and remaps Minecraft; that needs about 2 GB of heap, so a
 * budget below that makes the build die with `OutOfMemoryError` on every loader. The old rules capped the heap at 1 GB
 * (and the settings default was 768 MB), which is the common cause of failing builds on every version.
 */
object MemoryBudget {
    const val OLD_DEFAULT_HEAP_MB = 768
    const val WANTED_HEAP_MB = 2048
    const val MIN_HEAP_MB = 1024
    const val MAX_HEAP_MB = 4096

    /** The value used when the user never changed the setting (768 MB was the old default and is treated as "not chosen"). */
    fun wantedHeap(userHeapMb: Int): Int = if (userHeapMb <= OLD_DEFAULT_HEAP_MB) WANTED_HEAP_MB else userHeapMb.coerceIn(MIN_HEAP_MB, MAX_HEAP_MB)

    /** Heap that suits a device with [totalMb] of RAM; used by the settings screen's "recommended" button. */
    fun recommendedHeap(totalMb: Int): Int = when {
        totalMb >= 11_000 -> 3072
        totalMb >= 7_000 -> 2560
        totalMb >= 5_000 -> 2048
        else -> 1536
    }

    fun plan(availableMb: Int, userHeapMb: Int, userWorkers: Int): MemoryPlan {
        val warnings = ArrayList<String>()
        val wanted = wantedHeap(userHeapMb)
        // The JVM only uses what it needs, but the heap may not be allowed to outgrow what Android can give it.
        val ceiling = (availableMb * 0.7).toInt().coerceAtLeast(MIN_HEAP_MB)
        val heap = minOf(wanted, ceiling)
        if (heap < WANTED_HEAP_MB) {
            warnings += "Only ${availableMb} MB of RAM is free, so the Gradle heap is limited to $heap MB. Minecraft builds usually need about " +
                "$WANTED_HEAP_MB MB: close other apps (or restart the phone) if the build runs out of memory."
        }
        if (availableMb < 1_500) {
            warnings += "Very little free RAM (${availableMb} MB): Android is likely to stop the build. Close other apps first."
        }
        val workers = if (availableMb < 4_096) 1 else userWorkers.coerceIn(1, 2)
        val metaspace = if (heap >= WANTED_HEAP_MB) 1024 else 512
        return MemoryPlan(heap, metaspace, workers, warnings)
    }
}
