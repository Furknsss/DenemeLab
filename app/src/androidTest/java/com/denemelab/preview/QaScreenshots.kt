package com.denemelab.preview

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry

/** Shell-owned directory survives Gradle's automatic app uninstall.
 * Only synthetic QA fixtures are captured by these instrumentation tests.
 */
object QaScreenshots {
    private fun shell(command:String):String {
        val fd=InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText() }
    }
    fun capture(name:String) {
        require(name.matches(Regex("[a-z0-9-]+\\.png")))
        val path="/sdcard/Download/denemelab-qa/"+name
        val result=shell("mkdir -p /sdcard/Download/denemelab-qa && screencap -p "+path+" && test -s "+path+" && echo QA_CAPTURE_OK")
        check(result.contains("QA_CAPTURE_OK")) { "Screenshot capture failed: "+name+" "+result }
    }
}
