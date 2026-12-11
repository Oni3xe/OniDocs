package com.oni3xe.cybrfiles

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.KeyEvent
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.core.net.toUri
import androidx.core.content.edit
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.oni3xe.cybrfiles.ui.OniDocsRoot
import com.oni3xe.chromekit.theme.ChromekitTheme
import com.oni3xe.chromekit.theme.ChromekitThemeState
import com.oni3xe.chromekit.theme.rememberChromekitThemeState
import com.oni3xe.cybrfiles.model.keyNavigation
import com.oni3xe.cybrfiles.ui.FilesController
import com.oni3xe.cybrfiles.ui.APP_NAME
import com.oni3xe.cybrfiles.ui.AppPrefs
import com.oni3xe.cybrfiles.ui.FramedWindow
import com.oni3xe.cybrfiles.ui.ProvideHudGlitch
import com.oni3xe.cybrfiles.model.isOkKey
import com.oni3xe.cybrfiles.model.PadHeight
import com.oni3xe.cybrfiles.ui.CentreAction
import com.oni3xe.cybrfiles.ui.CentreGesture
import com.oni3xe.cybrfiles.model.PadScale
import com.oni3xe.cybrfiles.model.APK_MIME
import com.oni3xe.cybrfiles.model.noAppMessage
import com.oni3xe.cybrfiles.model.resolveMime
import com.oni3xe.cybrfiles.ui.VolumeWatcher
import com.oni3xe.cybrfiles.ui.storageVolumes
import java.io.File

class MainActivity : ComponentActivity() {
    private var hasAccess by mutableStateOf(false)
    private var controller: FilesController? = null
    private val volumeWatcher = VolumeWatcher { controller?.updateVolumes(storageVolumes(this)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Backdrop runs edge to edge behind transparent bars with light icons; the frame keeps safeDrawing insets.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        // Before anything reads the theme: trust the box-signed launcher (debug builds, and release while it has no pinned key).
        ChromekitThemeState.get(applicationContext, allowDebug = BuildConfig.DEBUG || BuildConfig.TRUST_BOX_SIGNED_LAUNCHER)
        hasAccess = storageGranted()
        val prefs = SharedPrefsAppPrefs(openAppPrefs(this))
        setContent {
            val theme = rememberChromekitThemeState(allowDebug = BuildConfig.DEBUG || BuildConfig.TRUST_BOX_SIGNED_LAUNCHER)
            ChromekitTheme(theme) {
                val scope = rememberCoroutineScope()
                val c = controller ?: FilesController(storageVolumes(this), scope, prefs, ::openFile).also { controller = it }
                LaunchedEffect(hasAccess) { if (hasAccess) c.reload() }
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                Box(Modifier.fillMaxSize().focusRequester(focus).focusable().onPreviewKeyEvent { e ->
                    // Hardware keys and D-pad: root sees them before focus traversal. Dialogs and settings keep theirs.
                    val nav = keyNavigation(e.nativeKeyEvent.keyCode)
                    if (!hasAccess || c.modal || nav == null || e.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown) {
                        val repeated = e.nativeKeyEvent.repeatCount > 0
                        // OK keys (hardware): open, or toggle the item in select/unselect mode; → always steps in.
                        if (isOkKey(e.nativeKeyEvent.keyCode)) { if (!repeated) c.ok() }
                        else if (c.menuOpen) c.menuKey(nav, c.menuItems()) else c.navigate(nav, repeated)
                    }
                    true
                }) {
                    FramedWindow(theme) {
                        ProvideHudGlitch {
                            OniDocsRoot(c, theme, hasAccess, ::requestAccess)
                        }
                    }
                }
                BackHandler(enabled = c.canGoBack) { c.back() }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        volumeWatcher.register(this)
        controller?.updateVolumes(storageVolumes(this))
    }

    override fun onStop() {
        volumeWatcher.unregister(this)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        val now = storageGranted()
        if (now != hasAccess) hasAccess = now else if (now) controller?.reload()
        pendingInstall?.let { apk ->
            pendingInstall = null
            if (packageManager.canRequestPackageInstalls()) installApk(apk) else hud("// INSTALL NOT ALLOWED")
        }
    }

    private fun storageGranted(): Boolean = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun requestAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            val app = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, "package:$packageName".toUri())
            try { startActivity(app) } catch (_: ActivityNotFoundException) { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        } else requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
    }

    @Deprecated("Platform callback for API < 30 permission flow")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        hasAccess = storageGranted()
    }

    /** An APK waiting for "Install unknown apps" to be allowed; retried in onResume. */
    private var pendingInstall: File? = null

    private fun hud(message: String) {
        controller?.let { it.toast = message } ?: android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun openFile(file: File) {
        val uri = try {
            FileProvider.getUriForFile(this, "$packageName.files", file)
        } catch (_: IllegalArgumentException) {
            hud("// CANNOT SHARE FILES FROM THIS LOCATION"); return
        }
        val type = resolveMime(file.name) { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
        if (type == APK_MIME) { installApk(file, uri); return }
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (packageManager.queryIntentActivities(view, 0).isEmpty()) { hud(noAppMessage(file.name)); return }
        try {
            startActivity(Intent.createChooser(view, file.name))
        } catch (_: ActivityNotFoundException) {
            hud(noAppMessage(file.name))
        }
    }

    /** OP on an .apk: the system installer, after "Install unknown apps" if it is not allowed yet. */
    private fun installApk(file: File, uri: android.net.Uri = FileProvider.getUriForFile(this, "$packageName.files", file)) {
        if (!packageManager.canRequestPackageInstalls()) {
            pendingInstall = file
            hud("// ALLOW INSTALLS FROM $APP_NAME, THEN RETURN")
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:$packageName".toUri()))
            } catch (_: ActivityNotFoundException) {
                pendingInstall = null; hud("// INSTALL SETTINGS UNAVAILABLE")
            }
            return
        }
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK_MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { startActivity(view) } catch (_: ActivityNotFoundException) { hud(noAppMessage(file.name)) }
    }

}

/** App settings file. Builds named MaxDoc used [LEGACY_PREFS]; [openAppPrefs] moves it over once. */
internal const val APP_PREFS = "onidocs"
internal const val LEGACY_PREFS = "maxdoc"

/**
 * Opens [APP_PREFS]. The first time, every value saved under [LEGACY_PREFS] (pad size and height, clicker
 * centre actions) is copied over and the old file is deleted, so an update keeps the user's settings.
 * A value already in the new file is never overwritten.
 */
internal fun openAppPrefs(context: android.content.Context): android.content.SharedPreferences {
    val prefs = context.getSharedPreferences(APP_PREFS, android.content.Context.MODE_PRIVATE)
    val legacy = context.getSharedPreferences(LEGACY_PREFS, android.content.Context.MODE_PRIVATE)
    val old = legacy.all
    if (old.isEmpty()) return prefs
    val edit = prefs.edit()
    for ((key, value) in old) {
        if (prefs.contains(key)) continue
        when (value) {
            is Float -> edit.putFloat(key, value)
            is String -> edit.putString(key, value)
            is Int -> edit.putInt(key, value)
            is Long -> edit.putLong(key, value)
            is Boolean -> edit.putBoolean(key, value)
            is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
        }
    }
    if (edit.commit()) {
        legacy.edit().clear().commit()
        context.deleteSharedPreferences(LEGACY_PREFS)
    }
    return prefs
}

class SharedPrefsAppPrefs(private val prefs: android.content.SharedPreferences) : AppPrefs {
    override var padScale: Float
        get() = PadScale.clamp(prefs.getFloat("pad_scale", PadScale.default))
        set(value) { prefs.edit { putFloat("pad_scale", PadScale.clamp(value)) } }
    override var padHeight: Float
        get() = PadHeight.clamp(prefs.getFloat("pad_height", PadHeight.default))
        set(value) { prefs.edit { putFloat("pad_height", PadHeight.clamp(value)) } }
    /** Clicker centre gesture actions, one key per gesture (`centre_tap`, `centre_double_tap`, `centre_long_press`). */
    override fun centreAction(gesture: CentreGesture): CentreAction =
        CentreAction.fromId(prefs.getString("centre_${gesture.id}", null), gesture.default)
    override fun setCentreAction(gesture: CentreGesture, action: CentreAction) {
        prefs.edit { putString("centre_${gesture.id}", action.id) }
    }
}
