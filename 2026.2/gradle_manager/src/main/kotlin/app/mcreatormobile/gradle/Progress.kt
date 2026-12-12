package app.mcreatormobile.gradle

enum class Phase { WAITING, DOWNLOADING, VERIFYING, EXTRACTING, CHECKING, DONE, FAILED, UNAVAILABLE }

enum class FailureKind { NO_NETWORK, DOWNLOAD, STORAGE, CHECKSUM, BROKEN_INSTALL, NOT_SUPPORTED, CANCELLED, OTHER }

/**
 * One component's progress. [detail] is a technical message (not localized); the UI shows localized
 * text based on [phase] and [failure].
 */
data class ProgressEvent(
    val componentId: String,
    val phase: Phase,
    val doneBytes: Long = 0,
    val totalBytes: Long = -1,
    val failure: FailureKind? = null,
    val detail: String = "",
)

fun interface ProgressListener {
    fun on(event: ProgressEvent)
}

class ComponentException(val failure: FailureKind, message: String, cause: Throwable? = null) : Exception(message, cause)

fun Throwable.toFailureKind(): FailureKind = when (this) {
    is ComponentException -> failure
    is DownloadException -> when (kind) {
        DownloadException.Kind.NO_NETWORK -> FailureKind.NO_NETWORK
        DownloadException.Kind.STORAGE -> FailureKind.STORAGE
        DownloadException.Kind.CHECKSUM -> FailureKind.CHECKSUM
        DownloadException.Kind.CANCELLED -> FailureKind.CANCELLED
        DownloadException.Kind.HTTP, DownloadException.Kind.IO -> FailureKind.DOWNLOAD
    }
    else -> FailureKind.OTHER
}
