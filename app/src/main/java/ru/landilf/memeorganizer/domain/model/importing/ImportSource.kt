package ru.landilf.memeorganizer.domain.model.importing

/** Opaque identifier supplied by the platform's file picker. */
data class ImportSource(val identifier: String)

data class Original(val source: String, val hash: String)
