package app.mcreatormobile.gradle

import app.mcreatormobile.generators.GeneratorDescriptor

enum class SetupStep { SYSTEM, JAVA, GRADLE, DEPENDENCIES, TEST_BUILD }

enum class StepStatus { READY, NOT_READY, UNAVAILABLE }

/** [detail] is a technical diagnostic (paths, versions, numbers) and intentionally not localized. */
data class StepResult(val step: SetupStep, val status: StepStatus, val detail: String)

data class SystemInfo(
    val abis: List<String>,
    val sdkInt: Int,
    val totalRamMb: Long,
    val freeStorageMb: Long,
)

/**
 * Reports the real state of the build environment for one generator. A step is READY only when the
 * runtime was executed successfully; the test build stays UNAVAILABLE until a build runner exists
 * and wrote the setup marker.
 */
class EnvironmentChecker(
    private val layout: RuntimeLayout,
    private val info: SystemInfo,
    private val java: JavaRuntimeManager,
    private val gradle: GradleDistManager,
    private val minRamMb: Long = 3000,
    private val minStorageMb: Long = 4096,
) {
    fun check(generator: GeneratorDescriptor): List<StepResult> {
        val system = checkSystem()
        val javaR = checkJava(generator)
        val gradleR = checkGradle(generator)
        val deps = checkDependencies(javaR, gradleR)
        val test = checkTestBuild(generator, javaR, gradleR, deps)
        return listOf(system, javaR, gradleR, deps, test)
    }

    private fun checkSystem(): StepResult {
        val expectedAbi = java.architecture?.androidAbi
        val abiMatches = expectedAbi != null && expectedAbi in info.abis
        val ok = abiMatches && info.sdkInt >= 30 && info.totalRamMb >= minRamMb && info.freeStorageMb >= minStorageMb
        val detail = "abi=${info.abis.joinToString(",")}, sdk=${info.sdkInt}, ram=${info.totalRamMb}MB" +
            "(min $minRamMb), free=${info.freeStorageMb}MB(min $minStorageMb)"
        return StepResult(SetupStep.SYSTEM, if (ok) StepStatus.READY else StepStatus.NOT_READY, detail)
    }

    private fun checkJava(g: GeneratorDescriptor): StepResult {
        val required = g.javaVersion
            ?: return StepResult(SetupStep.JAVA, StepStatus.UNAVAILABLE, "Java version for ${g.id} is not known")
        val i = java.inspect(required)
        val status = when (i.status) {
            JavaStatus.READY -> StepStatus.READY
            JavaStatus.NO_SOURCE, JavaStatus.UNSUPPORTED_DEVICE -> StepStatus.UNAVAILABLE
            else -> StepStatus.NOT_READY
        }
        return StepResult(SetupStep.JAVA, status, "java $required: ${i.detail}")
    }

    private fun checkGradle(g: GeneratorDescriptor): StepResult {
        val version = g.gradleVersion
            ?: return StepResult(SetupStep.GRADLE, StepStatus.UNAVAILABLE,
                "gradle version for ${g.id} comes from the generated project's wrapper and is not known yet")
        val i = gradle.inspect(version)
        return StepResult(SetupStep.GRADLE, if (i.verified) StepStatus.READY else StepStatus.NOT_READY, "gradle $version: ${i.detail}")
    }

    private fun checkDependencies(java: StepResult, gradle: StepResult): StepResult {
        val populated = layout.dependencyCache.list()?.isNotEmpty() == true
        val prerequisites = java.status == StepStatus.READY && gradle.status == StepStatus.READY
        return when {
            populated && prerequisites -> StepResult(SetupStep.DEPENDENCIES, StepStatus.READY, "cache at ${layout.dependencyCache.path}")
            !prerequisites -> StepResult(SetupStep.DEPENDENCIES, StepStatus.NOT_READY, "requires Java and Gradle first")
            else -> StepResult(SetupStep.DEPENDENCIES, StepStatus.NOT_READY, "cache empty: ${layout.dependencyCache.path}")
        }
    }

    private fun checkTestBuild(g: GeneratorDescriptor, java: StepResult, gradle: StepResult, deps: StepResult): StepResult {
        if (layout.setupMarker(g.id).isFile && listOf(java, gradle, deps).all { it.status == StepStatus.READY }) {
            return StepResult(SetupStep.TEST_BUILD, StepStatus.READY, "marker present")
        }
        return StepResult(SetupStep.TEST_BUILD, StepStatus.UNAVAILABLE,
            "no build runner is implemented in this version, so no test build has been run")
    }
}
