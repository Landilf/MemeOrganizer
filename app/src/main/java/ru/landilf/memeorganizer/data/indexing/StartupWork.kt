package ru.landilf.memeorganizer.data.indexing

internal enum class StartupWork {
    ScheduleMissing,
    Replace,
    Keep,
}

internal fun startupWork(
    exists: Boolean,
    staleRun: Boolean,
    queued: Boolean,
    workAttempts: Int,
    processingFailures: Int,
): StartupWork =
    when {
        !exists -> StartupWork.ScheduleMissing
        staleRun -> StartupWork.Replace
        queued && workAttempts > processingFailures -> StartupWork.Replace
        else -> StartupWork.Keep
    }
