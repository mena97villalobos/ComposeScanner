/*
 * Copyright 2008 ZXing authors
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
 * core/src/main/java/com/google/zxing/qrcode/encoder/Encoder.java at tag zxing-3.5.4 (f651b0a0).
 * Changes: encodes SymbolInput bytes (mode chosen from the byte values, ECI from SymbolInput.eci);
 * the version is the smallest in minVersion..maxVersion (spec B.3 #9) instead of the two-pass
 * guess or one fixed version; no Kanji, GS1 or MinimalEncoder; codewords are IntArrays;
 * ContentTooLong is thrown as EncodeFailure and other WriterExceptions become
 * IllegalStateException/IllegalArgumentException.
 */
package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.QrCodeOptions
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encoding.EncodeFailure
import com.mena97villalobos.scanner.encoding.SymbolInput
import com.mena97villalobos.scanner.encoding.common.BitArray
import com.mena97villalobos.scanner.encoding.common.Fields
import com.mena97villalobos.scanner.encoding.common.reedSolomonEncode

/**
 * Encodes [input] as a QR code: the smallest version in `options.minVersion..options.maxVersion`
 * at `options.errorCorrection`, with the ISO/IEC 18004 mask choice unless [maskOverride] (0..7, a
 * test hook) forces one. When `input.eci` is non-null, an ECI segment precedes byte-mode data;
 * numeric and alphanumeric payloads never carry one, as in ZXing. Returns
 * `encodedContents = null` (the dispatcher fills it in) and throws [EncodeFailure] with
 * `ContentTooLong` when the data does not fit. The options have already been validated.
 *
 * The whole payload is one segment in the densest single mode that covers every byte (numeric,
 * alphanumeric or byte); see [encodeQrSymbol].
 */
internal fun encodeQrCode(input: SymbolInput, options: QrCodeOptions, maskOverride: Int? = null): BarcodeMatrix =
    encodeQrSymbol(input, options.errorCorrection, options.minVersion, options.maxVersion, maskOverride)
        .toBarcodeMatrix()

/**
 * Encodes [input] as a QR code and returns it with the parameters that produced it.
 *
 * - **Mode:** [chooseMode] over the byte values: numeric if every byte is an ASCII digit,
 *   alphanumeric if every byte is in the 45-character set, byte mode otherwise (always for
 *   non-ASCII). One segment; mixed-mode optimisation (ZXing's `MinimalEncoder`) is not ported.
 * - **ECI:** `input.eci` is announced (mode `0111` plus an 8-bit designator) before a byte-mode
 *   segment. Numeric and alphanumeric data read the same in every ASCII-compatible character set,
 *   so, as in ZXing, no ECI is written for them.
 * - **Version:** the smallest in [minVersion]..[maxVersion] whose data capacity at [ecLevel] holds
 *   the bits, with the character count width of that version (spec B.3 #9). For 1..40 this is the
 *   version ZXing's `Encoder.encode` picks whenever ZXing succeeds.
 * - **Mask:** [maskOverride], or the lowest total penalty of [QrMask]'s four rules (ties go to the
 *   lower mask number).
 *
 * @throws EncodeFailure with `ContentTooLong(QR_CODE)` when no version in range holds the data.
 * @throws IllegalArgumentException if the version bounds are not 1 ≤ [minVersion] ≤ [maxVersion] ≤ 40,
 *   [maskOverride] is not in 0..7, or `input.eci` is not in 0..127.
 */
internal fun encodeQrSymbol(
    input: SymbolInput,
    ecLevel: QrErrorCorrection,
    minVersion: Int = 1,
    maxVersion: Int = 40,
    maskOverride: Int? = null,
): QrSymbol {
    require(minVersion in 1..40 && maxVersion in minVersion..40) {
        "version bounds must satisfy 1 <= min <= max <= 40, were $minVersion..$maxVersion"
    }
    require(maskOverride == null || QrSymbol.isValidMaskPattern(maskOverride)) { "Invalid mask pattern: $maskOverride" }
    val content = input.bytes

    // Pick an encoding mode appropriate for the content. Note that this will not attempt to use
    // multiple modes / segments even if that were more efficient.
    val mode = chooseMode(content)

    // This will store the header information, like mode and
    // length, as well as "header" segments like an ECI segment.
    val headerBits = BitArray()

    // Append ECI segment if applicable
    val eci = input.eci
    if (mode == QrMode.BYTE && eci != null) {
        appendECI(eci, headerBits)
    }

    // (With ECI in place,) Write the mode marker
    appendModeInfo(mode, headerBits)

    // Collect data within the main segment, separately, to count its size if needed. Don't add it to
    // main payload yet.
    val dataBits = BitArray()
    appendBytes(content, mode, dataBits)

    val version = chooseVersion(ecLevel, mode, headerBits, dataBits, minVersion, maxVersion)
        ?: throw EncodeFailure(BarcodeEncodingError.ContentTooLong(BarcodeFormat.QR_CODE))

    val headerAndDataBits = BitArray()
    headerAndDataBits.appendBitArray(headerBits)
    // Find "length" of main segment and write it
    val numLetters = if (mode == QrMode.BYTE) dataBits.sizeInBytes else content.size
    appendLengthInfo(numLetters, version, mode, headerAndDataBits)
    // Put data together into the overall payload
    headerAndDataBits.appendBitArray(dataBits)

    val ecBlocks = version.getECBlocksForLevel(ecLevel)
    val numDataBytes = version.totalCodewords - ecBlocks.totalECCodewords

    // Terminate the bits properly.
    terminateBits(numDataBytes, headerAndDataBits)

    // Interleave data bits with error correction code.
    val finalBits = interleaveWithECBytes(
        headerAndDataBits,
        version.totalCodewords,
        numDataBytes,
        ecBlocks.numBlocks,
    )

    //  Choose the mask pattern.
    val dimension = version.dimensionForVersion
    val matrix = QrByteMatrix(dimension, dimension)
    val maskPattern = maskOverride ?: chooseMaskPattern(finalBits, ecLevel, version, matrix)

    // Build the matrix.
    QrMatrixBuilder.buildMatrix(finalBits, ecLevel, version, maskPattern, matrix)
    return QrSymbol(mode, ecLevel, version, maskPattern, matrix)
}

// The original table is defined in the table 5 of JISX0510:2004 (p.19).
/** Value of each ASCII code 0x00..0x5F in alphanumeric mode (ISO/IEC 18004 Table 5), or -1. */
private val ALPHANUMERIC_TABLE = intArrayOf(
    -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, // 0x00-0x0f
    -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, // 0x10-0x1f
    36, -1, -1, -1, 37, 38, -1, -1, -1, -1, 39, 40, -1, 41, 42, 43, // 0x20-0x2f
    0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 44, -1, -1, -1, -1, -1, // 0x30-0x3f
    -1, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, // 0x40-0x4f
    25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, -1, -1, -1, -1, -1, // 0x50-0x5f
)

/**
 * The mask penalty calculation is complicated.  See Table 21 of JISX0510:2004 (p.45) for details.
 * Basically it applies four rules and summate all penalties.
 */
internal fun calculateMaskPenalty(matrix: QrByteMatrix): Int =
    QrMask.applyMaskPenaltyRule1(matrix) +
        QrMask.applyMaskPenaltyRule2(matrix) +
        QrMask.applyMaskPenaltyRule3(matrix) +
        QrMask.applyMaskPenaltyRule4(matrix)

/**
 * Returns the smallest version in [minVersion]..[maxVersion] that holds [headerBits], the
 * character count indicator of that version and [dataBits] at [ecLevel], or `null` if none does.
 *
 * Replaces ZXing's `recommendVersion` (a provisional version from the version-1 count width,
 * then a second pass) and its fixed `QR_VERSION` hint (spec B.3 #9). Over 1..40 both give the
 * same version whenever ZXing succeeds: the count width never shrinks as the version grows, so
 * no version below ZXing's choice can fit.
 */
internal fun chooseVersion(
    ecLevel: QrErrorCorrection,
    mode: QrMode,
    headerBits: BitArray,
    dataBits: BitArray,
    minVersion: Int,
    maxVersion: Int,
): QrVersion? {
    for (versionNum in minVersion..maxVersion) {
        val version = QrVersion.forNumber(versionNum)
        if (willFit(calculateBitsNeeded(mode, headerBits, dataBits, version), version, ecLevel)) {
            return version
        }
    }
    return null
}

/** The header, character count indicator and data bits of one segment in a [version] symbol. */
internal fun calculateBitsNeeded(mode: QrMode, headerBits: BitArray, dataBits: BitArray, version: QrVersion): Int =
    headerBits.size + mode.getCharacterCountBits(version) + dataBits.size

/**
 * @return the code point of the table used in alphanumeric mode or
 *  -1 if there is no corresponding code in the table.
 */
internal fun getAlphanumericCode(code: Int): Int =
    if (code in ALPHANUMERIC_TABLE.indices) ALPHANUMERIC_TABLE[code] else -1

/**
 * Choose the best mode by examining the content: [QrMode.NUMERIC] if every byte is an ASCII
 * digit, [QrMode.ALPHANUMERIC] if every byte is in the alphanumeric set, [QrMode.BYTE] otherwise
 * (and for empty content). Bytes above 0x7F always give byte mode.
 */
internal fun chooseMode(content: ByteArray): QrMode {
    var hasNumeric = false
    var hasAlphanumeric = false
    for (b in content) {
        val c = b.toInt() and 0xFF
        if (c >= '0'.code && c <= '9'.code) {
            hasNumeric = true
        } else if (getAlphanumericCode(c) != -1) {
            hasAlphanumeric = true
        } else {
            return QrMode.BYTE
        }
    }
    if (hasAlphanumeric) {
        return QrMode.ALPHANUMERIC
    }
    if (hasNumeric) {
        return QrMode.NUMERIC
    }
    return QrMode.BYTE
}

/** Tries every mask on [matrix] and returns the one with the lowest [calculateMaskPenalty]. */
private fun chooseMaskPattern(
    bits: BitArray,
    ecLevel: QrErrorCorrection,
    version: QrVersion,
    matrix: QrByteMatrix,
): Int {
    var minPenalty = Int.MAX_VALUE // Lower penalty is better.
    var bestMaskPattern = -1
    // We try all mask patterns to choose the best one.
    for (maskPattern in 0 until QrSymbol.NUM_MASK_PATTERNS) {
        QrMatrixBuilder.buildMatrix(bits, ecLevel, version, maskPattern, matrix)
        val penalty = calculateMaskPenalty(matrix)
        if (penalty < minPenalty) {
            minPenalty = penalty
            bestMaskPattern = maskPattern
        }
    }
    return bestMaskPattern
}

/**
 * @return true if the number of input bits will fit in a code with the specified version and
 * error correction level.
 */
internal fun willFit(numInputBits: Int, version: QrVersion, ecLevel: QrErrorCorrection): Boolean {
    // In the following comments, we use numbers of Version 7-H.
    // numBytes = 196
    val numBytes = version.totalCodewords
    // getNumECBytes = 130
    val ecBlocks = version.getECBlocksForLevel(ecLevel)
    val numEcBytes = ecBlocks.totalECCodewords
    // getNumDataBytes = 196 - 130 = 66
    val numDataBytes = numBytes - numEcBytes
    val totalInputBytes = (numInputBits + 7) / 8
    return numDataBytes >= totalInputBytes
}

/**
 * Terminate bits as described in 8.4.8 and 8.4.9 of JISX0510:2004 (p.24): up to four terminator
 * zeros, zero bits to the byte boundary, then the pad bytes 0xEC and 0x11 alternately.
 *
 * @throws IllegalStateException if [bits] exceeds [numDataBytes] bytes.
 */
internal fun terminateBits(numDataBytes: Int, bits: BitArray) {
    val capacity = numDataBytes * 8
    check(bits.size <= capacity) { "data bits cannot fit in the QR Code${bits.size} > $capacity" }
    // Append Mode.TERMINATE if there is enough space (value is 0000)
    var i = 0
    while (i < 4 && bits.size < capacity) {
        bits.appendBit(false)
        ++i
    }
    // Append termination bits. See 8.4.8 of JISX0510:2004 (p.24) for details.
    // If the last byte isn't 8-bit aligned, we'll add padding bits.
    val numBitsInLastByte = bits.size and 0x07
    if (numBitsInLastByte > 0) {
        for (j in numBitsInLastByte until 8) {
            bits.appendBit(false)
        }
    }
    // If we have more space, we'll fill the space with padding patterns defined in 8.4.9 (p.24).
    val numPaddingBytes = numDataBytes - bits.sizeInBytes
    for (j in 0 until numPaddingBytes) {
        bits.appendBits(if ((j and 0x01) == 0) 0xEC else 0x11, 8)
    }
    check(bits.size == capacity) { "Bits size does not equal capacity" }
}

/**
 * Get number of data bytes and number of error correction bytes for block id "blockID", returned
 * as (data bytes, EC bytes). See table 12 in 8.5.1 of JISX0510:2004 (p.30). The last
 * `numTotalBytes % numRSBlocks` blocks hold one more data byte than the others.
 *
 * @throws IllegalStateException if the block structure is inconsistent.
 */
internal fun getNumDataBytesAndNumECBytesForBlockID(
    numTotalBytes: Int,
    numDataBytes: Int,
    numRSBlocks: Int,
    blockID: Int,
): Pair<Int, Int> {
    check(blockID < numRSBlocks) { "Block ID too large" }
    // numRsBlocksInGroup2 = 196 % 5 = 1
    val numRsBlocksInGroup2 = numTotalBytes % numRSBlocks
    // numRsBlocksInGroup1 = 5 - 1 = 4
    val numRsBlocksInGroup1 = numRSBlocks - numRsBlocksInGroup2
    // numTotalBytesInGroup1 = 196 / 5 = 39
    val numTotalBytesInGroup1 = numTotalBytes / numRSBlocks
    // numTotalBytesInGroup2 = 39 + 1 = 40
    val numTotalBytesInGroup2 = numTotalBytesInGroup1 + 1
    // numDataBytesInGroup1 = 66 / 5 = 13
    val numDataBytesInGroup1 = numDataBytes / numRSBlocks
    // numDataBytesInGroup2 = 13 + 1 = 14
    val numDataBytesInGroup2 = numDataBytesInGroup1 + 1
    // numEcBytesInGroup1 = 39 - 13 = 26
    val numEcBytesInGroup1 = numTotalBytesInGroup1 - numDataBytesInGroup1
    // numEcBytesInGroup2 = 40 - 14 = 26
    val numEcBytesInGroup2 = numTotalBytesInGroup2 - numDataBytesInGroup2
    // Sanity checks.
    // 26 = 26
    check(numEcBytesInGroup1 == numEcBytesInGroup2) { "EC bytes mismatch" }
    // 5 = 4 + 1.
    check(numRSBlocks == numRsBlocksInGroup1 + numRsBlocksInGroup2) { "RS blocks mismatch" }
    // 196 = (13 + 26) * 4 + (14 + 26) * 1
    check(
        numTotalBytes ==
            ((numDataBytesInGroup1 + numEcBytesInGroup1) * numRsBlocksInGroup1) +
            ((numDataBytesInGroup2 + numEcBytesInGroup2) * numRsBlocksInGroup2),
    ) { "Total bytes mismatch" }

    return if (blockID < numRsBlocksInGroup1) {
        numDataBytesInGroup1 to numEcBytesInGroup1
    } else {
        numDataBytesInGroup2 to numEcBytesInGroup2
    }
}

/**
 * Interleave "bits" with corresponding error correction bytes. The interleave rule is
 * complicated. See 8.6 of JISX0510:2004 (p.37) for details: every block's data codeword 0, then
 * every block's codeword 1, …, then the EC codewords in the same order.
 *
 * @throws IllegalStateException if [bits] does not hold exactly [numDataBytes] bytes.
 */
internal fun interleaveWithECBytes(
    bits: BitArray,
    numTotalBytes: Int,
    numDataBytes: Int,
    numRSBlocks: Int,
): BitArray {
    // "bits" must have "getNumDataBytes" bytes of data.
    check(bits.sizeInBytes == numDataBytes) { "Number of bits and data bytes does not match" }

    // Step 1.  Divide data bytes into blocks and generate error correction bytes for them. We'll
    // store the divided data bytes blocks and error correction bytes blocks into "blocks".
    var dataBytesOffset = 0
    var maxNumDataBytes = 0
    var maxNumEcBytes = 0

    // Since, we know the number of reedsolmon blocks, we can initialize the vector with the number.
    val blocks = ArrayList<QrBlockPair>(numRSBlocks)

    for (i in 0 until numRSBlocks) {
        val (numDataBytesInBlock, numEcBytesInBlock) =
            getNumDataBytesAndNumECBytesForBlockID(numTotalBytes, numDataBytes, numRSBlocks, i)

        val size = numDataBytesInBlock
        val dataBytes = IntArray(size)
        bits.toBytes(8 * dataBytesOffset, dataBytes, 0, size)
        val ecBytes = generateECBytes(dataBytes, numEcBytesInBlock)
        blocks.add(QrBlockPair(dataBytes, ecBytes))

        maxNumDataBytes = maxOf(maxNumDataBytes, size)
        maxNumEcBytes = maxOf(maxNumEcBytes, ecBytes.size)
        dataBytesOffset += numDataBytesInBlock
    }
    check(numDataBytes == dataBytesOffset) { "Data bytes does not match offset" }

    val result = BitArray()

    // First, place data blocks.
    for (i in 0 until maxNumDataBytes) {
        for (block in blocks) {
            val dataBytes = block.dataBytes
            if (i < dataBytes.size) {
                result.appendBits(dataBytes[i], 8)
            }
        }
    }
    // Then, place error correction blocks.
    for (i in 0 until maxNumEcBytes) {
        for (block in blocks) {
            val ecBytes = block.errorCorrectionBytes
            if (i < ecBytes.size) {
                result.appendBits(ecBytes[i], 8)
            }
        }
    }
    check(numTotalBytes == result.sizeInBytes) { // Should be same.
        "Interleaving error: $numTotalBytes and ${result.sizeInBytes} differ."
    }

    return result
}

/** The [numEcBytesInBlock] Reed-Solomon codewords of [dataBytes] over GF(256)/0x11D, generator base 0. */
internal fun generateECBytes(dataBytes: IntArray, numEcBytesInBlock: Int): IntArray =
    reedSolomonEncode(Fields.QR_256, dataBytes, numEcBytesInBlock)

/** Append mode info. On success, store the result in "bits". */
internal fun appendModeInfo(mode: QrMode, bits: BitArray) {
    bits.appendBits(mode.bits, 4)
}

/**
 * Append length info. On success, store the result in "bits".
 *
 * @throws IllegalStateException if [numLetters] does not fit the count width of [version].
 */
internal fun appendLengthInfo(numLetters: Int, version: QrVersion, mode: QrMode, bits: BitArray) {
    val numBits = mode.getCharacterCountBits(version)
    check(numLetters < (1 shl numBits)) { "$numLetters is bigger than ${(1 shl numBits) - 1}" }
    bits.appendBits(numLetters, numBits)
}

/**
 * Append "bytes" in "mode" mode (encoding) into "bits". On success, store the result in "bits".
 *
 * @throws IllegalArgumentException for [QrMode.ECI], or for content outside the mode's alphabet.
 */
internal fun appendBytes(content: ByteArray, mode: QrMode, bits: BitArray) {
    when (mode) {
        QrMode.NUMERIC -> appendNumericBytes(content, bits)
        QrMode.ALPHANUMERIC -> appendAlphanumericBytes(content, bits)
        QrMode.BYTE -> append8BitBytes(content, bits)
        QrMode.ECI -> throw IllegalArgumentException("Invalid mode: $mode")
    }
}

/** Three digits per 10 bits; a trailing pair takes 7 bits and a trailing digit 4. */
internal fun appendNumericBytes(content: ByteArray, bits: BitArray) {
    val length = content.size
    var i = 0
    while (i < length) {
        val num1 = (content[i].toInt() and 0xFF) - '0'.code
        if (i + 2 < length) {
            // Encode three numeric letters in ten bits.
            val num2 = (content[i + 1].toInt() and 0xFF) - '0'.code
            val num3 = (content[i + 2].toInt() and 0xFF) - '0'.code
            bits.appendBits(num1 * 100 + num2 * 10 + num3, 10)
            i += 3
        } else if (i + 1 < length) {
            // Encode two numeric letters in seven bits.
            val num2 = (content[i + 1].toInt() and 0xFF) - '0'.code
            bits.appendBits(num1 * 10 + num2, 7)
            i += 2
        } else {
            // Encode one numeric letter in four bits.
            bits.appendBits(num1, 4)
            i++
        }
    }
}

/**
 * Two characters per 11 bits (45 · first + second); a trailing character takes 6 bits.
 *
 * @throws IllegalArgumentException if a byte is outside the alphanumeric set.
 */
internal fun appendAlphanumericBytes(content: ByteArray, bits: BitArray) {
    val length = content.size
    var i = 0
    while (i < length) {
        val code1 = getAlphanumericCode(content[i].toInt() and 0xFF)
        require(code1 != -1) { "not an alphanumeric-mode byte at $i" }
        if (i + 1 < length) {
            val code2 = getAlphanumericCode(content[i + 1].toInt() and 0xFF)
            require(code2 != -1) { "not an alphanumeric-mode byte at ${i + 1}" }
            // Encode two alphanumeric letters in 11 bits.
            bits.appendBits(code1 * 45 + code2, 11)
            i += 2
        } else {
            // Encode one alphanumeric letter in six bits.
            bits.appendBits(code1, 6)
            i++
        }
    }
}

/** One byte per 8 bits, as given (no transcoding). */
internal fun append8BitBytes(content: ByteArray, bits: BitArray) {
    for (b in content) {
        bits.appendBits(b.toInt() and 0xFF, 8)
    }
}

/**
 * Appends an ECI header: mode `0111` and the designator [eci] as one byte (ISO/IEC 18004 §7.4.2.2;
 * one byte covers designators 0..127, which includes 3 = ISO-8859-1 and 26 = UTF-8).
 *
 * @throws IllegalArgumentException unless [eci] is in 0..127.
 */
internal fun appendECI(eci: Int, bits: BitArray) {
    require(eci in 0..127) { "only single-byte ECI designators (0..127) are supported, was $eci" }
    bits.appendBits(QrMode.ECI.bits, 4)
    // This is correct for values up to 127, which is all we need now.
    bits.appendBits(eci, 8)
}
