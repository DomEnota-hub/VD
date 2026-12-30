package com.domenota.arcanum.database

import java.net.URI

enum class UrlReplacementMode { HOST, PATH_PREFIX }

/** Match the selected host exactly, ignoring only DNS case. Keep the raw URL suffix. */
data class MaterialUrlReplacement(
    val host: String,
    val oldPath: String = "",
    val replacement: String,
    val mode: UrlReplacementMode = UrlReplacementMode.HOST,
) {
    fun isValid(): Boolean {
        if (!isDnsHost(host)) return false
        return when (mode) {
            UrlReplacementMode.HOST -> isDnsHost(replacement) && !host.equals(replacement, ignoreCase = true)
            UrlReplacementMode.PATH_PREFIX ->
                isPathPrefix(oldPath) && isPathPrefix(replacement) && oldPath != replacement
        }
    }

    fun replace(raw: String): String? {
        if (!isValid() || raw.isBlank() || raw != raw.trim() || raw.length > 2048) return null
        val scheme = webScheme.find(raw)?.value.orEmpty()
        val parsed = parseWeb(raw, scheme) ?: return null
        val currentHost = parsed.host ?: return null
        if (!currentHost.equals(host, ignoreCase = true)) return null
        val authority = parsed.rawAuthority ?: return null
        if (!authority.startsWith(currentHost, ignoreCase = true)) return null
        val pathStart = scheme.length + authority.length
        val url = when (mode) {
            UrlReplacementMode.HOST -> scheme + replacement + raw.substring(scheme.length + currentHost.length)
            UrlReplacementMode.PATH_PREFIX -> {
                val path = parsed.rawPath.orEmpty()
                if (!path.startsWith(oldPath)) return null
                // Match complete path components, so /old does not match /older or an ID.
                if (!oldPath.endsWith('/') && path.length > oldPath.length && path[oldPath.length] != '/') return null
                replacementJoin(raw, pathStart)
            }
        }
        if (url.length > 2048 || url == raw || parseWeb(url, scheme) == null) return null
        return url
    }

    private fun replacementJoin(raw: String, pathStart: Int): String {
        val tail = raw.substring(pathStart + oldPath.length)
        val separator = if (oldPath.endsWith('/') && !replacement.endsWith('/') &&
            tail.isNotEmpty() && tail.first() !in "/?#") "/" else ""
        return raw.substring(0, pathStart) + replacement + separator +
            if (replacement.endsWith('/') && tail.startsWith('/')) tail.drop(1) else tail
    }
}

data class MaterialUrlChange(val id: String, val before: String, val after: String)

private val webScheme = Regex("^https?://", RegexOption.IGNORE_CASE)
private val dnsLabel = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")

private fun isDnsHost(value: String): Boolean =
    value.length in 1..253 && value.removeSuffix(".").split('.').all(dnsLabel::matches) &&
        runCatching { URI("https://$value").host == value }.getOrDefault(false)

private fun parseWeb(raw: String, scheme: String): URI? {
    if (raw.startsWith("//") || raw.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
    if (scheme.isEmpty() && Regex("^[A-Za-z][A-Za-z0-9+.-]*://").containsMatchIn(raw)) return null
    val parsed = runCatching { URI(if (scheme.isEmpty()) "https://$raw" else raw) }.getOrNull() ?: return null
    return parsed.takeIf { it.host != null && it.rawUserInfo == null && it.port in -1..65535 }
}

private fun isPathPrefix(value: String): Boolean =
    value.length in 1..2048 && value.startsWith('/') && !value.startsWith("//") &&
        runCatching { URI("https://example.invalid$value").rawPath == value }.getOrDefault(false)
