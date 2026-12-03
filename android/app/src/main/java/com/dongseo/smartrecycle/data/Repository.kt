package com.dongseo.smartrecycle.data

import android.content.Context
import android.graphics.Bitmap
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dongseo.smartrecycle.BuildConfig
import com.dongseo.smartrecycle.ml.ImageUtils
import com.dongseo.smartrecycle.ml.LocalResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

private val Context.dataStore by preferencesDataStore(name = "settings")
private val KEY_REGION = stringPreferencesKey("region")
private val KEY_THEME = stringPreferencesKey("theme_mode")
private val KEY_SERVER = stringPreferencesKey("server_url")
private val KEY_STYLE = stringPreferencesKey("app_style")
private val KEY_SEARCHES = stringPreferencesKey("recent_searches") // 최근 검색어 (줄바꿈으로 구분)
private const val MAX_SEARCHES = 10

/** 설정 화면 '연결 확인' 결과 */
data class ServerCheck(val ok: Boolean, val message: String)

/** 화면 모드: 휴대폰 설정을 따르거나, 라이트/다크로 고정 (앱을 다시 켜도 유지) */
enum class ThemeMode(val label: String) { SYSTEM("휴대폰 설정 따르기"), LIGHT("라이트 모드"), DARK("다크 모드") }

/** 테마 (색 + 글꼴 조합). 화면 모드(라이트/다크)와 따로 고르며, 앱을 다시 켜도 유지 */
enum class AppStyle(val label: String, val note: String) {
    OCEAN("오션", "남색 · Pretendard"),
    CREAM("크림", "크림과 숲 초록 · 세리프 제목(고운바탕)"),
    CHARCOAL("차콜", "먹색과 주황 포인트 · IBM Plex Sans KR"),
    LAVENDER("라벤더", "연보라와 자두색 · 둥근 글꼴(고운돋움)"),
}

const val DEFAULT_REGION = "전국 공통"

class Repository(private val context: Context) {

    // 설정에서 서버 주소를 바꾸면 다음 요청부터 새 주소를 쓰도록 매번 현재 연결을 가져옴
    private val api: ApiService get() = ApiClient.service

    /** 저장된 서버 주소 (없으면 build.gradle.kts의 BASE_URL) */
    val serverUrl: Flow<String> = context.dataStore.data.map { it[KEY_SERVER] ?: BuildConfig.BASE_URL }

    suspend fun saveServerUrl(url: String) {
        context.dataStore.edit { it[KEY_SERVER] = url }
    }

    /** 입력한 주소의 서버가 응답하는지 확인 (/health) */
    suspend fun checkServer(url: String): ServerCheck = try {
        val h = ApiClient.checkService(url).health()
        val model = h["llm_model"]?.toString()
        val mock = h["llm_mock"] == true
        ServerCheck(true, "연결됐어요" + when {
            mock -> " · LLM 키 없음(Mock)"
            model != null -> " · $model"
            else -> ""
        })
    } catch (e: java.net.SocketTimeoutException) {
        ServerCheck(false, "응답이 없어요. 주소와 포트, 같은 와이파이인지 확인해 주세요.")
    } catch (e: java.net.ConnectException) {
        ServerCheck(false, "연결이 거부됐어요. PC에서 서버가 켜져 있는지, 방화벽에서 포트가 열려 있는지 확인해 주세요.")
    } catch (e: java.net.UnknownHostException) {
        ServerCheck(false, "주소를 찾지 못했어요. 주소를 다시 확인해 주세요.")
    } catch (e: Exception) {
        ServerCheck(false, "연결하지 못했어요. 주소를 다시 확인해 주세요.")
    }

    val region: Flow<String> = context.dataStore.data.map { it[KEY_REGION] ?: DEFAULT_REGION }

    suspend fun saveRegion(region: String) {
        context.dataStore.edit { it[KEY_REGION] = region }
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        prefs[KEY_THEME]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.SYSTEM
    }

    suspend fun saveThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[KEY_THEME] = mode.name }
    }

    val appStyle: Flow<AppStyle> = context.dataStore.data.map { prefs ->
        prefs[KEY_STYLE]?.let { name -> AppStyle.entries.firstOrNull { it.name == name } } ?: AppStyle.OCEAN
    }

    suspend fun saveAppStyle(style: AppStyle) {
        context.dataStore.edit { it[KEY_STYLE] = style.name }
    }

    /** 최근 검색어 (최신순, 최대 10개). 앱을 다시 켜도 유지 */
    val searches: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[KEY_SEARCHES]?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
    }

    suspend fun addSearch(query: String) = editSearches { list -> (listOf(query) + list.filter { it != query }).take(MAX_SEARCHES) }
    suspend fun removeSearch(query: String) = editSearches { list -> list.filter { it != query } }
    suspend fun clearSearches() = editSearches { emptyList() }

    private suspend fun editSearches(change: (List<String>) -> List<String>) {
        context.dataStore.edit { prefs ->
            val now = prefs[KEY_SEARCHES]?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
            prefs[KEY_SEARCHES] = change(now).joinToString("\n")
        }
    }

    /** 직접 검색: 품목·재질 이름으로 버리는 방법 (사진 판독 없음) */
    suspend fun search(query: String, region: String): GuideResponse {
        if (BuildConfig.USE_MOCK_SERVER) {
            delay(300)
            return GuideResponse(
                requestId = "mock-search", material = "플라스틱", item = query, finalLabel = "플라스틱", search = true,
                preSteps = listOf("[Mock] 내용물 비우기"), method = "[Mock] 플라스틱 수거함", sources = listOf("Mock 응답 – 실제 규정 아님"),
            )
        }
        return api.search(SearchRequest(query, region))
    }

    suspend fun regions(): List<String> {
        if (BuildConfig.USE_MOCK_SERVER) return listOf(DEFAULT_REGION, "부산광역시 사상구")
        return try {
            api.regions().regions.orEmpty().ifEmpty { listOf(DEFAULT_REGION) }
        } catch (e: Exception) {
            listOf(DEFAULT_REGION)
        }
    }

    /** forceLlm = true: 앱 모델 결과와 관계없이 서버의 LLM이 사진을 다시 판독 */
    suspend fun guide(bitmap: Bitmap, local: LocalResult, region: String, forceLlm: Boolean = false): GuideResponse {
        if (BuildConfig.USE_MOCK_SERVER) return mockGuide(local, forceLlm)

        val jpeg = withContext(Dispatchers.Default) { ImageUtils.toJpeg(bitmap) }
        val text = "text/plain".toMediaType()
        val image = MultipartBody.Part.createFormData(
            "image", "photo.jpg", jpeg.toRequestBody("image/jpeg".toMediaType())
        )
        return api.guide(
            image = image,
            label = local.label.toRequestBody(text),
            confidence = local.confidence.toString().toRequestBody(text),
            contaminated = (local.contaminated?.toString() ?: "unknown").toRequestBody(text),
            region = region.toRequestBody(text),
            forceLlm = forceLlm.toString().toRequestBody(text),
            probs = com.google.gson.Gson().toJson(local.probs).toRequestBody(text),
        )
    }

    /** '아니오 (직접 입력)': 사용자가 입력한 재질·상태·품목명으로 공식 API·규정을 검색해 안내 받기 */
    suspend fun guideManual(
        requestId: String?, label: String, contaminated: Boolean?, broken: Boolean, item: String?, region: String,
    ): GuideResponse {
        if (BuildConfig.USE_MOCK_SERVER) {
            delay(400)
            return GuideResponse(
                requestId = "mock-manual", material = label, contaminated = contaminated, item = item,
                preSteps = listOf("[Mock] 사전 조치"), method = "[Mock] $label 배출 방법",
                sources = listOf("Mock 응답 – 실제 규정 아님"), manual = true, finalLabel = label,
            )
        }
        return api.guideManual(ManualRequest(requestId ?: "", label, contaminated, broken, item, region))
    }

    /** 사용자가 '결과가 정확함'을 누른 경우: 사진과 재질을 학습 데이터로 저장 요청 */
    suspend fun confirm(requestId: String?, label: String?): Boolean {
        if (BuildConfig.USE_MOCK_SERVER) return true
        if (requestId == null || label == null) return false
        return try {
            api.confirm(ConfirmRequest(requestId, label))["ok"] == true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun feedback(req: FeedbackRequest): Boolean {
        if (BuildConfig.USE_MOCK_SERVER) return true
        return try {
            api.feedback(req); true
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun mockGuide(local: LocalResult, forceLlm: Boolean = false): GuideResponse {
        delay(600)
        return GuideResponse(
            requestId = "mock",
            status = "ok",
            material = local.label,
            contaminated = local.contaminated ?: false,
            preSteps = listOf("내용물 비우기", "물로 헹구기", "라벨 제거", "압착하기"),
            method = "[Mock] 품목별 전용 수거함에 배출",
            sources = listOf("Mock 응답 – 실제 규정 아님"),
            usedLlm = forceLlm || local.confidence < BuildConfig.CONF_THRESHOLD,
            finalLabel = local.label,
            forced = forceLlm,
        )
    }
}
