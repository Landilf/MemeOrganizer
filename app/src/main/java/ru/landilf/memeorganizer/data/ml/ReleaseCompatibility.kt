package ru.landilf.memeorganizer.data.ml

import org.json.JSONObject

data class ReleaseCompatibility(
    val schemaVersion: String,
    val tag: String?,
    val assetName: String,
    val minVersion: Long,
    val maxVersion: Long?
) {
    fun supports(version: Long) = version >= minVersion && (maxVersion == null || version <= maxVersion)

    fun requireSupported(version: Long) {
        if (!supports(version)) throw IncompatibleModelException()
    }

    fun validateManifest(manifest: JSONObject) {
        require(manifest.getString("schema_version") == schemaVersion) { "Model schema differs from release metadata" }
        if (tag != null) require(manifest.getString("release_tag") == tag) { "Model tag differs from release metadata" }
        val range = manifest.getJSONObject("compatibility")
        val max = if (range.isNull("max_app_version_code")) null else range.getLong("max_app_version_code")
        require(range.getLong("min_app_version_code") == minVersion && max == maxVersion) {
            "Model compatibility differs from release metadata"
        }
    }

    companion object {
        fun parse(json: JSONObject, tag: String, archiveName: String): ReleaseCompatibility {
            val schema = json.getString("schema_version")
            require(schema in setOf("1.1.0", "1.2.0")) { "Unsupported compatibility schema" }
            val releaseTag = if (json.isNull("release_tag")) null else json.getString("release_tag")
            require(releaseTag == null || releaseTag == tag) { "Unexpected compatibility release tag" }
            val asset = json.getString("asset_name")
            require(asset == archiveName) { "Unexpected compatibility archive" }
            val min = json.getLong("min_app_version_code")
            val max = if (json.isNull("max_app_version_code")) null else json.getLong("max_app_version_code")
            require(min > 0 && (max == null || max >= min)) { "Invalid compatibility range" }
            return ReleaseCompatibility(schema, releaseTag, asset, min, max)
        }
    }
}
