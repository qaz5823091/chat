package cc.cppdesigns.ripples.domain.model

/** How the user chose to bring a model into the app. */
enum class ImportMode {
    /** Copy the bundle into the app's private storage (fast mmap load, survives source deletion). */
    COPY_INTO_APP,

    /** Keep the user's files where they are; only a transient loadable copy is cached. */
    REFERENCE_IN_PLACE,
}

/**
 * A model bundle available to the app. A Kokoro bundle is a folder containing:
 *   model.onnx, config.json, and voices/<voiceId>.bin (float32 style vectors).
 *
 * [modelPath]/[configPath]/[voicesDir] are always locally loadable file paths
 * (for REFERENCE_IN_PLACE, the large model is cached transiently — see repository).
 */
data class ImportedModel(
    val id: String,
    val displayName: String,
    val mode: ImportMode,
    val modelPath: String,
    val configPath: String,
    val voicesDir: String,
    val sizeBytes: Long,
)
