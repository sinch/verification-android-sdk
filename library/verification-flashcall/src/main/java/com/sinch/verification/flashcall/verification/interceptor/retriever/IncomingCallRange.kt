package com.sinch.verification.flashcall.verification.interceptor.retriever

/**
 * Validated range of numbers a flashcall is placed from, in the format expected by the Google Play
 * services Incoming Call Retriever API: `+<countryCode><prefix><suffix>` where
 * `startRange <= suffix <= endRange`.
 * @property countryCode Country calling code without the leading `+`.
 * @property prefix Fixed digits following [countryCode], possibly empty.
 * @property startRange First (inclusive) suffix of the range.
 * @property endRange Last (inclusive) suffix of the range, same length as [startRange].
 */
internal data class IncomingCallRange(
    val countryCode: String,
    val prefix: String,
    val startRange: String,
    val endRange: String
) {

    companion object {

        private const val MAX_COUNTRY_CODE_LENGTH = 3

        /**
         * Creates the range from the API fields.
         * @return The range or null if any of the fields is missing or invalid.
         */
        fun createOrNull(
            countryCode: String?,
            prefix: String?,
            startRange: String?,
            endRange: String?
        ): IncomingCallRange? {
            val normalizedCountryCode = countryCode?.trim()?.removePrefix("+") ?: return null
            val normalizedPrefix = prefix?.trim().orEmpty()
            val start = startRange?.trim() ?: return null
            val end = endRange?.trim() ?: return null
            val isValid = normalizedCountryCode.isDigitsOnly() &&
                normalizedCountryCode.length <= MAX_COUNTRY_CODE_LENGTH &&
                (normalizedPrefix.isEmpty() || normalizedPrefix.isDigitsOnly()) &&
                start.isDigitsOnly() &&
                end.isDigitsOnly() &&
                start.length == end.length &&
                start <= end // Same length digit strings compare like numbers.
            return if (isValid) {
                IncomingCallRange(normalizedCountryCode, normalizedPrefix, start, end)
            } else {
                null
            }
        }

        private fun String.isDigitsOnly() = isNotEmpty() && all { it in '0'..'9' }
    }
}
