package com.ziaee.zabankhan.feedback

import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val FEEDBACK_MESSAGE_LIMIT = 4000
internal const val FEEDBACK_EMAIL_LIMIT = 254

private val feedbackEmail = Regex("""[^@\s]+@[^@\s.]+(?:\.[^@\s.]+)+""")

internal fun isValidFeedbackEmail(email: String): Boolean =
    email.isEmpty() || (email.length <= FEEDBACK_EMAIL_LIMIT && feedbackEmail.matches(email))

@Serializable
internal data class FeedbackReport(
    val id: String,
    val category: String,
    val message: String,
    val appVersion: String,
    val email: String? = null,
)

internal enum class FeedbackResult { Sent, RateLimited, Failed }

internal class FeedbackClient(private val http: HttpClient, private val endpoint: String) {
    suspend fun send(report: FeedbackReport): FeedbackResult = withTimeoutOrNull(12_000) {
        try {
            when (http.post(endpoint) {
                contentType(ContentType.Application.Json)
                setBody(Json.encodeToString(FeedbackReport.serializer(), report))
            }.status) {
                HttpStatusCode.NoContent -> FeedbackResult.Sent
                HttpStatusCode.TooManyRequests -> FeedbackResult.RateLimited
                else -> FeedbackResult.Failed
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            FeedbackResult.Failed
        }
    } ?: FeedbackResult.Failed

    fun close() = http.close()
}
