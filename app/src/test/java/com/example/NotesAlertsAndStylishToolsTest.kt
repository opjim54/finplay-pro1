package com.example

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.example.domain.AlertPlaybackStream
import com.example.domain.StylishTextEngine
import com.example.domain.TaskAlertSoundManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotesAlertsAndStylishToolsTest {

    @Test
    fun loudAlertAudioPicksHigherOfAlarmOrMediaAndNeverUsesNotification() {
        // When Alarm volume >= Media volume -> ALARM
        assertEquals(AlertPlaybackStream.ALARM, TaskAlertSoundManager.chooseLoudestStream(80, 50))
        assertEquals(AlertPlaybackStream.ALARM, TaskAlertSoundManager.chooseLoudestStream(70, 70))
        assertEquals(AlertPlaybackStream.ALARM, TaskAlertSoundManager.chooseLoudestStream(0, 0))

        // When Media volume > Alarm volume -> MEDIA (even if Alarm is muted & Notification is 0)
        assertEquals(AlertPlaybackStream.MEDIA, TaskAlertSoundManager.chooseLoudestStream(0, 90))
        assertEquals(AlertPlaybackStream.MEDIA, TaskAlertSoundManager.chooseLoudestStream(30, 85))

        val alarmAttrs = TaskAlertSoundManager.buildLoudAudioAttributes(AlertPlaybackStream.ALARM)
        assertEquals(AudioAttributes.USAGE_ALARM, alarmAttrs.usage)
        assertNotEquals(AudioAttributes.USAGE_NOTIFICATION, alarmAttrs.usage)

        val mediaAttrs = TaskAlertSoundManager.buildLoudAudioAttributes(AlertPlaybackStream.MEDIA)
        assertEquals(AudioAttributes.USAGE_MEDIA, mediaAttrs.usage)
        assertNotEquals(AudioAttributes.USAGE_NOTIFICATION, mediaAttrs.usage)
    }

    @Test
    fun volumeDiagnosticsRespectsMutedNotificationWhenMediaOrAlarmIsHigh() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        // Mute notification completely, set Alarm low and Media high
        audioManager.setStreamVolume(AudioManager.STREAM_NOTIFICATION, 0, 0)
        val maxAlarm = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
        val maxMedia = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxMedia, 0)

        val diagMedia = TaskAlertSoundManager.getVolumeDiagnostics(context)
        assertEquals(0, diagMedia.notificationPercent)
        assertEquals(AlertPlaybackStream.MEDIA, diagMedia.selectedStream)
        assertEquals(100, diagMedia.effectivePercent)

        // Now raise Alarm to max and lower Media to 0 while Notification remains muted
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxAlarm, 0)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)

        val diagAlarm = TaskAlertSoundManager.getVolumeDiagnostics(context)
        assertEquals(0, diagAlarm.notificationPercent)
        assertEquals(AlertPlaybackStream.ALARM, diagAlarm.selectedStream)
        assertEquals(100, diagAlarm.effectivePercent)
    }

    @Test
    fun stylishTextEngineWorldCollectionCompletenessAndSafety() {
        val fonts = StylishTextEngine.fontPresets
        val uniqueFontIds = fonts.map { it.id }.toSet()
        assertEquals("All font preset IDs must be unique", fonts.size, uniqueFontIds.size)
        assertTrue("Expected at least 60 world font styles, found ${fonts.size}", fonts.size >= 60)

        val groups = StylishTextEngine.symbolGroups
        val totalSymbols = groups.sumOf { it.symbols.size }
        assertTrue("Expected at least 22 symbol groups, found ${groups.size}", groups.size >= 22)
        assertTrue("Expected at least 500 world symbols, found $totalSymbols", totalSymbols >= 500)

        assertTrue("Expected at least 30 line frames", StylishTextEngine.lineTemplates.size >= 30)
        assertTrue("Expected at least 30 kaomoji/art pieces", StylishTextEngine.kaomojiAndArt.size >= 30)
        assertTrue("Expected at least 24 name builder decorations", StylishTextEngine.leftRightDecorations.size >= 24)

        val samples = listOf("FinPlay Pro 2026", "বাংলা টেক্সট 123", "")
        fonts.forEach { preset ->
            samples.forEach { sample ->
                val out = preset.transform(sample)
                if (sample.isNotEmpty()) {
                    assertTrue("Font ${preset.id} produced empty output for $sample", out.isNotBlank())
                }
            }
        }

        val decorated = StylishTextEngine.buildDecoratedName(
            rawText = "APEX KING",
            fontPreset = fonts.first(),
            decoration = StylishTextEngine.leftRightDecorations[1],
            extraSparkles = true
        )
        assertTrue(decorated.contains("✨"))
        assertTrue(decorated.contains("꧁"))
    }
}
