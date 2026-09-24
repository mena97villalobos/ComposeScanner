package com.mena97villalobos.scanner

import kotlin.test.Test

/**
 * The JVM part of the spec F.5 fuzz campaign: [EncodeFuzz] over [JVM_STRINGS] more seeded strings
 * (and as many byte arrays), each encoded in every format with random options. Together with the
 * strings [EncodeFuzzTest] runs on every platform, the JVM covers 10,000 strings. They run here
 * rather than in commonTest because a Kotlin/Native debug test binary is far slower.
 */
class EncodeFuzzJvmTest {

    @Test
    fun tenThousandRandomInputsNeverThrowNeverFailUnexpectedlyAndAreDeterministic() {
        val stats = EncodeFuzz.run(seed = JVM_SEED, strings = JVM_STRINGS)
        println("EncodeFuzzJvmTest: $stats")
        stats.assertCoverage()
    }

    private companion object {
        const val JVM_SEED: Long = 0xF022_0001
        const val JVM_STRINGS: Int = 9_700
    }
}
