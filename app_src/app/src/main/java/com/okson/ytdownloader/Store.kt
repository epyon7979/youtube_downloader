package com.okson.ytdownloader

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** 저장 폴더. 사용자가 고른 폴더가 없으면 MP3는 Music/YT, MP4는 Movies/YT에 저장한다. */
object Store {
    private const val TAG = "Store"
    private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    class FolderLost(cause: Throwable? = null) : IOException("저장 폴더에 접근할 수 없음", cause)

    fun defaultFolder(format: Format) = if (format == Format.MP3) "Music/YT" else "Movies/YT"

    fun keepAccess(context: Context, tree: Uri, old: Uri?) {
        context.contentResolver.takePersistableUriPermission(tree, ACCESS)
        if (old != null && old != tree && !MusicStore.get(context).usesFolder(old)) {
            try {
                context.contentResolver.releasePersistableUriPermission(old, ACCESS)
            } catch (e: SecurityException) {
                Log.w(TAG, "이전 폴더 권한이 이미 해제됨", e)
            }
        }
    }

    fun hasAccess(context: Context, tree: Uri): Boolean =
        context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isWritePermission }

    fun label(tree: Uri): String {
        val id = DocumentsContract.getTreeDocumentId(tree)
        return id.substringAfter(':').ifEmpty { "내장 저장공간" }
    }

    fun save(context: Context, tree: Uri?, source: File, name: String, format: Format): Uri =
        if (tree == null) saveToMedia(context, source, name, format) else saveToTree(context, tree, source, name, format)

    private fun saveToTree(context: Context, tree: Uri, source: File, name: String, format: Format): Uri {
        val resolver = context.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val uri = try {
            DocumentsContract.createDocument(resolver, parent, format.mime, name)
        } catch (e: SecurityException) {
            throw FolderLost(e)
        } catch (e: IllegalArgumentException) {
            throw FolderLost(e)
        } catch (e: FileNotFoundException) {
            throw FolderLost(e)
        } ?: throw FolderLost()
        try {
            copy(context, source, uri)
        } catch (e: IOException) {
            DocumentsContract.deleteDocument(resolver, uri)
            throw e
        }
        return uri
    }

    private fun saveToMedia(context: Context, source: File, name: String, format: Format): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, format.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, defaultFolder(format))
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
        val collection = if (format == Format.MP3) MediaStore.Audio.Media.getContentUri(volume) else MediaStore.Video.Media.getContentUri(volume)
        val uri = resolver.insert(collection, values) ?: throw IOException("저장 위치를 만들 수 없음")
        try {
            copy(context, source, uri)
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: IOException) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    private fun copy(context: Context, source: File, target: Uri) {
        val output = context.contentResolver.openOutputStream(target) ?: throw IOException("저장 파일을 열 수 없음")
        output.use { out -> source.inputStream().use { it.copyTo(out) } }
    }

    fun folderUri(tree: Uri?, format: Format): Uri =
        if (tree != null) {
            DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        } else {
            DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:${defaultFolder(format)}")
        }

    fun openIntent(tree: Uri?, format: Format): Intent =
        Intent(Intent.ACTION_VIEW).setDataAndType(folderUri(tree, format), DocumentsContract.Document.MIME_TYPE_DIR)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
