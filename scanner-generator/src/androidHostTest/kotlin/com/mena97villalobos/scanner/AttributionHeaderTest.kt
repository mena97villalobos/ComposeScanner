package com.mena97villalobos.scanner

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Enforces the attribution rules for the ZXing-derived barcode generator (spec D.3 #9 and NOTICE
 * section 4) by reading the sources from disk.
 *
 * - Every file under `commonMain/.../encoding/` is either ported, carrying the upstream copyright
 *   ("ZXing authors" or "Jeremias Maerki"), "Modifications Copyright 2026 Bryan Mena" and the
 *   `zxing-3.5.4` tag it was ported from, or starts with `// Original code: not derived from ZXing.`.
 * - Every test source that keeps a ZXing copyright line (a ported ZXing test case) also names the
 *   modifications and the tag.
 *
 * Runs on the JVM only: the Android host test's working directory is the `scanner-generator` module.
 */
class AttributionHeaderTest {

    @Test
    fun everyGeneratorSourceIsAttributedOrMarkedOriginal() {
        val encodingDir = File(sourceRoot(), "commonMain/kotlin/com/mena97villalobos/scanner/encoding")
        val files = encodingDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(files.size > 50, "expected the generator sources under $encodingDir, found ${files.size}")

        val problems = files.mapNotNull { file ->
            val text = file.readText()
            when {
                text.startsWith(ORIGINAL_MARKER) ->
                    if (hasUpstreamCopyright(text)) "${file.name}: marked original but carries a ZXing copyright" else null
                isAttributedPort(text) -> null
                else -> "${file.name}: neither an attributed port nor marked \"$ORIGINAL_MARKER\""
            }
        }
        if (problems.isNotEmpty()) fail(problems.joinToString("\n"))
    }

    @Test
    fun everyPortedTestCaseIsAttributed() {
        val testSets = listOf("commonTest", "androidHostTest", "iosTest")
        val problems = testSets.flatMap { set ->
            File(sourceRoot(), set).walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .filter { hasUpstreamCopyright(it.readText()) }
                .filterNot { isAttributedPort(it.readText()) }
                .map { "$set/${it.name}: keeps a ZXing copyright without the modification notice and tag" }
                .toList()
        }
        if (problems.isNotEmpty()) fail(problems.joinToString("\n"))
    }

    private fun hasUpstreamCopyright(text: String): Boolean =
        UPSTREAM_COPYRIGHT.any { text.contains(it) }

    private fun isAttributedPort(text: String): Boolean =
        hasUpstreamCopyright(text) && text.contains(MODIFICATIONS) && text.contains(TAG)

    /** `scanner-generator/src`, found from the working directory (the module dir under Gradle). */
    private fun sourceRoot(): File {
        val start = File(System.getProperty("user.dir") ?: ".").absoluteFile
        return generateSequence(start) { it.parentFile }
            .flatMap { sequenceOf(File(it, "src"), File(it, "scanner-generator/src")) }
            .firstOrNull { File(it, "commonMain/kotlin/com/mena97villalobos/scanner").isDirectory }
            ?: fail("cannot find scanner-generator/src from $start")
    }

    private companion object {
        const val ORIGINAL_MARKER = "// Original code: not derived from ZXing."
        const val MODIFICATIONS = "Modifications Copyright 2026 Bryan Mena"
        const val TAG = "zxing-3.5.4"
        val UPSTREAM_COPYRIGHT = listOf("ZXing authors", "Jeremias Maerki")
    }
}
