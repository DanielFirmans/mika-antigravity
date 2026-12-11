package com.wangzan101.mika.localai

/** Curated offline GGUF model catalog sized cleanly for ARM64 Android devices. */
data class LocalModelSpec(
    val id: String,
    val name: String,
    val family: String,
    val sizeBytes: Long,
    val sizeLabel: String,
    val recommended: Boolean,
    val fileName: String,
    val url: String,
    val contextTokens: Int = 4096,
)

object LocalAiCatalog {
    val models: List<LocalModelSpec> = listOf(
        LocalModelSpec(
            id = "qwen2.5-3b-q4",
            name = "Qwen 2.5 3B Instruct (Q4_K_M)",
            family = "Qwen 2.5",
            sizeBytes = 2_104_932_768L,
            sizeLabel = "2.1 GB",
            recommended = true,
            fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
            url = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
            contextTokens = 4096,
        ),
        LocalModelSpec(
            id = "qwen2.5-1.5b-q4",
            name = "Qwen 2.5 1.5B Instruct (Q4_K_M)",
            family = "Qwen 2.5",
            sizeBytes = 1_117_320_736L,
            sizeLabel = "1.1 GB",
            recommended = false,
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            contextTokens = 4096,
        ),
        LocalModelSpec(
            id = "gemma-3-1b-q4",
            name = "Gemma 3 1B Instruct (Q4_K_M)",
            family = "Gemma 3",
            sizeBytes = 806_058_496L,
            sizeLabel = "806 MB",
            recommended = false,
            fileName = "google_gemma-3-1b-it-Q4_K_M.gguf",
            url = "https://huggingface.co/bartowski/google_gemma-3-1b-it-GGUF/resolve/main/google_gemma-3-1b-it-Q4_K_M.gguf",
            contextTokens = 4096,
        ),
        LocalModelSpec(
            id = "gemma-3-4b-q4",
            name = "Gemma 3 4B Instruct (Q4_K_M)",
            family = "Gemma 3",
            sizeBytes = 2_489_758_112L,
            sizeLabel = "2.5 GB",
            recommended = false,
            fileName = "google_gemma-3-4b-it-Q4_K_M.gguf",
            url = "https://huggingface.co/bartowski/google_gemma-3-4b-it-GGUF/resolve/main/google_gemma-3-4b-it-Q4_K_M.gguf",
            contextTokens = 4096,
        ),
    )

    fun byId(id: String): LocalModelSpec? = models.firstOrNull { it.id == id }

    /** Every valid GGUF binary starts with the ASCII magic header `GGUF`. */
    fun isValidGgufHeader(header: ByteArray): Boolean =
        header.size >= 4 &&
            header[0] == 0x47.toByte() &&
            header[1] == 0x47.toByte() &&
            header[2] == 0x55.toByte() &&
            header[3] == 0x46.toByte()
}
