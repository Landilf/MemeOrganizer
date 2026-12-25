package ru.landilf.memeorganizer.data.ml

import org.json.JSONObject

data class ReleaseCompatibility(
    val schemaVersion: String,
    val tag: String,
    val assetName: String,
    val minVersion: Long,
    val maxVersion: Long?,
) {
    fun supports(version: Long) =
        version >= minVersion && (maxVersion == null || version <= maxVersion)

    fun requireSupported(version: Long) {
        if (!supports(version)) throw IncompatibleModelException()
    }

    fun toJson(): JSONObject =
        JSONObject()
            .put("schema_version", schemaVersion)
            .put("release_tag", tag)
            .put("asset_name", assetName)
            .put("min_app_version_code", minVersion)
            .put("max_app_version_code", maxVersion ?: JSONObject.NULL)

    companion object {
        fun parse(json: JSONObject, tag: String, archiveName: String): ReleaseCompatibility {
            val schema = json.getString("schema_version")
            require(schema == "0.1.0" || schema == "1.0.0") { "Unsupported compatibility schema" }
            val releaseTag = json.getString("release_tag")
            require(releaseTag == tag) { "Unexpected compatibility release tag" }
            val asset = json.getString("asset_name")
            require(asset == archiveName) { "Unexpected compatibility archive" }
            val min = json.getLong("min_app_version_code")
            val max =
                if (json.isNull("max_app_version_code")) null
                else json.getLong("max_app_version_code")
            require(min > 0 && (max == null || max >= min)) { "Invalid compatibility range" }
            return ReleaseCompatibility(schema, releaseTag, asset, min, max)
        }
    }
}
