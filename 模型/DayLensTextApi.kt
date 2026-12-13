package com.xihe.daylens.network

import com.google.gson.annotations.SerializedName
import java.net.Proxy
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST

interface DayLensTextApi {
    @POST("api/v1/chat")
    suspend fun chat(@Body request: ChatRequest): SuccessEnvelope<ChatData>

    @POST("api/v1/text/process")
    suspend fun process(@Body request: ProcessRequest): SuccessEnvelope<ProcessData>

    @POST("api/v1/task-drafts")
    suspend fun taskDrafts(@Body request: TaskDraftRequest): SuccessEnvelope<TaskData>
}

object DayLensTextClient {
    fun create(
        apiKey: String,
        baseUrl: String = "http://10.0.2.2:8765/",
    ): DayLensTextApi {
        require(apiKey.length >= 32) { "Set this installation's local API key." }
        require(baseUrl.endsWith('/')) { "Retrofit baseUrl must end with /." }
        val client = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(150, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder()
                    .header("Authorization", "Bearer $apiKey")
                    .header("Accept", "application/json")
                    .build())
            }
            .build()
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(DayLensTextApi::class.java)
    }
}

data class SuccessEnvelope<T>(
    @SerializedName("schema_version") val schemaVersion: String,
    @SerializedName("request_id") val requestId: String,
    val status: String,
    val model: String,
    val data: T,
    val warnings: List<String>,
)

data class Message(val role: String, val content: String)

data class Usage(
    @SerializedName("input_tokens") val inputTokens: Int,
    @SerializedName("output_tokens") val outputTokens: Int,
    @SerializedName("processing_time_ms") val processingTimeMs: Int,
    @SerializedName("finish_reason") val finishReason: String,
)

data class ChatRequest(
    val messages: List<Message>,
    @SerializedName("max_tokens") val maxTokens: Int = 512,
)

data class ChatData(val message: Message, val usage: Usage)

// For extraction use taskDrafts(), whose response is typed as TaskData.
data class ProcessRequest(
    val operation: String, // "summarize" or "rewrite"
    val text: String,
    val instruction: String = "",
)

data class ProcessData(val text: String, val operation: String, val usage: Usage)

data class TextSource(val text: String, val kind: String = "text")

data class TaskDraftRequest(
    val source: TextSource,
    @SerializedName("reference_time") val referenceTime: String? = null,
    val timezone: String = "Asia/Shanghai",
)

data class Evidence(val field: String, val quote: String)

data class TaskDraft(
    @SerializedName("draft_id") val draftId: String,
    val title: String,
    val detail: String,
    val assignee: String,
    @SerializedName("starts_at") val startsAt: String?,
    @SerializedName("due_at") val dueAt: String?,
    val location: String?,
    @SerializedName("party_size") val partySize: Int?,
    @SerializedName("budget_per_person_cny") val budgetPerPersonCny: Double?,
    val commitment: String,
    val evidence: List<Evidence>,
    @SerializedName("missing_fields") val missingFields: List<String>,
    val timezone: String,
    @SerializedName("requires_confirmation") val requiresConfirmation: Boolean,
)

data class TaskData(
    val drafts: List<TaskDraft>,
    @SerializedName("reference_time") val referenceTime: String?,
    val timezone: String,
    val usage: Usage,
)
