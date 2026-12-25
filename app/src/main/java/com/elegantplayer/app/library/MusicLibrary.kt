package com.elegantplayer.app.library

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MusicFolder(
    val uri: String,
    val name: String,
    val trackCount: Int
)

data class MusicTrack(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val rootUri: String,
    val rootName: String,
    val folderUri: String,
    val folderName: String
)

data class MusicLibrarySnapshot(
    val folders: List<MusicFolder> = emptyList(),
    val tracks: List<MusicTrack> = emptyList()
)

class MusicLibrary(context: Context) {
    private val appContext = context.applicationContext
    private val database = MusicLibraryDatabase(appContext)
    private val resolver = appContext.contentResolver

    suspend fun load(): MusicLibrarySnapshot = withContext(Dispatchers.IO) {
        database.readSnapshot()
    }

    suspend fun indexFolder(uri: Uri, folderName: String): MusicLibrarySnapshot =
        withContext(Dispatchers.IO) {
            val rootUri = uri.toString()
            database.registerFolder(rootUri, folderName)
            val tracks = scanTree(uri, rootUri, folderName)
            database.replaceFolder(rootUri, folderName, tracks)
            database.readSnapshot()
        }

    suspend fun removeFolder(uri: String): MusicLibrarySnapshot = withContext(Dispatchers.IO) {
        database.removeFolder(uri)
        database.readSnapshot()
    }

    private fun scanTree(treeUri: Uri, rootUri: String, rootName: String): List<MusicTrack> {
        data class Directory(val documentId: String, val path: String)

        val tracks = mutableListOf<MusicTrack>()
        val visited = mutableSetOf<String>()
        val pending = ArrayDeque<Directory>()
        pending.add(Directory(DocumentsContract.getTreeDocumentId(treeUri), rootName))
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        while (pending.isNotEmpty()) {
            val directory = pending.removeLast()
            if (!visited.add(directory.documentId)) continue

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                directory.documentId
            )
            resolver.query(childrenUri, columns, null, null, null)?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID
                )
                val nameColumn = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                )
                val mimeColumn = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                )

                while (cursor.moveToNext()) {
                    val documentId = cursor.getString(idColumn) ?: continue
                    val name = cursor.getString(nameColumn).orEmpty()
                    val mimeType = cursor.getString(mimeColumn).orEmpty()
                    if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.add(
                            Directory(
                                documentId,
                                listOf(directory.path, name).filter(String::isNotBlank).joinToString("/")
                            )
                        )
                    } else if (isAudioFile(name, mimeType)) {
                        val documentUri = DocumentsContract.buildDocumentUriUsingTree(
                            treeUri,
                            documentId
                        )
                        val parentUri = DocumentsContract.buildDocumentUriUsingTree(
                            treeUri,
                            directory.documentId
                        )
                        tracks += readTrack(
                            documentUri = documentUri,
                            displayName = name,
                            rootUri = rootUri,
                            rootName = rootName,
                            folderUri = parentUri.toString(),
                            folderName = directory.path
                        )
                    }
                }
            } ?: throw IllegalStateException("Tidak dapat membaca folder ${directory.path}")
        }
        return tracks
    }

    private fun readTrack(
        documentUri: Uri,
        displayName: String,
        rootUri: String,
        rootName: String,
        folderUri: String,
        folderName: String
    ): MusicTrack {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, documentUri)
            MusicTrack(
                uri = documentUri.toString(),
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.takeIf(String::isNotBlank) ?: displayName.substringBeforeLast('.', displayName),
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty(),
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty(),
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L,
                rootUri = rootUri,
                rootName = rootName,
                folderUri = folderUri,
                folderName = folderName
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not read metadata for $documentUri", e)
            MusicTrack(
                uri = documentUri.toString(),
                title = displayName.substringBeforeLast('.', displayName),
                artist = "",
                album = "",
                durationMs = 0L,
                rootUri = rootUri,
                rootName = rootName,
                folderUri = folderUri,
                folderName = folderName
            )
        } finally {
            retriever.release()
        }
    }

    private fun isAudioFile(name: String, mimeType: String): Boolean {
        if (mimeType.startsWith("audio/")) return true
        return name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS
    }

    private class MusicLibraryDatabase(context: Context) :
        SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE folders (
                    uri TEXT PRIMARY KEY NOT NULL,
                    name TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE tracks (
                    uri TEXT PRIMARY KEY NOT NULL,
                    title TEXT NOT NULL,
                    artist TEXT NOT NULL,
                    album TEXT NOT NULL,
                    duration_ms INTEGER NOT NULL,
                    root_uri TEXT NOT NULL,
                    folder_uri TEXT NOT NULL,
                    folder_name TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX tracks_root_index ON tracks(root_uri)")
            db.execSQL("CREATE INDEX tracks_title_index ON tracks(title COLLATE NOCASE)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

        fun readSnapshot(): MusicLibrarySnapshot {
            val folders = mutableListOf<MusicFolder>()
            val tracks = mutableListOf<MusicTrack>()
            val folderNames = mutableMapOf<String, String>()
            readableDatabase.query("folders", arrayOf("uri", "name"), null, null, null, null, "name COLLATE NOCASE")
                .use { cursor ->
                    while (cursor.moveToNext()) {
                        folderNames[cursor.getString(0)] = cursor.getString(1)
                    }
                }
            readableDatabase.rawQuery(
                """
                SELECT folders.uri, folders.name, COUNT(tracks.uri)
                FROM folders LEFT JOIN tracks ON tracks.root_uri = folders.uri
                GROUP BY folders.uri
                ORDER BY folders.name COLLATE NOCASE
                """.trimIndent(),
                null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val uri = cursor.getString(0)
                    folders += MusicFolder(uri, cursor.getString(1), cursor.getInt(2))
                }
            }
            readableDatabase.query(
                "tracks",
                arrayOf(
                    "uri", "title", "artist", "album", "duration_ms",
                    "root_uri", "folder_uri", "folder_name"
                ),
                null,
                null,
                null,
                null,
                "title COLLATE NOCASE"
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val rootUri = cursor.getString(5)
                    tracks += MusicTrack(
                        uri = cursor.getString(0),
                        title = cursor.getString(1),
                        artist = cursor.getString(2),
                        album = cursor.getString(3),
                        durationMs = cursor.getLong(4),
                        rootUri = rootUri,
                        rootName = folderNames[rootUri].orEmpty(),
                        folderUri = cursor.getString(6),
                        folderName = cursor.getString(7)
                    )
                }
            }
            return MusicLibrarySnapshot(folders, tracks)
        }

        fun replaceFolder(uri: String, name: String, tracks: List<MusicTrack>) {
            writableDatabase.beginTransaction()
            try {
                registerFolder(uri, name)
                writableDatabase.delete("tracks", "root_uri = ?", arrayOf(uri))
                tracks.forEach { track ->
                    writableDatabase.insertOrThrow(
                        "tracks",
                        null,
                        ContentValues().apply {
                            put("uri", track.uri)
                            put("title", track.title)
                            put("artist", track.artist)
                            put("album", track.album)
                            put("duration_ms", track.durationMs)
                            put("root_uri", track.rootUri)
                            put("folder_uri", track.folderUri)
                            put("folder_name", track.folderName)
                        }
                    )
                }
                writableDatabase.setTransactionSuccessful()
            } finally {
                writableDatabase.endTransaction()
            }
        }

        fun registerFolder(uri: String, name: String) {
            writableDatabase.insertWithOnConflict(
                "folders",
                null,
                ContentValues().apply {
                    put("uri", uri)
                    put("name", name)
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }

        fun removeFolder(uri: String) {
            writableDatabase.beginTransaction()
            try {
                writableDatabase.delete("tracks", "root_uri = ?", arrayOf(uri))
                writableDatabase.delete("folders", "uri = ?", arrayOf(uri))
                writableDatabase.setTransactionSuccessful()
            } finally {
                writableDatabase.endTransaction()
            }
        }

        companion object {
            private const val DATABASE_NAME = "music_library.db"
            private const val DATABASE_VERSION = 1
        }
    }

    companion object {
        private const val TAG = "MusicLibrary"
        private val AUDIO_EXTENSIONS = setOf(
            "aac", "aiff", "alac", "amr", "flac", "m4a", "mp3", "oga",
            "ogg", "opus", "wav", "wma"
        )
    }
}
