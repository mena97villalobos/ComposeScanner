// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding

import com.mena97villalobos.scanner.BarcodeEncodingError

/**
 * Thrown by format encoders to report a typed [error]; [guardEncoding] turns it into a
 * `BarcodeEncodingResult.Failure`. It never escapes the library. Its message is [error]'s message,
 * which never contains the contents.
 */
internal class EncodeFailure(val error: BarcodeEncodingError) : Exception(error.message)
