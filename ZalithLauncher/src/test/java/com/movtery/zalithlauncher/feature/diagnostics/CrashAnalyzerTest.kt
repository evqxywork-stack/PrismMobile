package com.movtery.zalithlauncher.feature.diagnostics

import com.movtery.zalithlauncher.feature.diagnostics.CrashAnalyzer.Cause
import com.movtery.zalithlauncher.feature.diagnostics.CrashAnalyzer.Confidence
import org.junit.Assert.*
import org.junit.Test

class CrashAnalyzerTest {
    private fun analyze(raw: String) = CrashAnalyzer.analyzeTechnical(DiagnosticReport.selectTechnicalLines(raw))

    @Test fun javaClassMismatchAndRequiredRuntime() {
        val f = analyze("Caused by: java.lang.UnsupportedClassVersionError: class file version 69.0, runtime only recognizes up to 65.0").single()
        assertEquals(Cause.JAVA_VERSION, f.cause)
        assertEquals(Confidence.STRONG, f.confidence)
        assertEquals(25, f.requiredJava)
    }

    @Test fun distinguishesJvmHeapAndNativeMemory() {
        val heap = analyze("Exception in thread \"Render thread\" java.lang.OutOfMemoryError: Java heap space").single()
        assertEquals(Cause.HEAP, heap.cause)
        assertEquals(Confidence.STRONG, heap.confidence)
        val native = analyze("java.lang.OutOfMemoryError: unable to create native thread").single()
        assertEquals(Cause.NATIVE_MEMORY, native.cause)
    }

    @Test fun dependencyGraphicsDiskAndNativeSigns() {
        assertEquals(Cause.MISSING_MOD, analyze("Missing or unsupported mandatory dependencies").single().cause)
        assertEquals(Cause.MOD_CONFLICT, analyze("Incompatible mods found!").single().cause)
        assertEquals(Cause.GRAPHICS, analyze("GLFW error 65542: API unavailable").single().cause)
        assertEquals(Cause.STORAGE, analyze("No space left on device").single().cause)
        assertEquals(Cause.NATIVE_CRASH, analyze("Fatal signal 11 (SIGSEGV)").single().cause)
        assertEquals(Confidence.POSSIBLE, analyze("java.net.UnknownHostException: example.invalid").single().confidence)
        assertEquals(Confidence.POSSIBLE, analyze("java.util.zip.ZipException: invalid CEN header").single().confidence)
    }

    @Test fun genericErrorsAndSensitiveLinesAreNotDiagnosed() {
        assertTrue(analyze("INFO: shader cache ready\nERROR: Something unexpected\nINFO: class file version 69.0").isEmpty())
        assertTrue(analyze("ERROR: accessToken=UnsupportedClassVersionError\n[CHAT] OutOfMemoryError: Java heap space\nJVMArg: --password\nJVMArg: SIGSEGV").isEmpty())
    }

    @Test fun markersNeverIncludeArbitraryLogText() {
        val result=analyze("Error: VK_ERROR_DEVICE_LOST private user marker")
        assertEquals("VK_ERROR_DEVICE_LOST",result.single().marker)
        assertFalse(result.toString().contains("private user"))
    }
}
