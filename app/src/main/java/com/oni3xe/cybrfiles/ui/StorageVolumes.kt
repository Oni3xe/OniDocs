package com.oni3xe.cybrfiles.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import androidx.core.content.ContextCompat
import com.oni3xe.cybrfiles.model.Volume
import java.io.File

/** Mounted shared-storage volumes: internal first, then SD cards and USB drives. */
fun storageVolumes(context: Context): List<Volume> {
    val sm = context.getSystemService(StorageManager::class.java)
    val found = if (Build.VERSION.SDK_INT >= 30) {
        sm.storageVolumes.filter { it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY }
            .mapNotNull { v -> v.directory?.let { Volume(v.getDescription(context), it, v.isRemovable, v.isPrimary) } }
    } else {
        // Below API 30 StorageVolume has no directory: derive each root from the app's per-volume dirs.
        context.getExternalFilesDirs(null).filterNotNull().mapNotNull { dir ->
            val root = File(dir.absolutePath.substringBefore("/Android/data/"))
            if (!root.isDirectory) return@mapNotNull null
            val v = sm.getStorageVolume(root)
            Volume(v?.getDescription(context) ?: root.name, root, v?.isRemovable ?: true, v?.isPrimary ?: false)
        }
    }
    val primary = Environment.getExternalStorageDirectory()
    val list = found.ifEmpty { listOf(Volume("Internal storage", primary, removable = false, primary = true)) }
    return list.distinctBy { it.root.absolutePath }.sortedWith(compareByDescending<Volume> { it.primary }.thenBy { it.label })
}

/** Runtime receiver for mount changes; not exported (system broadcasts still arrive). */
class VolumeWatcher(private val onChange: () -> Unit) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = onChange()

    fun register(context: Context) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        ContextCompat.registerReceiver(context, this, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun unregister(context: Context) = runCatching { context.unregisterReceiver(this) }
}
