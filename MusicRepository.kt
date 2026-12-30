package com.waveshift.nativepro.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import java.io.File

object MusicRepository {

    fun scanAllSongs(ctx: Context): List<Song> {
        val list = mutableListOf<Song>()
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DATE_ADDED
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 8000"
        val sort = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        val artBase = Uri.parse("content://media/external/audio/albumart")

        ctx.contentResolver.query(uri, projection, selection, null, sort)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val dataCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val path = c.getString(dataCol) ?: continue
                if (!File(path).exists()) continue
                val title = c.getString(titleCol)?.takeIf { it.isNotBlank() } ?: File(path).nameWithoutExtension
                val artist = c.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist"
                val album = c.getString(albumCol)?.takeIf { it.isNotBlank() } ?: "Unknown Album"
                val albumId = c.getLong(albumIdCol)
                val dur = c.getLong(durCol)
                val added = c.getLong(dateCol)
                val folder = File(path).parentFile?.name ?: "Music"
                list.add(
                    Song(
                        id = id,
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = dur,
                        path = path,
                        contentUri = ContentUris.withAppendedId(uri, id),
                        albumArtUri = ContentUris.withAppendedId(artBase, albumId),
                        dateAdded = added,
                        folderName = folder
                    )
                )
            }
        }
        return list
    }

    fun loadSongBitmap(ctx: Context, song: Song): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return ctx.contentResolver.loadThumbnail(song.contentUri, Size(512, 512), null)
            } catch (_: Exception) { }
        }
        try {
            val mmr = MediaMetadataRetriever()
            mmr.setDataSource(song.path)
            val bytes = mmr.embeddedPicture
            mmr.release()
            if (bytes != null) {
                return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        } catch (_: Exception) { }
        return null
    }

    fun extractAccentColor(bmp: Bitmap?, fallback: Color): Color {
        if (bmp == null) return fallback
        return try {
            val p = Palette.from(bmp).generate()
            val rgb = p.getVibrantColor(p.getLightVibrantColor(p.getDominantColor(0)))
            if (rgb != 0) Color(rgb) else fallback
        } catch (_: Exception) {
            fallback
        }
    }
}
