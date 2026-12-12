package app.mcreatormobile.gradle

import java.io.InputStream

/** The only file that depends on org.tukaani:xz (Termux packages are compressed with xz). */
internal object XzSupport {
    fun open(input: InputStream): InputStream = org.tukaani.xz.XZInputStream(input)
}
