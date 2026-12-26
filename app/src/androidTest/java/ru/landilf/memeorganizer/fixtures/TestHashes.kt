package ru.landilf.memeorganizer.fixtures

import java.security.MessageDigest

internal fun ByteArray.sha256Hex(): String =
    MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }
