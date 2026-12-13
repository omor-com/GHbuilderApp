package com.example.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class PendingFolderSave(
    val tempFile: File,
    val fileName: String,
    val mimeType: String
)

class BlobDownloadBridge(
    private val context: Context,
    private val scope: CoroutineScope,
    private val preferences: AppPreferences,
    private val onFolderSelectionNeeded: (PendingFolderSave) -> Unit
) {

    private data class ActiveBlobDownload(
        val fileName: String,
        val mimeType: String,
        val tempFile: File,
        val outputStream: OutputStream
    )

    private val activeDownloads = ConcurrentHashMap<String, ActiveBlobDownload>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun beginDownload(id: String, rawFileName: String, rawMimeType: String) {
        val fileName = sanitizeFileName(rawFileName, rawMimeType)
        val mimeType = resolveSafeMimeType(fileName, rawMimeType)

        try {
            val dir = File(context.cacheDir, "pending_downloads").apply { mkdirs() }
            val tempFile = File(dir, "dl_${System.currentTimeMillis()}_$fileName")
            activeDownloads[id] = ActiveBlobDownload(
                fileName = fileName,
                mimeType = mimeType,
                tempFile = tempFile,
                outputStream = BufferedOutputStream(FileOutputStream(tempFile), 65536)
            )
            mainHandler.post {
                Toast.makeText(context, "Downloading $fileName…", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            mainHandler.post {
                Toast.makeText(context, "Download failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @JavascriptInterface
    fun appendChunk(id: String, base64Chunk: String) {
        val dl = activeDownloads[id] ?: return
        try {
            val bytes = Base64.decode(base64Chunk, Base64.DEFAULT)
            dl.outputStream.write(bytes)
        } catch (e: Exception) {
            failDownload(id, e.message ?: "Chunk write error")
        }
    }

    @JavascriptInterface
    fun finishDownload(id: String) {
        val dl = activeDownloads.remove(id) ?: return
        try {
            dl.outputStream.flush()
            dl.outputStream.close()
            routeCompletedTempFile(
                PendingFolderSave(
                    tempFile = dl.tempFile,
                    fileName = dl.fileName,
                    mimeType = dl.mimeType
                )
            )
        } catch (e: Exception) {
            dl.tempFile.delete()
            mainHandler.post {
                Toast.makeText(context, "Download failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @JavascriptInterface
    fun failDownload(id: String, reason: String) {
        val dl = activeDownloads.remove(id) ?: return
        try {
            dl.outputStream.close()
        } catch (_: Exception) {
        }
        dl.tempFile.delete()
        mainHandler.post {
            Toast.makeText(context, "Download error: $reason", Toast.LENGTH_SHORT).show()
        }
    }

    fun handleDataUriDownload(dataUrl: String, contentDisposition: String, mimeType: String) {
        val commaIdx = dataUrl.indexOf(',')
        if (commaIdx <= 0) return
        val header = dataUrl.substring(5, commaIdx)
        val payload = dataUrl.substring(commaIdx + 1)
        val isBase64 = header.contains(";base64", ignoreCase = true)
        val detectedMime = header.substringBefore(';').ifBlank { mimeType }.ifBlank { "application/octet-stream" }
        val guessedName = URLUtil.guessFileName("download", contentDisposition, detectedMime)
        val id = "data_${System.currentTimeMillis()}"

        try {
            val bytes = if (isBase64) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                Uri.decode(payload).toByteArray(Charsets.UTF_8)
            }
            beginDownload(id, guessedName, detectedMime)
            val dl = activeDownloads[id] ?: return
            dl.outputStream.write(bytes)
            finishDownload(id)
        } catch (e: Exception) {
            failDownload(id, e.message ?: "Invalid data download")
        }
    }

    fun downloadHttpFile(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String
    ) {
        scope.launch(Dispatchers.IO) {
            var tempFile: File? = null
            try {
                val initialName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Downloading $initialName…", Toast.LENGTH_SHORT).show()
                }

                var currentUrl = url
                var conn: HttpURLConnection
                var redirects = 0
                while (true) {
                    conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 20000
                        readTimeout = 30000
                        if (userAgent.isNotBlank()) setRequestProperty("User-Agent", userAgent)
                        val cookie = CookieManager.getInstance().getCookie(currentUrl)
                        if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
                    }
                    val code = conn.responseCode
                    if (code in 300..399 && redirects < 8) {
                        val loc = conn.getHeaderField("Location") ?: break
                        val resolved = URL(URL(currentUrl), loc).toString()
                        conn.disconnect()
                        currentUrl = resolved
                        redirects++
                    } else {
                        if (code !in 200..299) {
                            conn.disconnect()
                            throw java.io.IOException("Server returned HTTP $code")
                        }
                        break
                    }
                }

                val headerDisposition = conn.getHeaderField("Content-Disposition") ?: contentDisposition
                val headerMime = conn.contentType?.substringBefore(';')?.trim() ?: mimeType
                val extractedName = extractFileNameFromDisposition(headerDisposition)
                    ?: URLUtil.guessFileName(currentUrl, headerDisposition, headerMime)
                val resolvedName = sanitizeFileName(extractedName, headerMime)
                val safeMime = resolveSafeMimeType(resolvedName, headerMime)

                val dir = File(context.cacheDir, "pending_downloads").apply { mkdirs() }
                tempFile = File(dir, "dl_${System.currentTimeMillis()}_$resolvedName")

                conn.inputStream.use { input ->
                    BufferedOutputStream(FileOutputStream(tempFile), 65536).use { out ->
                        val buffer = ByteArray(16384)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                        }
                        out.flush()
                    }
                }
                conn.disconnect()

                routeCompletedTempFile(
                    PendingFolderSave(
                        tempFile = tempFile,
                        fileName = resolvedName,
                        mimeType = safeMime
                    )
                )
            } catch (e: Exception) {
                tempFile?.delete()
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        "Download failed: ${e.message ?: "Network error"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun routeCompletedTempFile(pending: PendingFolderSave) {
        scope.launch(Dispatchers.IO) {
            val savedTreeStr = preferences.getDownloadFolderUri()
            val savedTreeUri = savedTreeStr?.let { Uri.parse(it) }

            if (savedTreeUri != null && hasPersistedTreeWritePermission(savedTreeUri)) {
                val savedUri = writeFileToTreeUri(savedTreeUri, pending)
                if (savedUri != null) {
                    pending.tempFile.delete()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            "Saved ${pending.fileName}",
                            Toast.LENGTH_LONG
                        ).show()
                        NotificationHelper.showDownloadCompleteNotification(
                            context = context,
                            fileName = pending.fileName,
                            fileUri = savedUri,
                            mimeType = pending.mimeType
                        )
                    }
                    return@launch
                } else {
                    // Saved folder no longer accessible; clear and ask user again
                    preferences.setDownloadFolderUri(null)
                }
            }

            // First download (or folder no longer valid): prompt user to pick/create any folder
            withContext(Dispatchers.Main) {
                onFolderSelectionNeeded(pending)
            }
        }
    }

    fun savePendingToChosenFolder(treeUri: Uri, pending: PendingFolderSave, onDone: () -> Unit) {
        scope.launch(Dispatchers.IO) {
            try {
                val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (_: SecurityException) {
            }

            val savedUri = writeFileToTreeUri(treeUri, pending)
            if (savedUri != null) {
                preferences.setDownloadFolderUri(treeUri.toString())
                pending.tempFile.delete()
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        "Saved ${pending.fileName}. Future downloads will auto-save here.",
                        Toast.LENGTH_LONG
                    ).show()
                    NotificationHelper.showDownloadCompleteNotification(
                        context = context,
                        fileName = pending.fileName,
                        fileUri = savedUri,
                        mimeType = pending.mimeType
                    )
                    onDone()
                }
            } else {
                // Fallback to system Downloads if chosen tree refused write
                val fallbackUri = saveToMediaStoreDownloads(pending)
                pending.tempFile.delete()
                withContext(Dispatchers.Main) {
                    if (fallbackUri != null) {
                        Toast.makeText(
                            context,
                            "Saved ${pending.fileName} to Downloads",
                            Toast.LENGTH_LONG
                        ).show()
                        NotificationHelper.showDownloadCompleteNotification(
                            context = context,
                            fileName = pending.fileName,
                            fileUri = fallbackUri,
                            mimeType = pending.mimeType
                        )
                    } else {
                        Toast.makeText(context, "Could not save ${pending.fileName}", Toast.LENGTH_SHORT).show()
                    }
                    onDone()
                }
            }
        }
    }

    fun handleFolderPickerCancelled(pending: PendingFolderSave, onDone: () -> Unit) {
        scope.launch(Dispatchers.IO) {
            // Save to default Downloads so user doesn't lose the download, but keep folder unset so next time asks again
            val fallbackUri = saveToMediaStoreDownloads(pending)
            pending.tempFile.delete()
            withContext(Dispatchers.Main) {
                if (fallbackUri != null) {
                    Toast.makeText(
                        context,
                        "Saved ${pending.fileName} to Downloads",
                        Toast.LENGTH_LONG
                    ).show()
                    NotificationHelper.showDownloadCompleteNotification(
                        context = context,
                        fileName = pending.fileName,
                        fileUri = fallbackUri,
                        mimeType = pending.mimeType
                    )
                } else {
                    Toast.makeText(
                        context,
                        "Folder not selected. Download cancelled.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                onDone()
            }
        }
    }

    private fun hasPersistedTreeWritePermission(treeUri: Uri): Boolean {
        return context.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == treeUri && perm.isWritePermission
        }
    }

    private fun writeFileToTreeUri(treeUri: Uri, pending: PendingFolderSave): Uri? {
        return try {
            val resolver = context.contentResolver
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val createdUri = DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                pending.mimeType,
                pending.fileName
            ) ?: return null

            resolver.openOutputStream(createdUri)?.use { out ->
                pending.tempFile.inputStream().use { input ->
                    input.copyTo(out, bufferSize = 65536)
                }
            } ?: return null

            createdUri
        } catch (_: Exception) {
            null
        }
    }

    private fun saveToMediaStoreDownloads(pending: PendingFolderSave): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, pending.fileName)
                put(MediaStore.Downloads.MIME_TYPE, pending.mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                pending.tempFile.inputStream().use { input ->
                    input.copyTo(out, bufferSize = 65536)
                }
            }
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            uri
        } catch (_: Exception) {
            null
        }
    }

    fun releaseAll() {
        activeDownloads.keys.toList().forEach { id ->
            failDownload(id, "Cancelled")
        }
    }

    private fun resolveSafeMimeType(fileName: String, rawMime: String): String {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".apk") -> "application/vnd.android.package-archive"
            lower.endsWith(".aab") || lower.endsWith(".apks") || lower.endsWith(".xapk") ->
                "application/octet-stream"
            lower.endsWith(".zip") -> "application/zip"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".pdf") -> "application/pdf"
            rawMime.isNotBlank() -> rawMime
            else -> "application/octet-stream"
        }
    }

    private fun extractFileNameFromDisposition(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        val utf8Match = Regex("filename\\*=\\s*(?:UTF-8|utf-8)''([^;\\r\\n]+)")
            .find(disposition)?.groupValues?.getOrNull(1)
        if (!utf8Match.isNullOrBlank()) {
            return Uri.decode(utf8Match.trim().trim('"', '\''))
        }
        val plainMatch = Regex("filename\\s*=\\s*\"?([^\";\\r\\n]+)\"?")
            .find(disposition)?.groupValues?.getOrNull(1)
        return plainMatch?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun sanitizeFileName(raw: String, mimeType: String): String {
        val cleaned = raw
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
            .replace(Regex("[\\r\\n\"<>|:*?]"), "_")
        if (cleaned.isNotBlank() && cleaned != "download" && cleaned != "blob") {
            return cleaned
        }
        val ext = when {
            mimeType.contains("android.package-archive") -> ".apk"
            mimeType.contains("zip") -> ".zip"
            else -> ".bin"
        }
        return "ghbuilder_${System.currentTimeMillis()}$ext"
    }

    companion object {
        const val BRIDGE_NAME = "GHDownloadBridge"

        // Hooks <a download> & anchor clicks for blob/data links so downloads ALWAYS trigger reliably
        const val ANCHOR_HOOK_JS = """
            (function() {
              if (window.__ghAnchorHooked) return;
              window.__ghAnchorHooked = true;
              window.__ghDownloadNames = window.__ghDownloadNames || {};
              window.__ghHandledBlobs = window.__ghHandledBlobs || {};
              var origRevoke = URL.revokeObjectURL;
              URL.revokeObjectURL = function(u) {
                setTimeout(function() {
                  try { origRevoke.call(URL, u); } catch (e) {}
                }, 60000);
              };

              function startBlobBridge(href, name) {
                if (!href || window.__ghHandledBlobs[href]) return false;
                if (href.indexOf('blob:') !== 0 && href.indexOf('data:') !== 0) return false;
                window.__ghHandledBlobs[href] = true;
                setTimeout(function() { delete window.__ghHandledBlobs[href]; }, 15000);
                if (href.indexOf('data:') === 0) {
                  var comma = href.indexOf(',');
                  var header = comma > 5 ? href.substring(5, comma) : '';
                  var mime = header.split(';')[0] || 'application/octet-stream';
                  var id = 'data_' + Date.now();
                  var payload = href.substring(comma + 1);
                  var isB64 = header.toLowerCase().indexOf(';base64') !== -1;
                  var b64 = isB64 ? payload : btoa(unescape(encodeURIComponent(decodeURIComponent(payload))));
                  window.$BRIDGE_NAME.beginDownload(id, name || 'download', mime);
                  var CHUNK = 196608;
                  for (var i = 0; i < b64.length; i += CHUNK) {
                    window.$BRIDGE_NAME.appendChunk(id, b64.substring(i, Math.min(i + CHUNK, b64.length)));
                  }
                  window.$BRIDGE_NAME.finishDownload(id);
                  return true;
                }
                var id = 'dl_' + Date.now() + '_' + Math.random().toString(36).slice(2);
                fetch(href)
                  .then(function(res) {
                    if (!res.ok) throw new Error('HTTP ' + res.status);
                    return res.blob();
                  })
                  .then(function(blob) {
                    return blob.arrayBuffer().then(function(buf) {
                      var mime = blob.type || 'application/octet-stream';
                      window.$BRIDGE_NAME.beginDownload(id, name || 'download', mime);
                      var bytes = new Uint8Array(buf);
                      var CHUNK = 196608;
                      for (var offset = 0; offset < bytes.length; offset += CHUNK) {
                        var slice = bytes.subarray(offset, Math.min(offset + CHUNK, bytes.length));
                        var binary = '';
                        for (var i = 0; i < slice.length; i += 8192) {
                          binary += String.fromCharCode.apply(null, slice.subarray(i, i + 8192));
                        }
                        window.$BRIDGE_NAME.appendChunk(id, btoa(binary));
                      }
                      window.$BRIDGE_NAME.finishDownload(id);
                    });
                  })
                  .catch(function(err) {
                    window.$BRIDGE_NAME.failDownload(id, String(err));
                  });
                return true;
              }

              window.__ghStartBlobBridge = startBlobBridge;

              var origClick = HTMLAnchorElement.prototype.click;
              HTMLAnchorElement.prototype.click = function() {
                try {
                  if (this.href && this.download) {
                    window.__ghDownloadNames[this.href] = this.download;
                  }
                  if (this.href && (this.href.indexOf('blob:') === 0 || this.href.indexOf('data:') === 0)) {
                    if (startBlobBridge(this.href, this.download || this.getAttribute('download') || '')) {
                      return;
                    }
                  }
                } catch (e) {}
                return origClick.apply(this, arguments);
              };

              document.addEventListener('click', function(e) {
                try {
                  var a = e.target && e.target.closest ? e.target.closest('a') : null;
                  if (!a || !a.href) return;
                  var dlName = a.download || a.getAttribute('download') || '';
                  if (dlName) {
                    window.__ghDownloadNames[a.href] = dlName;
                  }
                  if (a.href.indexOf('blob:') === 0 || a.href.indexOf('data:') === 0) {
                    if (startBlobBridge(a.href, dlName)) {
                      e.preventDefault();
                    }
                  }
                } catch (err) {}
              }, true);
            })();
        """

        fun buildBlobFetchJs(blobUrl: String, fallbackName: String, mimeType: String): String {
            val safeUrl = escapeJsString(blobUrl)
            val safeFallback = escapeJsString(fallbackName)
            val safeMime = escapeJsString(mimeType)
            return """
                (function() {
                  var blobUrl = "$safeUrl";
                  if (window.__ghHandledBlobs && window.__ghHandledBlobs[blobUrl]) return;
                  var fileName = (window.__ghDownloadNames && window.__ghDownloadNames[blobUrl]) || "";
                  if (!fileName) {
                    try {
                      var anchors = document.querySelectorAll('a[download]');
                      for (var j = 0; j < anchors.length; j++) {
                        if (anchors[j].href === blobUrl && anchors[j].getAttribute('download')) {
                          fileName = anchors[j].getAttribute('download');
                          break;
                        }
                      }
                    } catch (e) {}
                  }
                  if (!fileName) fileName = "$safeFallback";
                  if (window.__ghStartBlobBridge) {
                    window.__ghStartBlobBridge(blobUrl, fileName);
                  } else {
                    var id = "dl_" + Date.now() + "_" + Math.random().toString(36).slice(2);
                    fetch(blobUrl)
                      .then(function(res) { return res.blob(); })
                      .then(function(blob) {
                        return blob.arrayBuffer().then(function(buf) {
                          var mime = blob.type || "$safeMime" || "application/octet-stream";
                          window.$BRIDGE_NAME.beginDownload(id, fileName, mime);
                          var bytes = new Uint8Array(buf);
                          var CHUNK = 196608;
                          for (var offset = 0; offset < bytes.length; offset += CHUNK) {
                            var slice = bytes.subarray(offset, Math.min(offset + CHUNK, bytes.length));
                            var binary = "";
                            for (var i = 0; i < slice.length; i += 8192) {
                              binary += String.fromCharCode.apply(null, slice.subarray(i, i + 8192));
                            }
                            window.$BRIDGE_NAME.appendChunk(id, btoa(binary));
                          }
                          window.$BRIDGE_NAME.finishDownload(id);
                        });
                      })
                      .catch(function(err) {
                        window.$BRIDGE_NAME.failDownload(id, String(err));
                      });
                  }
                })();
            """.trimIndent()
        }

        private fun escapeJsString(value: String): String =
            value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
    }
}
