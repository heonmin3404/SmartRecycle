package com.dongseo.smartrecycle.data

import com.dongseo.smartrecycle.BuildConfig
import com.google.gson.annotations.SerializedName
import okhttp3.MultipartBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import java.util.concurrent.TimeUnit

/** 서버 /guide 응답 (보고서의 정형화된 JSON 안내) */
// Gson은 Kotlin 기본값을 무시하므로 응답에 없는 필드는 null이 될 수 있어 nullable로 선언
data class GuideResponse(
    @SerializedName("request_id") val requestId: String? = null,
    @SerializedName("status") val status: String? = "ok",         // ok | uncertain | error
    @SerializedName("material") val material: String? = null,
    @SerializedName("contaminated") val contaminated: Boolean? = null,
    @SerializedName("broken") val broken: Boolean? = null,       // 깨짐 여부 (LLM 재판단 시)
    @SerializedName("item") val item: String? = null,            // 구체적 품목명 (예: 소주병)
    @SerializedName("official") val official: OfficialInfo? = null, // 공공데이터 공식 배출 정보
    @SerializedName("pre_steps") val preSteps: List<String>? = null,
    @SerializedName("method") val method: String? = null,
    @SerializedName("sources") val sources: List<String>? = null,
    @SerializedName("used_llm") val usedLlm: Boolean? = false,
    @SerializedName("llm_failed") val llmFailed: Boolean? = false,  // LLM 재확인 실패 (한도 초과·503 등)
    @SerializedName("forced") val forced: Boolean? = false,      // 사용자가 AI 재판독을 요청한 결과
    @SerializedName("final_label") val finalLabel: String? = null, // 최종 재질 (6종 중 하나, 학습 라벨로 사용)
    @SerializedName("manual") val manual: Boolean? = false,      // 사용자가 직접 입력한 정보로 만든 결과
    @SerializedName("search") val search: Boolean? = false,      // 사진 없이 품목명으로 검색한 결과
    @SerializedName("low_confidence") val lowConfidence: Boolean? = false, // 검색: AI가 애매하다고 판단 (여러 재질 등)
    @SerializedName("message") val message: String? = null,
    @SerializedName("server_ms") val serverMs: Long? = null,
)

data class SearchRequest(val query: String, val region: String)

/** 기후에너지환경부 분리배출 정보조회 서비스 결과 */
data class OfficialInfo(
    @SerializedName("itemNm") val itemNm: String? = null,
    @SerializedName("dschgMthd") val method: String? = null,
    @SerializedName("source") val source: String? = null,
)

data class RegionsResponse(@SerializedName("regions") val regions: List<String>? = null)

/** '아니오 (직접 입력)'에서 사용자가 입력한 쓰레기 정보 */
data class ManualRequest(
    @SerializedName("request_id") val requestId: String,
    @SerializedName("label") val label: String,
    @SerializedName("contaminated") val contaminated: Boolean?,
    @SerializedName("broken") val broken: Boolean,
    @SerializedName("item") val item: String?,
    @SerializedName("region") val region: String,
)

data class ConfirmRequest(
    @SerializedName("request_id") val requestId: String,
    @SerializedName("label") val label: String,
)

data class FeedbackRequest(
    @SerializedName("request_id") val requestId: String?,
    @SerializedName("predicted") val predicted: String?,
    @SerializedName("correct") val correct: String,
    @SerializedName("region") val region: String,
    @SerializedName("comment") val comment: String = "",
)

interface ApiService {
    @GET("regions")
    suspend fun regions(): RegionsResponse

    @GET("health")
    suspend fun health(): Map<String, Any?>

    @Multipart
    @POST("guide")
    suspend fun guide(
        @Part image: MultipartBody.Part,
        @Part("label") label: RequestBody,
        @Part("confidence") confidence: RequestBody,
        @Part("contaminated") contaminated: RequestBody,
        @Part("region") region: RequestBody,
        @Part("force_llm") forceLlm: RequestBody,
        @Part("probs") probs: RequestBody,  // 재질별 확률 JSON → 서버가 '투명PET 가능성' 등으로 재확인 여부를 정함
    ): GuideResponse

    /** 직접 검색: 사진 없이 품목·재질 이름으로 버리는 방법 찾기 */
    @POST("search")
    suspend fun search(@Body body: SearchRequest): GuideResponse

    @POST("feedback")
    suspend fun feedback(@Body body: FeedbackRequest): Map<String, Any>

    @POST("guide_manual")
    suspend fun guideManual(@Body body: ManualRequest): GuideResponse

    @POST("confirm")
    suspend fun confirm(@Body body: ConfirmRequest): Map<String, Any>
}

/**
 * 서버 연결. 주소는 앱 설정 화면에서 바꿀 수 있으며(재설치·재빌드 불필요),
 * 주소가 바뀌면 다음 요청부터 새 주소로 연결함. 처음 기본값은 build.gradle.kts의 BASE_URL.
 */
object ApiClient {
    private val client: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC }
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)   // LLM 호출이 느릴 수 있음
            .addInterceptor(logging)
            .build()
    }

    /** 연결 확인용: 응답이 없으면 빨리 실패하도록 짧은 시간 제한 */
    private val checkClient: OkHttpClient by lazy {
        client.newBuilder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
    }

    @Volatile var baseUrl: String = BuildConfig.BASE_URL

    private var cachedUrl: String? = null
    private var cached: ApiService? = null

    val service: ApiService
        @Synchronized get() {
            val url = baseUrl
            if (cached == null || cachedUrl != url) {
                cached = build(url, client)
                cachedUrl = url
            }
            return cached!!
        }

    fun checkService(url: String): ApiService = build(url, checkClient)

    private fun build(url: String, c: OkHttpClient): ApiService =
        Retrofit.Builder()
            .baseUrl(url)
            .client(c)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)

    /**
     * 사용자가 입력한 주소를 정리. "192.168.0.15:18080" → "http://192.168.0.15:18080/"
     * 형식이 잘못되면 null.
     */
    fun normalize(input: String): String? {
        var u = input.trim()
        if (u.isEmpty()) return null
        if (!u.startsWith("http://", ignoreCase = true) && !u.startsWith("https://", ignoreCase = true)) u = "http://$u"
        if (!u.endsWith("/")) u += "/"
        return u.toHttpUrlOrNull()?.toString()
    }
}
