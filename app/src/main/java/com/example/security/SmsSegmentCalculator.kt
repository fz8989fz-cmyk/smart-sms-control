package com.example.security

/**
 * Real 3GPP TS 23.038 GSM-7 vs UCS-2 SMS length and segment calculator.
 */
object SmsSegmentCalculator {

    enum class SmsEncoding {
        GSM_7,
        UCS_2
    }

    data class SegmentEstimate(
        val encoding: SmsEncoding,
        val characterCount: Int,
        val septetOrUnitCount: Int,
        val segmentCount: Int,
        val singleSegmentLimit: Int,
        val remainingInCurrentSegment: Int
    )

    // Standard 3GPP TS 23.038 GSM-7 Basic Character Set (excluding control chars except LF/CR)
    private const val GSM7_BASIC =
        "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞ\u001BÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà"

    // GSM-7 Extension Table characters (each consumes 2 septets: ESC + char)
    private const val GSM7_EXT = "^{}\\[~]|€"

    fun analyze(text: String): SegmentEstimate {
        var isGsm7 = true
        var septets = 0

        for (ch in text) {
            if (GSM7_BASIC.indexOf(ch) >= 0) {
                septets += 1
            } else if (GSM7_EXT.indexOf(ch) >= 0) {
                septets += 2
            } else {
                isGsm7 = false
                break
            }
        }

        return if (isGsm7) {
            val segments = when {
                septets == 0 -> 1
                septets <= 160 -> 1
                else -> (septets + 152) / 153
            }
            val limit = if (segments == 1) 160 else segments * 153
            SegmentEstimate(
                encoding = SmsEncoding.GSM_7,
                characterCount = text.length,
                septetOrUnitCount = septets,
                segmentCount = segments,
                singleSegmentLimit = 160,
                remainingInCurrentSegment = (limit - septets).coerceAtLeast(0)
            )
        } else {
            val chars = text.length
            val segments = when {
                chars == 0 -> 1
                chars <= 70 -> 1
                else -> (chars + 66) / 67
            }
            val limit = if (segments == 1) 70 else segments * 67
            SegmentEstimate(
                encoding = SmsEncoding.UCS_2,
                characterCount = chars,
                septetOrUnitCount = chars,
                segmentCount = segments,
                singleSegmentLimit = 70,
                remainingInCurrentSegment = (limit - chars).coerceAtLeast(0)
            )
        }
    }
}
