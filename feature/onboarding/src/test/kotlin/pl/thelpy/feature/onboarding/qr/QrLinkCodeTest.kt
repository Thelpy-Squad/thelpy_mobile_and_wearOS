package pl.thelpy.feature.onboarding.qr

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

/** T-080: QR text parsing and decoding of generated QR frames (pure JVM, ZXing encodes the test images). */
internal class QrLinkCodeTest {
    @Test
    fun linkUriGivesTheCode() {
        assertEquals("K7M4QX", parseLinkCode("thelpy://link?code=K7M4QX"))
        assertEquals("K7M4QX", parseLinkCode("THELPY://LINK?code=k7m4qx"))
        assertEquals("K7M4QX", parseLinkCode("thelpy://link/?code=K7M4QX"))
        assertEquals("K7M4QX", parseLinkCode("thelpy://link?v=1&code=K7M4QX&x=y#top"))
        assertEquals("K7M4QX", parseLinkCode("  thelpy://link?code=K7M-4QX\n"))
    }

    @Test
    fun rawCodeIsAccepted() {
        assertEquals("K7M4QX", parseLinkCode("K7M4QX"))
        assertEquals("K7M4QX", parseLinkCode(" k7m4qx "))
        assertEquals("K7M4QX", parseLinkCode("K7M-4QX"))
        assertEquals("K7M4QX", parseLinkCode("K7M 4QX"))
    }

    @Test
    fun otherTextIsRejectedNotCut() {
        listOf(
            "",
            "K7M4Q",
            "K7M4QXA",
            "K7M4QX1234",
            "K7-M4QX",
            "K7M4Q!",
            "ŻÓŁW12",
            "https://example.org/K7M4QX",
            "https://example.org/link?code=K7M4QX",
            "thelpy://link",
            "thelpy://link?code=",
            "thelpy://link?code=K7M4QXX",
            "thelpy://link?kod=K7M4QX",
            "thelpy://linkage?code=K7M4QX",
            "thelpy://moment/K7M4QX",
            "WIFI:S:Dom;T:WPA;P:K7M4QX;;",
        ).forEach { text -> assertNull("\"$text\"", parseLinkCode(text)) }
    }

    @Test
    fun decodesLinkUriQr() {
        val frame = qrFrame("thelpy://link?code=K7M4QX")

        assertEquals("K7M4QX", decodeLinkCode(frame.luminance, frame.width, frame.height))
    }

    @Test
    fun decodesRawCodeQr() {
        val frame = qrFrame("k7m4qx")

        assertEquals("K7M4QX", decodeLinkCode(frame.luminance, frame.width, frame.height))
    }

    @Test
    fun decodesFrameWithRowPaddingAndShortLastRow() {
        val frame = qrFrame("thelpy://link?code=ABC123")
        val stride = frame.width + PADDING
        // Like a CameraX plane: rows of `stride` bytes with junk padding, the last row only `width` bytes long.
        val random = Random(SEED)
        val padded = ByteArray(stride * (frame.height - 1) + frame.width) { random.nextInt().toByte() }
        for (row in 0 until frame.height) {
            frame.luminance.copyInto(padded, row * stride, row * frame.width, (row + 1) * frame.width)
        }

        assertEquals("ABC123", decodeLinkCode(padded, frame.width, frame.height, rowStride = stride))
    }

    @Test
    fun decodesSmallQrInsideLargerRotatedCameraFrame() {
        val qr = qrFrame("thelpy://link?code=K7M4QX", size = QR_SIZE)
        val width = CAMERA_WIDTH
        val height = CAMERA_HEIGHT
        // Grey background, QR rotated by 90° (a phone held sideways) and placed off-centre.
        val frame = ByteArray(width * height) { GREY }
        for (y in 0 until qr.height) {
            for (x in 0 until qr.width) {
                val rotatedX = qr.height - 1 - y
                val rotatedY = x
                frame[(OFFSET_Y + rotatedY) * width + OFFSET_X + rotatedX] = qr.luminance[y * qr.width + x]
            }
        }

        assertEquals("K7M4QX", decodeLinkCode(frame, width, height))
    }

    @Test
    fun foreignQrGivesNoCode() {
        val frame = qrFrame("https://example.org/K7M4QX")

        assertNull(decodeLinkCode(frame.luminance, frame.width, frame.height))
    }

    @Test
    fun frameWithoutQrGivesNoCode() {
        val random = Random(SEED)
        val noise = ByteArray(CAMERA_WIDTH * CAMERA_HEIGHT) { random.nextInt().toByte() }
        val blank = ByteArray(CAMERA_WIDTH * CAMERA_HEIGHT) { GREY }

        assertNull(decodeLinkCode(noise, CAMERA_WIDTH, CAMERA_HEIGHT))
        assertNull(decodeLinkCode(blank, CAMERA_WIDTH, CAMERA_HEIGHT))
    }

    @Test
    fun malformedFrameGivesNoCode() {
        val frame = qrFrame("K7M4QX")

        assertNull(decodeLinkCode(frame.luminance, 0, frame.height))
        assertNull(decodeLinkCode(frame.luminance, frame.width, -1))
        assertNull(decodeLinkCode(frame.luminance, frame.width, frame.height, rowStride = frame.width - 1))
        assertNull(decodeLinkCode(frame.luminance.copyOf(frame.luminance.size - 1), frame.width, frame.height))
    }

    private class Frame(
        val luminance: ByteArray,
        val width: Int,
        val height: Int,
    )

    /** A QR of [text] as an 8-bit luminance frame: dark modules 0, light 255, with a quiet zone. */
    private fun qrFrame(
        text: String,
        size: Int = FRAME_SIZE,
    ): Frame {
        val matrix =
            QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 2))
        val luminance = ByteArray(matrix.width * matrix.height)
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                luminance[y * matrix.width + x] = if (matrix[x, y]) BLACK else WHITE
            }
        }
        return Frame(luminance, matrix.width, matrix.height)
    }

    private companion object {
        const val FRAME_SIZE = 240
        const val QR_SIZE = 160
        const val CAMERA_WIDTH = 640
        const val CAMERA_HEIGHT = 480
        const val OFFSET_X = 300
        const val OFFSET_Y = 120
        const val PADDING = 64
        const val SEED = 27
        const val BLACK: Byte = 0
        const val WHITE: Byte = -1
        const val GREY: Byte = 0x80.toByte()
    }
}
