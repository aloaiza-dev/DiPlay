package com.shilapi.xcertplay.update

import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import java.io.InputStream

/** Dhizuku creates this by name and runs it in its own process, as the device owner. */
class DhizukuUpdateService(private val context: Context) : Binder() {
    init {
        // Dhizuku drops a service that has no descriptor.
        attachInterface(null, DESCRIPTOR)
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code != INSTALL) return super.onTransact(code, data, reply, flags)
        data.enforceInterface(DESCRIPTOR)
        try {
            val packageName = data.readString()!!
            val apk = ParcelFileDescriptor.CREATOR.createFromParcel(data)
            val status = IntentSender.CREATOR.createFromParcel(data)
            ParcelFileDescriptor.AutoCloseInputStream(apk).use { install(packageName, it, apk.statSize, status) }
            reply?.writeNoException()
        } catch (failure: Exception) {
            Log.w(TAG, "Dhizuku service failed", failure)
            // Parcel carries only a few exception types.
            reply?.writeException(IllegalStateException(failure.toString()))
        }
        return true
    }

    private fun installer(): PackageInstaller {
        // The session must belong to a package of this uid, and Dhizuku may pass another context.
        val owner = context.packageManager.getPackagesForUid(Process.myUid())!!.first()
        Log.i(TAG, "Dhizuku service uid=${Process.myUid()} context=${context.packageName} owner=$owner")
        val own = if (owner == context.packageName) context else context.createPackageContext(owner, 0)
        return own.packageManager.packageInstaller
    }

    internal fun install(packageName: String, apk: InputStream, size: Long, status: IntentSender): Int {
        val installer = installer()
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(packageName)
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("update.apk", 0, size).use { output ->
                    apk.copyTo(output)
                    session.fsync(output)
                }
                session.commit(status)
            }
        } catch (failure: Exception) {
            runCatching { installer.abandonSession(id) }
            throw failure
        }
        Log.i(TAG, "Dhizuku session $id committed")
        return id
    }

    internal companion object {
        private const val TAG = "DiPlay-Update"
        private const val DESCRIPTOR = "com.shilapi.xcertplay.update.DhizukuUpdateService"
        // Dhizuku itself sends FIRST_CALL_TRANSACTION + 1 and + 2.
        private const val INSTALL = IBinder.FIRST_CALL_TRANSACTION + 10

        /** Returns when Android has the APK. The result of the install goes to [status]. */
        fun install(service: IBinder, packageName: String, apk: ParcelFileDescriptor, status: IntentSender) {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(DESCRIPTOR)
                data.writeString(packageName)
                apk.writeToParcel(data, 0)
                status.writeToParcel(data, 0)
                check(service.transact(INSTALL, data, reply, 0)) { "Dhizuku service refused the call" }
                reply.readException()
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }
}
