package app.saypurse.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApiErrorTest {
    private val daily = """[{"error":{"code":429,"message":"Quota exceeded","status":"RESOURCE_EXHAUSTED",""" +
        """"details":[{"violations":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"}]}]}}]"""
    private val perMinute = """{"error":{"code":429,"message":"Slow down",""" +
        """"details":[{"violations":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier"}]}]}}"""

    @Test fun `reads the message from Gemini's list-wrapped error`() =
        assertEquals("Quota exceeded", apiError(daily))

    @Test fun `a daily quota error is the daily limit`() =
        assertTrue(ApiException(429, "Quota exceeded", daily).isDailyLimit)

    @Test fun `a per-minute quota error is not`() =
        assertFalse(ApiException(429, "Slow down", perMinute).isDailyLimit)

    @Test fun `other refusals are not`() =
        assertFalse(ApiException(401, "Bad key").isDailyLimit)
}
