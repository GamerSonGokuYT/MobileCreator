package app.mcreatormobile.workspace.codegen


/** Everything a generator needs to know about the workspace and its target. */
data class GenContext(
    val modId: String,
    val modName: String,
    val packageName: String,
    val author: String,
    val description: String,
    val version: String,
    val license: String,
    val minecraftVersion: String,
    /** The generator's "build file version" (e.g. the NeoForge version). */
    val loaderVersion: String,
)

data class GenResult(
    /** Paths relative to the project directory. */
    val files: List<String>,
    /** Element name -> reason it produced no code. */
    val skipped: Map<String, String>,
    /** Texture files that are flat-colour placeholders because there is no texture editor yet. */
    val placeholderTextures: List<String>,
    /** False when no class index was available, so generated Java still lacks its import lines. */
    val importsApplied: Boolean = true,
    /** Class names the generated code uses that no import could be found for (class name -> files). These fail to compile. */
    val unresolved: Map<String, List<String>> = emptyMap(),
    /** Java files that name classes of another mod loader (file -> classes). A build with these cannot compile. */
    val loaderMixing: Map<String, List<String>> = emptyMap(),
    /** Element name -> warnings about code that was generated (e.g. a block script whose loop may never end). */
    val notes: Map<String, String> = emptyMap(),
    /** What writing the files into the project actually changed (null when generated without a project sync). */
    val sync: SyncStats? = null,
)

class CodeGenException(message: String) : Exception(message)

/** A template needs something the app cannot provide; the template is skipped and reported instead of failing the build. */
class UnsupportedFeatureException(message: String) : RuntimeException(message)

/** A generator imports another generator (e.g. an official one) that is not available in the plugin. */
class MissingGeneratorException(val missing: String, val requiredBy: String) :
    Exception("Generator '$requiredBy' needs generator '$missing', which is not part of the installed plugin")
