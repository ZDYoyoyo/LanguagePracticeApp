package io.github.zdyoyoyo.englishpractice

import io.github.zdyoyoyo.englishpractice.sync.CloudSync
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignInErrorTest {
    @Test
    fun `google config errors reported as cancellation are detected`() {
        assertTrue(CloudSync.looksLikeConfigError("[16] Account reauth failed."))
        assertTrue(CloudSync.looksLikeConfigError("activity is cancelled by the user. [28444] Developer console is not set up correctly.".let { "[28444] $it" }))
        assertFalse(CloudSync.looksLikeConfigError("activity is cancelled by the user."))
        assertFalse(CloudSync.looksLikeConfigError(null))
    }
}
