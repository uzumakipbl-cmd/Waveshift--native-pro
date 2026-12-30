package com.waveshift.nativepro

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.waveshift.nativepro.audio.WaveshiftService
import com.waveshift.nativepro.data.MusicRepository
import com.waveshift.nativepro.data.Song
import com.waveshift.nativepro.ui.WaveshiftApp

class MainActivity : ComponentActivity() {

    private val songsState = mutableStateOf<List<Song>>(emptyList())
    private val hasPermState = mutableStateOf(false)

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        checkAndLoad()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkAndLoad()
        setContent {
            WaveshiftApp(
                allSongs = songsState.value,
                hasPermission = hasPermState.value,
                onRequestPermission = { requestAudioPerms() },
                onRescan = { loadSongsAsync() }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        WaveshiftService.setAppInForeground(true)
    }

    override fun onPause() {
        super.onPause()
        WaveshiftService.setAppInForeground(false)
    }

    private fun requiredPerms(): Array<String> {
        val list = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.READ_MEDIA_AUDIO)
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            list.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return list.toTypedArray()
    }

    private fun hasAudioPerm(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestAudioPerms() {
        permLauncher.launch(requiredPerms())
    }

    private fun checkAndLoad() {
        val ok = hasAudioPerm()
        hasPermState.value = ok
        if (ok) loadSongsAsync()
    }

    private fun loadSongsAsync() {
        Thread {
            val scanned = MusicRepository.scanAllSongs(applicationContext)
            runOnUiThread { songsState.value = scanned }
        }.start()
    }
}
