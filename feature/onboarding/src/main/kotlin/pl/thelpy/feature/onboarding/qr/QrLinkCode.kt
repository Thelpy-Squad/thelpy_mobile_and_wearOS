package pl.thelpy.feature.onboarding.qr

import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import pl.thelpy.core.designsystem.component.CODE_LENGTH
import pl.thelpy.core.designsystem.component.sanitizeCode

/** QR payload of a link code (T-080): `thelpy://link?code=K7M4QX`; the scheme and host are case-insensitive. */
private const val LINK_URI_PREFIX = "thelpy://link"
private const val CODE_PARAMETER = "code"

/** Position of the optional separator in a code written as `K7M-4QX` or `K7M 4QX` (3 + 3, SPEC §4 C20). */
private const val SEPARATOR_INDEX = 3

/**
 * Link code in a scanned QR text, or `null` if the text is not a Thelpy link code. Accepts the link URI
 * `thelpy://link?code=XXXXXX` (also `thelpy://link/?…`, other query parameters ignored) and a raw code of six ASCII
 * letters or digits, optionally written 3 + 3 with `-` or a space. Anything longer or shorter is rejected rather
 * than cut, so another QR (a web address, a Wi-Fi code) never turns into a wrong code. The result is passed through
 * [sanitizeCode], exactly like a typed code.
 */
internal fun parseLinkCode(text: String): String? {
    val trimmed = text.trim()
    val candidate =
        if (trimmed.startsWith(LINK_URI_PREFIX, ignoreCase = true)) {
            codeParameter(trimmed.substring(LINK_URI_PREFIX.length))
        } else {
            trimmed
        }
    return candidate?.takeIf(::isWrittenLinkCode)?.let(::sanitizeCode)
}

/** The `code` query parameter of what follows `thelpy://link`; `null` for another path or no parameter. */
private fun codeParameter(afterHost: String): String? {
    val rest = afterHost.removePrefix("/")
    if (!rest.startsWith('?')) return null
    return rest
        .substring(1)
        .substringBefore('#')
        .split('&')
        .firstNotNullOfOrNull { parameter ->
            val name = parameter.substringBefore('=')
            if (name == CODE_PARAMETER && '=' in parameter) parameter.substringAfter('=') else null
        }
}

private fun isWrittenLinkCode(candidate: String): Boolean {
    val compact =
        if (candidate.length == CODE_LENGTH + 1 && candidate[SEPARATOR_INDEX] in SEPARATORS) {
            candidate.removeRange(SEPARATOR_INDEX, SEPARATOR_INDEX + 1)
        } else {
            candidate
        }
    return compact.length == CODE_LENGTH && compact.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }
}

private const val SEPARATORS = "- "

/**
 * Decodes a QR code in a camera frame and returns its link code ([parseLinkCode]), or `null` if the frame holds no
 * readable QR or the QR is not a Thelpy code. Pure function on the luminance (Y) plane: [luminance] has [height]
 * rows of [rowStride] bytes, of which the first [width] are pixels (CameraX `YUV_420_888` plane 0; the last row may
 * be shorter). The frame is only read, never copied elsewhere, stored or sent. QR codes decode in any rotation.
 */
internal fun decodeLinkCode(
    luminance: ByteArray,
    width: Int,
    height: Int,
    rowStride: Int = width,
): String? {
    val valid = width > 0 && height > 0 && rowStride >= width && luminance.size >= (height - 1) * rowStride + width
    if (!valid) return null
    val source =
        PlanarYUVLuminanceSource(luminance, rowStride, height, 0, 0, width, height, false)
    val text =
        try {
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
        } catch (_: ReaderException) {
            null
        }
    return text?.let(::parseLinkCode)
}
