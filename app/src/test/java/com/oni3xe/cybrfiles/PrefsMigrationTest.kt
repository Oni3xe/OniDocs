package com.oni3xe.cybrfiles

import android.content.Context
import com.oni3xe.cybrfiles.ui.CentreAction
import com.oni3xe.cybrfiles.ui.CentreGesture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrefsMigrationTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test fun maxdocSettingsCarryOverOnceAndTheOldFileIsRemoved() {
        val gesture = CentreGesture.entries.first()
        val action = CentreAction.entries.first { it != gesture.default }
        val legacy = SharedPrefsAppPrefs(context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE))
        legacy.padScale = 1.1f
        legacy.padHeight = 0.9f
        legacy.setCentreAction(gesture, action)
        val expectScale = legacy.padScale
        val expectHeight = legacy.padHeight

        val migrated = SharedPrefsAppPrefs(openAppPrefs(context))
        assertEquals(expectScale, migrated.padScale, 0f)
        assertEquals(expectHeight, migrated.padHeight, 0f)
        assertEquals(action, migrated.centreAction(gesture))
        assertTrue(context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).all.isEmpty())

        // A later change in the new file survives the next launch.
        migrated.setCentreAction(gesture, gesture.default)
        assertEquals(gesture.default, SharedPrefsAppPrefs(openAppPrefs(context)).centreAction(gesture))
    }

    @Test fun freshInstallStartsWithDefaults() {
        val prefs = openAppPrefs(context)
        assertFalse(prefs.all.isNotEmpty())
        val gesture = CentreGesture.entries.first()
        assertEquals(gesture.default, SharedPrefsAppPrefs(prefs).centreAction(gesture))
    }
}
