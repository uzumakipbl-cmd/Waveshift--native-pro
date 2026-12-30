package com.waveshift.nativepro.data

import android.net.Uri
import androidx.compose.ui.graphics.Color

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val path: String,
    val contentUri: Uri,
    val albumArtUri: Uri,
    val dateAdded: Long,
    val folderName: String
)

data class SoundMode(
    val id: String,
    val name: String,
    val category: String,
    val speed: Float = 1.0f,
    val reverbAmt: Float = 0f,
    val reverbSec: Float = 2.0f,
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    val lowpassHz: Float = 20000f,
    val highpassHz: Float = 20f,
    val echoAmt: Float = 0f,
    val spinHz: Float = 0f,
    val makeupGainDb: Float = 0f,
    val is16D: Boolean = false
)

enum class AppThemeMode(val label: String) {
    OLED_BLACK("OLED Black"),
    MIDNIGHT("Midnight"),
    LIGHT("Light")
}

data class AccentPreset(val name: String, val color: Color)

object WaveshiftCatalog {
    val accents = listOf(
        AccentPreset("Violet", Color(0xFF7C5CFF)),
        AccentPreset("Electric Blue", Color(0xFF2B8CFF)),
        AccentPreset("Rose Pink", Color(0xFFFF3B7F)),
        AccentPreset("Emerald", Color(0xFF1ED760)),
        AccentPreset("Sunset", Color(0xFFFF7A2F)),
        AccentPreset("Cyan", Color(0xFF00D2D3)),
        AccentPreset("Crimson", Color(0xFFFF4757)),
        AccentPreset("Gold", Color(0xFFFFC312))
    )

    val soundModes = listOf(
        SoundMode("original", "Original", "All"),
        // Slowed & Ambient
        SoundMode("slowed_rev", "Slowed + Reverb", "Slowed", speed = 0.85f, reverbAmt = 0.52f, reverbSec = 3.2f, bassDb = 3.0f, makeupGainDb = 1.5f),
        SoundMode("deep_slowed", "Deep Slowed", "Slowed", speed = 0.78f, reverbAmt = 0.62f, reverbSec = 4.0f, bassDb = 5.0f, lowpassHz = 11000f, makeupGainDb = 2.0f),
        SoundMode("dreamy_night", "Dreamy Night", "Slowed", speed = 0.88f, reverbAmt = 0.58f, reverbSec = 3.6f, echoAmt = 0.25f, bassDb = 2.5f, makeupGainDb = 1.5f),
        SoundMode("lofi_chill", "Lo-Fi Chill", "Slowed", speed = 0.90f, reverbAmt = 0.35f, reverbSec = 2.2f, lowpassHz = 4200f, highpassHz = 70f, bassDb = 3.5f, makeupGainDb = 2.0f),
        SoundMode("rainy_mood", "Rainy Mood", "Slowed", speed = 0.86f, reverbAmt = 0.48f, reverbSec = 3.0f, lowpassHz = 6800f, bassDb = 3.0f, makeupGainDb = 1.5f),
        SoundMode("underwater", "Underwater", "Slowed", speed = 0.92f, reverbAmt = 0.42f, reverbSec = 2.8f, lowpassHz = 950f, bassDb = 6.0f, makeupGainDb = 3.0f),
        SoundMode("ethereal_hall", "Ethereal Hall", "Slowed", speed = 0.84f, reverbAmt = 0.72f, reverbSec = 4.6f, echoAmt = 0.30f, trebleDb = 2.0f, makeupGainDb = 1.5f),
        // Spatial 8D / 16D
        SoundMode("8d_audio", "8D Audio", "Spatial", reverbAmt = 0.34f, reverbSec = 2.4f, spinHz = 0.14f, bassDb = 3.5f, makeupGainDb = 2.0f),
        SoundMode("16d_cinema", "16D Cinema", "Spatial", reverbAmt = 0.45f, reverbSec = 3.0f, spinHz = 0.18f, bassDb = 5.0f, trebleDb = 2.0f, makeupGainDb = 2.2f, is16D = true),
        SoundMode("3d_surround", "3D Surround", "Spatial", reverbAmt = 0.28f, reverbSec = 1.9f, spinHz = 0.08f, bassDb = 4.0f, trebleDb = 2.5f, makeupGainDb = 1.5f),
        SoundMode("binaural_orbit", "Binaural Orbit", "Spatial", reverbAmt = 0.38f, reverbSec = 2.6f, spinHz = 0.24f, bassDb = 3.0f, makeupGainDb = 2.0f),
        SoundMode("wide_stage", "Wide Stage", "Spatial", reverbAmt = 0.24f, reverbSec = 1.8f, bassDb = 3.5f, trebleDb = 3.0f, makeupGainDb = 1.2f),
        // Bass & Phonk
        SoundMode("bass_boost", "Bass Boost", "Bass", bassDb = 9.0f, trebleDb = 1.5f, makeupGainDb = 1.5f),
        SoundMode("high_bass", "High Bass Booster", "Bass", bassDb = 14.0f, trebleDb = 2.0f, makeupGainDb = 2.0f),
        SoundMode("sub_zero", "Sub-Zero Bass", "Bass", bassDb = 16.0f, trebleDb = 1.0f, makeupGainDb = 2.0f),
        SoundMode("car_sub", "Car Subwoofer", "Bass", bassDb = 13.0f, reverbAmt = 0.16f, reverbSec = 1.2f, trebleDb = 2.5f, makeupGainDb = 1.8f),
        SoundMode("phonk_boost", "Phonk Boost", "Bass", speed = 0.94f, bassDb = 14.5f, trebleDb = 3.0f, reverbAmt = 0.18f, makeupGainDb = 2.2f),
        SoundMode("club_punch", "Club Punch", "Bass", bassDb = 11.5f, trebleDb = 3.0f, reverbAmt = 0.22f, reverbSec = 1.6f, makeupGainDb = 1.8f),
        // Speed & Venue
        SoundMode("sped_up", "Sped Up", "Speed", speed = 1.18f, bassDb = 2.5f, trebleDb = 1.5f, makeupGainDb = 1.0f),
        SoundMode("nightcore", "Nightcore", "Speed", speed = 1.28f, reverbAmt = 0.18f, bassDb = 3.5f, trebleDb = 3.0f, makeupGainDb = 1.5f),
        SoundMode("concert_hall", "Concert Hall", "Speed", reverbAmt = 0.50f, reverbSec = 3.2f, bassDb = 4.0f, trebleDb = 2.5f, makeupGainDb = 1.5f),
        SoundMode("stadium_live", "Stadium Live", "Speed", reverbAmt = 0.60f, reverbSec = 3.8f, echoAmt = 0.35f, bassDb = 4.5f, makeupGainDb = 1.8f),
        SoundMode("vintage_radio", "Vintage Radio", "Speed", lowpassHz = 3400f, highpassHz = 280f, makeupGainDb = 3.0f),
        SoundMode("vocal_clarity", "Vocal Clarity", "Speed", highpassHz = 95f, trebleDb = 4.5f, makeupGainDb = 2.0f)
    )
}
