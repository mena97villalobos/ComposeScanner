package com.mena97villalobos.scanner.testing

import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeEncodingException
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeMatrix
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.fail

/** Returns the matrix of a `Success`, or fails with the error (which never contains the payload). */
fun BarcodeEncodingResult.assertSuccess(message: String? = null): BarcodeMatrix = when (this) {
    is BarcodeEncodingResult.Success -> matrix
    is BarcodeEncodingResult.Failure -> fail("${prefix(message)}expected Success, got Failure($error)")
}

/** Returns the error of a `Failure` if it is a [T], or fails. */
inline fun <reified T : BarcodeEncodingError> BarcodeEncodingResult.assertFailure(message: String? = null): T {
    val prefix = if (message == null) "" else "$message: "
    return when (this) {
        is BarcodeEncodingResult.Success -> fail("${prefix}expected Failure(${T::class.simpleName}), got Success($matrix)")
        is BarcodeEncodingResult.Failure -> assertIs<T>(error, "${prefix}unexpected error $error")
    }
}

/**
 * Asserts that no developer-facing text derived from [error] (its message, its toString and the
 * message of the exception `getOrThrow` would throw) contains [contents]. [contents] must be at
 * least 4 characters long, so that a match cannot be a coincidence; use a distinctive payload.
 */
fun assertMessageHasNoPayload(contents: String, error: BarcodeEncodingError) {
    require(contents.length >= 4) { "use a distinctive payload of at least 4 characters" }
    val texts = listOf(
        "message" to error.message,
        "toString" to error.toString(),
        "exception message" to exceptionMessage(error),
    )
    for ((what, text) in texts) {
        assertFalse(text.contains(contents), "$what of ${error::class.simpleName} contains the payload")
    }
    if (error is BarcodeEncodingError.Unexpected) {
        val causeMessage = error.cause.message
        if (causeMessage != null && causeMessage.length >= 4) {
            assertFalse(error.message.contains(causeMessage), "Unexpected.message quotes the cause's message")
            assertFalse(error.toString().contains(causeMessage), "Unexpected.toString quotes the cause's message")
        }
    }
}

private fun exceptionMessage(error: BarcodeEncodingError): String {
    val result: BarcodeEncodingResult = BarcodeEncodingResult.Failure(error)
    return try {
        result.getOrThrow()
        fail("getOrThrow did not throw for a Failure")
    } catch (e: BarcodeEncodingException) {
        e.message.orEmpty()
    }
}

private fun prefix(message: String?): String = if (message == null) "" else "$message: "
