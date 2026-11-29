package com.omiyawaki.osrswiki.page

import android.net.Uri
import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import org.json.JSONArray
import org.json.JSONObject

object osrsArticleMediaUrlResolver {
    private val IMAGE_EXTENSIONS = setOf(
        "gif", "jpg", "jpeg", "png", "webp", "svg", "bmp", "tif", "tiff"
    )

    fun normalizedWikiUri(uri: Uri): Uri {
        val host = uri.host.orEmpty().lowercase()
        if (host == "appassets.androidplatform.net" || (uri.scheme == "app-assets" && host == "localhost")) {
            val path = uri.path.orEmpty().removePrefix("/assets")
            return uri.buildUpon()
                .scheme("https")
                .authority("oldschool.runescape.wiki")
                .path(path)
                .build()
        }
        return uri
    }

    fun isMediaFileUri(uri: Uri): Boolean = mediaFileUri(uri) != null

    fun mediaFileUri(uri: Uri): Uri? {
        val normalized = normalizedWikiUri(uri)
        val host = normalized.host.orEmpty().lowercase()
        if (host != "oldschool.runescape.wiki" && host != "runescape.wiki") {
            return null
        }
        val path = normalized.path.orEmpty()
        if (path.startsWith("/images/")) {
            return if (isImageFileName(path)) normalized else null
        }
        val title = wikiTitle(normalized) ?: return null
        val namespace = title.substringBefore(':', missingDelimiterValue = "")
            .replace('_', ' ')
            .lowercase()
        val isFileNamespace = namespace == "file" || namespace == "media" || namespace == "image"
        if (!isFileNamespace || !isImageFileName(title)) {
            return null
        }
        return normalized
    }

    fun fileTitle(uri: Uri): String? {
        val normalized = normalizedWikiUri(uri)
        wikiTitle(normalized)?.takeIf(::isImageFileName)?.let { title ->
            return if (title.contains(':')) {
                "File:" + title.substringAfter(':')
            } else {
                "File:$title"
            }
        }
        if (normalized.path.orEmpty().startsWith("/images/")) {
            val filename = originalFilename(normalized.path.orEmpty()) ?: return null
            return "File:${filename.replace('_', ' ')}"
        }
        return null
    }

    fun originalUri(uri: Uri): Uri {
        val normalized = normalizedWikiUri(uri)
        originalUriFromThumbPath(normalized)?.let { return it }
        fileTitle(normalized)?.let { title ->
            val filename = title.removePrefix("File:").replace(' ', '_')
            return Uri.parse("https://oldschool.runescape.wiki/wiki/Special:FilePath/$filename")
        }
        return normalized
    }

    fun wikiTitle(uri: Uri): String? {
        val path = uri.path.orEmpty()
        val raw = when {
            path.startsWith("/w/") && path.length > 3 -> path.substring(3)
            path.startsWith("/wiki/") && path.length > 6 -> path.substring(6)
            path == "/index.php" -> uri.getQueryParameter("title")
            else -> null
        } ?: return null
        return Uri.decode(raw).takeIf { it.isNotBlank() }
    }

    private fun isImageFileName(value: String): Boolean {
        val name = value.substringAfterLast('/')
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext in IMAGE_EXTENSIONS) {
            return true
        }
        return name.lowercase().contains(".svg.png")
    }

    private fun originalUriFromThumbPath(uri: Uri): Uri? {
        val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val thumbIndex = parts.indexOf("thumb")
        val imagesIndex = parts.indexOf("images")
        if (thumbIndex >= 0 && imagesIndex >= 0 && parts.size > thumbIndex + 3) {
            val rebuilt = parts.take(imagesIndex + 1) +
                listOf(parts[thumbIndex + 1], parts[thumbIndex + 2], parts[thumbIndex + 3])
            return uri.buildUpon()
                .encodedPath("/" + rebuilt.joinToString("/"))
                .clearQuery()
                .fragment(null)
                .build()
        }
        if (uri.path.orEmpty().startsWith("/images/")) {
            return uri
        }
        return null
    }

    private fun originalFilename(path: String): String? {
        val last = path.substringAfterLast('/').ifBlank { return null }
        var name = last.replace(Regex("""^\d+px-"""), "")
        if (name.lowercase().endsWith(".svg.png")) {
            name = name.dropLast(4)
        }
        return Uri.decode(name)
    }
}

@Parcelize
data class osrsArticleMediaItem(
    val thumbnailUrl: String,
    val originalUrl: String,
    val fileTitle: String,
    val caption: String
) : Parcelable {
    companion object {
        fun fromJson(json: JSONObject): osrsArticleMediaItem? {
            val thumbnail = json.optString("thumbnailUrl").ifBlank { json.optString("originalUrl") }
            if (thumbnail.isBlank()) {
                return null
            }
            val thumbnailUri = osrsArticleMediaUrlResolver.normalizedWikiUri(Uri.parse(thumbnail))
            val originalRaw = json.optString("originalUrl")
            val originalUri = if (originalRaw.isNotBlank()) {
                osrsArticleMediaUrlResolver.normalizedWikiUri(Uri.parse(originalRaw))
            } else {
                osrsArticleMediaUrlResolver.originalUri(thumbnailUri)
            }
            val fileTitle = json.optString("fileTitle").ifBlank {
                osrsArticleMediaUrlResolver.fileTitle(thumbnailUri).orEmpty()
            }
            return osrsArticleMediaItem(
                thumbnailUrl = thumbnailUri.toString(),
                originalUrl = originalUri.toString(),
                fileTitle = fileTitle,
                caption = json.optString("caption")
            )
        }
    }
}

@Parcelize
data class osrsArticleMediaViewerSession(
    val items: List<osrsArticleMediaItem>,
    val initialIndex: Int
) : Parcelable {
    companion object {
        fun parse(payload: String): osrsArticleMediaViewerSession? {
            val json = runCatching { JSONObject(payload) }.getOrNull() ?: return null
            val rawItems = json.optJSONArray("items") ?: JSONArray()
            val items = buildList {
                for (index in 0 until rawItems.length()) {
                    osrsArticleMediaItem.fromJson(rawItems.getJSONObject(index))?.let(::add)
                }
            }
            if (items.isEmpty()) {
                return null
            }
            val index = json.optInt("index", 0).coerceIn(0, items.lastIndex)
            return osrsArticleMediaViewerSession(items, index)
        }

        fun singleFile(uri: Uri): osrsArticleMediaViewerSession? {
            val media = osrsArticleMediaUrlResolver.mediaFileUri(uri) ?: return null
            val original = osrsArticleMediaUrlResolver.originalUri(media)
            val title = osrsArticleMediaUrlResolver.fileTitle(media).orEmpty()
            val item = osrsArticleMediaItem(
                thumbnailUrl = original.toString(),
                originalUrl = original.toString(),
                fileTitle = title,
                caption = title.removePrefix("File:")
            )
            return osrsArticleMediaViewerSession(listOf(item), 0)
        }
    }
}
