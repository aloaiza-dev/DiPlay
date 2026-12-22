package com.shilapi.xcertplay.update

import android.net.Uri
import java.io.File

/** A verified download. It outlives the page, which closes while CarPlay runs. */
internal class ReadyUpdate(val release: UpdateRelease, val file: File, val savedPath: String?, val savedUri: Uri?) {
    companion object {
        // shortcut: lost with the process, save it to disk if drivers must download again after Close.
        // An installed update also ends the process, so this never offers a version that is already installed.
        @Volatile var current: ReadyUpdate? = null
            get() = field?.takeIf { it.file.isFile }
    }
}
