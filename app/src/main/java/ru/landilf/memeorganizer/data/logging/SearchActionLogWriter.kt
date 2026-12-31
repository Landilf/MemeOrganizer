package ru.landilf.memeorganizer.data.logging

import javax.inject.Inject
import org.json.JSONObject

class SearchActionLogWriter
internal constructor(private val write: suspend (String, JSONObject) -> Unit) {
    @Inject constructor(lightLog: LightLogStore) : this(lightLog::record)

    suspend fun record(
        searchId: String,
        actionType: String,
        impressionAtMs: Long,
        fileHash: String? = null,
        rank: Int? = null,
    ) {
        val payload =
            JSONObject()
                .put("search_id", searchId)
                .put("action_type", actionType)
                .put("time_since_impression_ms", System.currentTimeMillis() - impressionAtMs)
        if (fileHash != null) payload.put("file_hash", fileHash)
        if (rank != null) payload.put("rank", rank)
        write("search_action", payload)
    }
}
