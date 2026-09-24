/*
 * Copyright 2006-2007 Jeremias Maerki.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modifications Copyright 2026 Bryan Mena: ported to Kotlin Multiplatform from zxing/zxing
 * core/src/main/java/com/google/zxing/datamatrix/encoder/TextEncoder.java at tag zxing-3.5.4
 * (f651b0a0). Changes: Kotlin syntax; an int buffer instead of a StringBuilder.
 */
package com.mena97villalobos.scanner.encoding.datamatrix

/**
 * Text encodation: C40 with the letter cases swapped, so lower case is in the basic set and upper
 * case needs Shift 3.
 */
internal class DmTextEncoder : DmC40Encoder() {

    override val encodingMode: Int
        get() = DmHighLevelEncoder.TEXT_ENCODATION

    override fun encodeChar(c: Char, sb: DmIntBuffer): Int {
        if (c == ' ') {
            sb.add(3)
            return 1
        }
        if (c in '0'..'9') {
            sb.add(c.code - 48 + 4)
            return 1
        }
        if (c in 'a'..'z') {
            sb.add(c.code - 97 + 14)
            return 1
        }
        if (c < ' ') {
            sb.add(0) // Shift 1 Set
            sb.add(c.code)
            return 2
        }
        if (c <= '/') {
            sb.add(1) // Shift 2 Set
            sb.add(c.code - 33)
            return 2
        }
        if (c <= '@') {
            sb.add(1) // Shift 2 Set
            sb.add(c.code - 58 + 15)
            return 2
        }
        if (c in '['..'_') {
            sb.add(1) // Shift 2 Set
            sb.add(c.code - 91 + 22)
            return 2
        }
        if (c == '`') {
            sb.add(2) // Shift 3 Set
            sb.add(0) // '`' - 96 == 0
            return 2
        }
        if (c <= 'Z') {
            sb.add(2) // Shift 3 Set
            sb.add(c.code - 65 + 1)
            return 2
        }
        if (c.code <= 127) {
            sb.add(2) // Shift 3 Set
            sb.add(c.code - 123 + 27)
            return 2
        }
        sb.add(1) // Shift 2
        sb.add(0x1e) // Upper Shift
        var len = 2
        len += encodeChar((c.code - 128).toChar(), sb)
        return len
    }
}
