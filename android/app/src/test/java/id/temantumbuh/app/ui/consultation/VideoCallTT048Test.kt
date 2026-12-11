package id.temantumbuh.app.ui.consultation

import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.domain.model.ConsultationVideo
import id.temantumbuh.app.ui.common.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** TT-048 (ADR 0025): in-app Video Call rules on the Parent app. */
class VideoCallTT048Test {
    @Test fun `only VIDEO_CALL and BOTH services show the video call`() {
        assertTrue(isVideoChannel("VIDEO_CALL"))
        assertTrue(isVideoChannel("BOTH"))
        assertFalse(isVideoChannel("CHAT"))
        assertFalse(isVideoChannel(null))
        assertFalse(isVideoChannel(""))
    }

    @Test fun `server errors map to localized texts`() {
        fun api(code: String) = AppError.Api(503, code, "x")
        assertEquals(UiText.res(R.string.video_error_not_configured), videoErrorText(api("VIDEO_NOT_CONFIGURED")))
        assertEquals(UiText.res(R.string.video_error_unavailable), videoErrorText(api("VIDEO_UNAVAILABLE")))
        assertEquals(UiText.res(R.string.video_error_chat_only), videoErrorText(AppError.Api(409, "VIDEO_NOT_AVAILABLE", "x")))
        assertEquals(UiText.res(R.string.video_error_session_ended), videoErrorText(AppError.Api(409, "SESSION_ENDED", "x")))
        assertEquals(UiText.res(R.string.video_error_offline), videoErrorText(AppError.Offline()))
        assertEquals(UiText.res(R.string.video_error_connect), videoErrorText(IllegalStateException()))
    }

    @Test fun `the token is never part of the string form`() {
        val v = ConsultationVideo(url = "ws://x", room = "tt-1", token = "secret-token-value")
        assertFalse(v.toString().contains("secret-token-value"))
    }
}
