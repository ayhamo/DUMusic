/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.sun.jna.Native
import com.sun.jna.Library
import com.sun.jna.Platform
import com.sun.jna.WString

/**
 * ONNX Runtime reports to Microsoft. Its own switch in the API comes too late: by then it may have sent that it was
 * started. Only this environment variable, there before its library is loaded, stops everything.
 */
internal object OnnxReports {
    const val VARIABLE = "ORT_DISABLE_TELEMETRY"

    /** Called before anything of ONNX Runtime. Throws when it can't be done, and then the library must not be loaded. */
    fun off(set: (name: String, value: String) -> Unit = if (isAndroid) ::setOnAndroid else ::setOnPc) = set(VARIABLE, "1")

    private val isAndroid get() = System.getProperty("java.vm.name") == "Dalvik"

    /** By reflection, because this module is built without Android. It throws when the system refuses. */
    private fun setOnAndroid(name: String, value: String) {
        Class.forName("android.system.Os")
            .getMethod("setenv", String::class.java, String::class.java, Boolean::class.javaPrimitiveType)
            .invoke(null, name, value, true)
    }

    /** Java has no way to change its own environment. */
    private fun setOnPc(name: String, value: String) {
        val done =
            if (Platform.isWindows()) {
                Native.load("kernel32", Kernel32::class.java).SetEnvironmentVariableW(WString(name), WString(value))
            } else {
                Native.load(Platform.C_LIBRARY_NAME, C::class.java).setenv(name, value, 1) == 0
            }
        check(done) { "$name not set" }
    }

    @Suppress("FunctionName")
    private interface Kernel32 : Library {
        fun SetEnvironmentVariableW(name: WString, value: WString): Boolean
    }

    private interface C : Library {
        fun setenv(name: String, value: String, replace: Int): Int
    }
}
