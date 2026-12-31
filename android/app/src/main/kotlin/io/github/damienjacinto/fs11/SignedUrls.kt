package io.github.damienjacinto.fs11

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource

/**
 * Vidzy signs the address of its main playlist only (?s=TOKEN&e=EXPIRY&i=…), yet
 * refuses any other request without that signature. This adds it to them: all
 * that the address has, since Vidzy adds to it at times.
 */
@UnstableApi
class SignedUrls(playlist: String) : ResolvingDataSource.Resolver {
    private val host: String?
    private val signature: Map<String, String>

    init {
        val uri = Uri.parse(playlist)
        host = uri.host
        signature = uri.queryParameterNames.mapNotNull { key -> uri.getQueryParameter(key)?.let { key to it } }.toMap()
    }

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val uri = dataSpec.uri
        if (uri.host != host) return dataSpec
        val missing = signature.filterKeys { uri.getQueryParameter(it) == null }
        if (missing.isEmpty()) return dataSpec
        val signed = uri.buildUpon()
        for ((key, value) in missing) signed.appendQueryParameter(key, value)
        return dataSpec.withUri(signed.build())
    }
}
