package ru.landilf.memeorganizer.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.domain.repository.SharePreferences
import ru.landilf.memeorganizer.domain.repository.ShareUsageRepository

private const val VISIBLE_PREFIX = "visible:"
private const val ACTION_PREFIX = "action:"
private const val TYPES_PREFIX = "types:"
private val Context.shareUsage by preferencesDataStore("share_usage")

class ShareUsageStore @Inject constructor(@param:ApplicationContext private val context: Context) :
    ShareUsageRepository {
    override suspend fun preferences(): SharePreferences {
        val visibility = mutableMapOf<String, Boolean>()
        val counts = mutableMapOf<String, Long>()
        val types = mutableMapOf<String, Set<MemeMediaType>>()
        for ((key, value) in context.shareUsage.data.first().asMap()) {
            if (key.name.startsWith(ACTION_PREFIX) && value is String) {
                // Preserve earlier package-wide hides and explicitly selected activities.
                val name = key.name.removePrefix(ACTION_PREFIX)
                if (value.isEmpty()) visibility[name] = false
                else visibility.putIfAbsent("$name/$value", true)
            }
            if (key.name.startsWith(VISIBLE_PREFIX) && value is Boolean) {
                visibility[key.name.removePrefix(VISIBLE_PREFIX)] = value
            }
            if (value is Long) counts[key.name] = value
            if (key.name.startsWith(TYPES_PREFIX) && value is Set<*>) {
                types[key.name.removePrefix(TYPES_PREFIX)] =
                    MemeMediaType.entries.filterTo(mutableSetOf()) { it.name in value }
            }
        }
        return SharePreferences(visibility, counts, types)
    }

    override suspend fun saveFileTypes(packageName: String, types: Set<MemeMediaType>) {
        // An empty selection explicitly overrides Telegram's GIF default.
        context.shareUsage.edit {
            it[stringSetPreferencesKey(TYPES_PREFIX + packageName)] =
                types.map { type -> type.name }.toSet()
        }
    }

    override suspend fun setActionVisible(action: String, visible: Boolean) {
        context.shareUsage.edit { it[booleanPreferencesKey(VISIBLE_PREFIX + action)] = visible }
    }

    override suspend fun record(packageName: String) {
        val key = longPreferencesKey(packageName)
        try {
            context.shareUsage.edit { values -> values[key] = (values[key] ?: 0L) + 1 }
        } catch (error: IOException) {
            AppLogger.app { "media.share.usage.write.failed type=${error.javaClass.simpleName}" }
        }
    }
}
