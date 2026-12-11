package com.amyrmo.ddl.data

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.amyrmo.ddl.R
import com.amyrmo.ddl.util.FileNames
import java.io.File

/** Where a finished file ended up. */
data class PublishedFile(
    val uri: Uri,
    val path: String?,
    val name: String,
    val mime: String,
    val size: Long
)

/**
 * Moves a finished download from the private work dir into shared storage.
 *
 * v1.0.0 let yt-dlp write straight into /sdcard/Download/D_DL with plain
 * File paths. That failed on Android 8-9 (WRITE_EXTERNAL_STORAGE was
 * declared but never requested at runtime) and on Android 10 (no
 * requestLegacyExternalStorage), and the file was not owned by MediaStore.
 * Now: API 29+ -> MediaStore.Downloads (no permission needed); API 26-28 ->
 * File copy after the runtime permission; or a user-picked SAF folder.
 */
object MediaPublisher {

    const val AUTHORITY = "com.amyrmo.ddl.fileprovider"

    fun mimeFor(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "3gp" -> "video/3gpp"
            "avi" -> "video/x-msvideo"
            "ts", "m2ts" -> "video/mp2t"
            "flv" -> "video/x-flv"
            "wmv" -> "video/x-ms-wmv"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "opus", "ogg", "oga" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    /**
     * Serialises picking a free name and creating the file under it, so two
     * downloads with the same title finishing together can't both take
     * "Title.ext". Only the name pick + create is inside; the copy is not.
     */
    private val nameLock = Any()

    /**
     * Publishes [file] (named "Title.ext" by yt-dlp) into the user's folder.
     * When that name is taken the file becomes "Title (2).ext",
     * "Title (3).ext"… ([FileNames.unique]); nothing is ever overwritten.
     */
    fun publish(
        context: Context,
        file: File,
        folderName: String,
        treeUri: String
    ): PublishedFile {
        if (treeUri.isNotBlank()) {
            runCatching { return publishToTree(context, file, Uri.parse(treeUri)) }
            // The SAF grant can be revoked; fall back to Download/<folder>.
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            publishToMediaStore(context, file, folderName)
        } else {
            publishLegacy(context, file, folderName)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun publishToMediaStore(context: Context, file: File, folderName: String): PublishedFile {
        val resolver = context.contentResolver
        val mime = mimeFor(file.name)
        val size = file.length()
        val relative = Environment.DIRECTORY_DOWNLOADS + "/" + folderName
        val uri = synchronized(nameLock) {
            // MediaProvider would rename a clash itself ("Title (1).ext"),
            // but only after the fact and with its own numbering; pick the
            // name here so it is "Title (2).ext" and the record knows it.
            val name = FileNames.unique(file.name) { mediaStoreNameTaken(context, relative, folderName, it) }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore insert failed")
        }
        val values = ContentValues()
        try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out, 256 * 1024) }
            } ?: throw IllegalStateException("Cannot open output")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        var name = file.name
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) name = c.getString(0) ?: name
        }
        @Suppress("DEPRECATION")
        val path = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "$folderName/$name"
        ).absolutePath
        file.delete()
        return PublishedFile(uri, path, name, mime, size)
    }

    /**
     * True when Download/<folder>/[name] exists: a MediaStore row in that
     * folder (pending ones included — another download being copied right
     * now) or a file on disk. Names are compared ignoring case. Without a
     * storage permission MediaStore only lists this app's own files, so
     * the disk check covers what it can see; for anything else
     * MediaProvider's own clash handling still prevents an overwrite.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun mediaStoreNameTaken(context: Context, relative: String, folderName: String, name: String): Boolean {
        @Suppress("DEPRECATION")
        val onDisk = runCatching {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "$folderName/$name").exists()
        }.getOrDefault(false)
        if (onDisk) return true
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} IN (?, ?) AND " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? COLLATE NOCASE"
        val args = arrayOf("$relative/", relative, name)
        return runCatching {
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bundle = android.os.Bundle().apply {
                    putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                    putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                    putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
                }
                context.contentResolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), bundle, null)
            } else {
                context.contentResolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), selection, args, null)
            }
            cursor?.use { it.count > 0 } ?: false
        }.getOrDefault(false)
    }

    private fun publishLegacy(context: Context, file: File, folderName: String): PublishedFile {
        val mime = mimeFor(file.name)
        val size = file.length()
        // [t] was reserved empty by reserveTarget: replace it with the file.
        fun place(t: File) {
            if (!file.renameTo(t)) {
                file.copyTo(t, overwrite = true)
                file.delete()
            }
        }
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), folderName)
        var reserved: File? = null
        val target = try {
            dir.mkdirs()
            if (!dir.canWrite()) throw SecurityException("no write access")
            reserveTarget(dir, file.name).also { reserved = it; place(it) }
        } catch (e: Exception) {
            // Don't leave the empty placeholder behind.
            reserved?.takeIf { it.length() == 0L }?.delete()
            // Permission denied on Android 8-9: keep the file in the app's
            // own external folder so the download is not lost.
            val own = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), folderName)
            own.mkdirs()
            reserveTarget(own, file.name).also { place(it) }
        }
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(mime), null)
        val uri = FileProvider.getUriForFile(context, AUTHORITY, target)
        return PublishedFile(uri, target.absolutePath, target.name, mime, size)
    }

    private fun publishToTree(context: Context, file: File, tree: Uri): PublishedFile {
        val dir = DocumentFile.fromTreeUri(context, tree) ?: throw IllegalStateException("bad tree")
        if (!dir.canWrite()) throw SecurityException("tree not writable")
        val mime = mimeFor(file.name)
        val size = file.length()
        // Full name + octet-stream: the provider keeps the name exactly.
        // 1.2.0 passed the name without its extension and let the provider
        // add one from the MIME type, which gave M4A files no extension on
        // Android 8-9 (no "audio/mp4" mapping) and renamed .opus to .ogg.
        // A SAF provider either renames a clash itself or fails; pick a free
        // name from the folder listing first ("Title (2).ext").
        val doc = synchronized(nameLock) {
            val existing = dir.listFiles().mapNotNull { it.name }
            val name = FileNames.uniqueAmong(file.name, existing)
            dir.createFile("application/octet-stream", name)
                ?: throw IllegalStateException("createFile failed")
        }
        try {
            context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                file.inputStream().use { it.copyTo(out, 256 * 1024) }
            } ?: throw IllegalStateException("Cannot open output")
        } catch (e: Exception) {
            // Do not leave a half-written file behind before the fallback.
            runCatching { doc.delete() }
            throw e
        }
        file.delete()
        return PublishedFile(doc.uri, null, doc.name ?: file.name, mime, size)
    }

    /**
     * A free "Title.ext" / "Title (2).ext" in [dir], created empty right
     * away (inside [nameLock]) so a second download can't pick it too.
     */
    private fun reserveTarget(dir: File, name: String): File = synchronized(nameLock) {
        var target: File
        while (true) {
            target = File(dir, FileNames.unique(name) { File(dir, it).exists() })
            if (target.createNewFile()) break
        }
        target
    }

    /** A readable Uri for a history row: the stored content Uri, else a FileProvider Uri for the path. */
    fun uriFor(context: Context, record: DownloadRecord): Uri? {
        record.mediaUri?.let { return Uri.parse(it) }
        val path = record.filePath ?: return null
        val f = File(path)
        if (!f.isFile) return null
        return try {
            FileProvider.getUriForFile(context, AUTHORITY, f)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** True when the published file is still there. Call off the main thread. */
    fun exists(context: Context, record: DownloadRecord): Boolean {
        val uri = record.mediaUri
        if (uri != null) {
            return try {
                context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
            } catch (_: Exception) {
                false
            }
        }
        return record.filePath?.let { File(it).isFile } == true
    }

    /** Removes a file [publish] just wrote (download cancelled meanwhile). */
    fun deletePublished(context: Context, published: PublishedFile) {
        runCatching {
            delete(
                context,
                DownloadRecord(
                    id = "", url = "", title = published.name, thumbnailUrl = null, durationSec = 0,
                    formatLabel = "", filePath = published.path, fileSizeBytes = 0, status = "",
                    createdAt = 0, mediaUri = published.uri.toString()
                )
            )
        }
    }

    fun delete(context: Context, record: DownloadRecord): Boolean {
        var ok = false
        record.mediaUri?.let { s ->
            val uri = Uri.parse(s)
            ok = try {
                if (uri.authority == AUTHORITY) {
                    false
                } else if (uri.authority == MediaStore.AUTHORITY) {
                    context.contentResolver.delete(uri, null, null) > 0
                } else {
                    DocumentFile.fromSingleUri(context, uri)?.delete() == true
                }
            } catch (_: Exception) {
                false
            }
        }
        if (!ok) {
            ok = record.filePath?.let { runCatching { File(it).delete() }.getOrDefault(false) } == true
        }
        return ok
    }

    fun mimeOf(context: Context, record: DownloadRecord): String =
        record.mimeType
            ?: record.filePath?.let { mimeFor(it) }
            ?: record.mediaUri?.let { context.contentResolver.getType(Uri.parse(it)) }
            ?: "*/*"

    /** Opens with another app. v1.0.0 crashed with no app for the type. */
    fun openWith(context: Context, record: DownloadRecord) {
        val uri = uriFor(context, record) ?: return toast(context, R.string.file_missing)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeOf(context, record))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            toast(context, R.string.no_app_to_open)
        }
    }

    fun share(context: Context, record: DownloadRecord) {
        val uri = uriFor(context, record) ?: return toast(context, R.string.file_missing)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeOf(context, record)
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, record.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            toast(context, R.string.no_app_to_open)
        }
    }

    private fun toast(context: Context, res: Int) {
        Toast.makeText(context, res, Toast.LENGTH_SHORT).show()
    }
}
