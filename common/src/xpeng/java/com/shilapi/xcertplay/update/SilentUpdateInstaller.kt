package com.shilapi.xcertplay.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.ContextCompat
import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuRequestPermissionListener
import com.rosan.dhizuku.api.DhizukuUserServiceArgs
import com.rosan.dhizuku.api.DhizukuUserServiceError
import java.io.File
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/** Installs a verified update through Dhizuku, the device owner that some drivers set up on their car. */
internal object SilentUpdateInstaller {
    private const val TAG = "DiPlay-Update"
    private const val PERMISSION_SECONDS = 20L
    private const val BIND_MILLIS = 15_000L
    private const val RESULT_SECONDS = 120L

    /** Blocks, so call it on a worker thread. Android ends this process when the install succeeds. */
    fun install(context: Context, apk: File, started: () -> Unit): SilentInstall {
        var asked = false
        val installed = try {
            if (!Dhizuku.init(context)) return SilentInstall.NOT_INSTALLED
            asked = !Dhizuku.isPermissionGranted()
            if (asked && !requestPermission()) false.also { Log.i(TAG, "Dhizuku permission refused") }
            else installWithService(context, apk, started)
        } catch (failure: Exception) {
            Log.w(TAG, "Dhizuku install failed", failure)
            false
        }
        return when {
            installed -> SilentInstall.INSTALLED
            asked -> SilentInstall.NOT_INSTALLED_AFTER_QUESTION
            else -> SilentInstall.NOT_INSTALLED
        }
    }

    private fun requestPermission(): Boolean {
        val answer = ArrayBlockingQueue<Int>(1)
        Dhizuku.requestPermission(object : DhizukuRequestPermissionListener() {
            override fun onRequestPermission(grantResult: Int) { answer.offer(grantResult) }
        })
        return answer.poll(PERMISSION_SECONDS, TimeUnit.SECONDS) == PackageManager.PERMISSION_GRANTED
    }

    private fun installWithService(context: Context, apk: File, started: () -> Unit): Boolean {
        val bound = ArrayBlockingQueue<Result<IBinder>>(1)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder) { bound.offer(Result.success(service)) }
            override fun onServiceDisconnected(name: ComponentName?) = Unit
        }
        val args = DhizukuUserServiceArgs(ComponentName(context, DhizukuUpdateService::class.java))
        val requested = Dhizuku.bindUserService(args, connection, BIND_MILLIS) { _, reason, cause ->
            bound.offer(Result.failure(IllegalStateException("Dhizuku service: ${DhizukuUserServiceError.toString(reason)}", cause)))
        }
        try {
            check(requested) { "Dhizuku refused the service" }
            val service = checkNotNull(bound.poll(BIND_MILLIS + 1_000, TimeUnit.MILLISECONDS)) { "Dhizuku service timed out" }
                .getOrThrow()
            started()
            return commit(context, service, apk) { Dhizuku.stopUserService(args) }
        } finally {
            runCatching { Dhizuku.unbindUserService(connection) }
        }
    }

    private fun commit(context: Context, service: IBinder, apk: File, stopService: () -> Unit): Boolean {
        val action = "${context.packageName}.UPDATE_INSTALL_RESULT"
        val results = ArrayBlockingQueue<Intent>(1)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { results.offer(intent) }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            // The package installer adds the result to this intent.
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val status = PendingIntent.getBroadcast(context, 0, Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or mutable)
            ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY).use {
                DhizukuUpdateService.install(service, context.packageName, it, status.intentSender)
            }
            // Must happen before the update ends this process. Without a client, Dhizuku 2.11.2 keeps the
            // dead service on record and returns it for every later install.
            runCatching(stopService)
            val result = results.poll(RESULT_SECONDS, TimeUnit.SECONDS)
            val code = result?.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            if (code == PackageInstaller.STATUS_SUCCESS) return true
            Log.w(TAG, "Dhizuku install refused: status=$code " +
                result?.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty())
            return false
        } finally {
            context.unregisterReceiver(receiver)
        }
    }
}
