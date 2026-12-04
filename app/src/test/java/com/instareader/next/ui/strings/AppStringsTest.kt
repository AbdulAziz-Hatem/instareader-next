package com.instareader.next.ui.strings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier
import java.net.JarURLConnection
import java.net.URI
import java.util.jar.JarFile

class AppStringsTest {

    @Test
    fun arabicAndEnglishStrings_initializeCleanlyAndFormatPlaceholders() {
        val locales = listOf(ArabicAppStrings, EnglishAppStrings)
        for (bundle in locales) {
            assertTrue(bundle.appName.isNotBlank())
            assertTrue(bundle.openBookAction("Sample").contains("Sample"))
            assertTrue(bundle.deleteAudiobookConfirm("Sample").contains("Sample"))
            assertTrue(bundle.resumePendingConfirm("Sample").contains("Sample"))
            assertTrue(bundle.modelsCountLabel(5).contains("5"))
            assertTrue(bundle.modelsFetchSuccess(3).contains("3"))
            assertTrue(bundle.ocrErrorBannerPrefix("Timeout").contains("Timeout"))
            assertTrue(bundle.totalPagesLabel(12).contains("12"))
            assertTrue(bundle.photoCountLabel(4).contains("4"))
            assertTrue(bundle.processingPageProgress(2, 10).contains("2"))
            assertTrue(bundle.exportingAudioProgress(1, 5).contains("5"))
            assertTrue(bundle.pageOfTotal(3, 9).contains("3"))
            assertTrue(bundle.sleepTimerMinutes(15).contains("15"))
            assertTrue(bundle.sleepTimerRemaining("14:30").contains("14:30"))
            assertTrue(bundle.recordingTimerLabel("00:12").contains("00:12"))
            assertTrue(bundle.playVoiceNoteAction("Note 1").contains("Note 1"))
            assertTrue(bundle.stopVoiceNoteAction("Note 1").contains("Note 1"))
            assertTrue(bundle.exportSuccess("/tmp/out.wav").contains("/tmp/out.wav"))
            assertTrue(bundle.exportFailed("IO").contains("IO"))
            assertEquals(4, bundle.tutorialSections.size)
            assertTrue(bundle.tutorialSections.all { it.title.isNotBlank() && it.body.isNotBlank() })
        }

        assertEquals(ArabicAppStrings, ArabicAppStrings)
        assertNotEquals(ArabicAppStrings, EnglishAppStrings)
        assertEquals("AppStrings(appName=InstaReader Next)", ArabicAppStrings.toString())
    }

    @Test
    fun compiledClasses_stayWellUnderDexArgumentRegisterLimit() {
        val loader = AppStrings::class.java.classLoader ?: error("Missing class loader")
        val roots = loader.getResources("com/instareader/next").toList()
        assertTrue("Expected compiled classes on test classpath", roots.isNotEmpty())

        var inspectedClasses = 0
        var maxRegisterWords = 0
        val seenNames = HashSet<String>()
        val offenders = mutableListOf<String>()

        fun inspectClass(className: String) {
            if (!seenNames.add(className)) return
            val clazz = Class.forName(className, false, loader)
            inspectedClasses++

            for (ctor in clazz.declaredConstructors) {
                val words = parameterRegisterWords(ctor.parameterTypes) + 1
                if (words > maxRegisterWords) maxRegisterWords = words
                if (words > MAX_SAFE_REGISTER_WORDS) {
                    offenders += "${clazz.name}.<init> ($words register words)"
                }
            }

            for (method in clazz.declaredMethods) {
                val receiverSlot = if (Modifier.isStatic(method.modifiers)) 0 else 1
                val words = parameterRegisterWords(method.parameterTypes) + receiverSlot
                if (words > maxRegisterWords) maxRegisterWords = words
                if (words > MAX_SAFE_REGISTER_WORDS) {
                    offenders += "${clazz.name}.${method.name} ($words register words)"
                }
            }
        }

        for (url in roots) {
            when (url.protocol) {
                "file" -> {
                    val rootDir = File(URI(url.toString()))
                    val classesRoot = rootDir.parentFile?.parentFile?.parentFile ?: continue
                    if (!rootDir.isDirectory) continue
                    rootDir.walkTopDown()
                        .filter { it.isFile && it.extension == "class" }
                        .forEach { classFile ->
                            val rel = classFile.relativeTo(classesRoot).path.removeSuffix(".class")
                            inspectClass(rel.replace(File.separatorChar, '.'))
                        }
                }
                "jar" -> {
                    val conn = url.openConnection() as? JarURLConnection ?: continue
                    val jarFile = File(conn.jarFileURL.toURI())
                    if (!jarFile.isFile) continue
                    JarFile(jarFile).use { jar ->
                        val entries = jar.entries()
                        while (entries.hasMoreElements()) {
                            val entry = entries.nextElement()
                            val name = entry.name
                            if (!entry.isDirectory &&
                                name.startsWith("com/instareader/next/") &&
                                name.endsWith(".class")
                            ) {
                                inspectClass(name.removeSuffix(".class").replace('/', '.'))
                            }
                        }
                    }
                }
            }
        }

        assertTrue("Expected >= 40 compiled classes, found $inspectedClasses", inspectedClasses >= 40)
        assertTrue(
            "Found methods/constructors near DEX 255-register limit (max seen $maxRegisterWords across $inspectedClasses classes): $offenders",
            offenders.isEmpty()
        )
    }

    private fun parameterRegisterWords(types: Array<Class<*>>): Int =
        types.sumOf { if (it == java.lang.Long.TYPE || it == java.lang.Double.TYPE) 2 else 1 }

    private companion object {
        const val MAX_SAFE_REGISTER_WORDS = 128
    }
}
