package com.dongseo.smartrecycle.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dongseo.smartrecycle.BuildConfig
import com.dongseo.smartrecycle.data.ApiClient
import com.dongseo.smartrecycle.data.DEFAULT_REGION
import com.dongseo.smartrecycle.data.ServerCheck
import com.dongseo.smartrecycle.data.FeedbackRequest
import com.dongseo.smartrecycle.data.GuideResponse
import com.dongseo.smartrecycle.data.HistoryEntry
import com.dongseo.smartrecycle.data.HistoryStore
import com.dongseo.smartrecycle.data.ThemeMode
import com.dongseo.smartrecycle.data.AppStyle
import com.dongseo.smartrecycle.data.Repository
import com.dongseo.smartrecycle.ml.Classifier
import com.dongseo.smartrecycle.ml.ImageUtils
import com.dongseo.smartrecycle.ml.LocalResult
import java.io.IOException
import java.util.UUID
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UiState {
    data object Idle : UiState
    data object History : UiState
    data object Settings : UiState
    data class Loading(val bitmap: Bitmap?) : UiState
    data class Result(
        val bitmap: Bitmap,
        val local: LocalResult,
        val guide: GuideResponse,
        val totalMs: Long,
        val saved: String? = null,  // 학습 데이터로 저장된 경우 안내 문구
        val saving: Boolean = false, // '맞아요'를 누르고 저장 응답을 기다리는 중 (버튼에 진행 표시)
        val historyId: String? = null, // 검색 기록에서의 id (재판독·직접 입력 시 같은 기록을 갱신)
        val fromHistory: Boolean = false, // 검색 기록에서 연 결과면 뒤로가기 시 기록 화면으로
    ) : UiState
    data class Error(val message: String, val canRetry: Boolean = false) : UiState
    /** 직접 검색 입력 화면 (loading = 서버 응답을 기다리는 중) */
    data class Search(val query: String = "", val loading: Boolean = false) : UiState
    /** 직접 검색 결과: 사진·판독 정보 없이 버리는 방법만 */
    data class SearchResult(
        val query: String,
        val guide: GuideResponse,
        val totalMs: Long,
        val fromHistory: Boolean = false, // 검색 기록에서 연 결과면 뒤로가기 시 기록 화면으로
    ) : UiState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = Repository(app)
    private val historyStore = HistoryStore(app)
    val history: StateFlow<List<HistoryEntry>> = historyStore.entries

    val themeMode: StateFlow<ThemeMode> =
        repo.themeMode.stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { repo.saveThemeMode(mode) }

    val appStyle: StateFlow<AppStyle> =
        repo.appStyle.stateIn(viewModelScope, SharingStarted.Eagerly, AppStyle.OCEAN)

    fun setAppStyle(style: AppStyle) = viewModelScope.launch { repo.saveAppStyle(style) }

    // ───── 설정: 서버 주소 ─────
    val serverUrl: StateFlow<String> =
        repo.serverUrl.stateIn(viewModelScope, SharingStarted.Eagerly, BuildConfig.BASE_URL)

    fun openSettings() {
        job?.cancel()
        _state.value = UiState.Settings
    }

    /** 주소 형식이 맞으면 저장하고 true. 저장 즉시 다음 요청부터 새 주소 사용 */
    fun saveServerUrl(input: String): Boolean {
        val url = ApiClient.normalize(input) ?: return false
        ApiClient.baseUrl = url
        viewModelScope.launch {
            repo.saveServerUrl(url)
            _regions.value = repo.regions()
            _toast.value = "서버 주소를 저장했어요"
        }
        return true
    }

    fun resetServerUrl() { saveServerUrl(BuildConfig.BASE_URL) }

    suspend fun checkServer(input: String): ServerCheck {
        val url = ApiClient.normalize(input) ?: return ServerCheck(false, "주소 형식을 확인해 주세요. 예: 192.168.0.15:18080")
        return repo.checkServer(url)
    }
    private val classifier by lazy { Classifier(app) }

    private val _state = MutableStateFlow<UiState>(UiState.Idle)
    val state: StateFlow<UiState> = _state.asStateFlow()

    val region: StateFlow<String> =
        repo.region.stateIn(viewModelScope, SharingStarted.Eagerly, DEFAULT_REGION)

    private val _regions = MutableStateFlow(listOf(DEFAULT_REGION))
    val regions: StateFlow<List<String>> = _regions.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    val labels: List<String> get() = classifier.labels

    init {
        viewModelScope.launch {
            // 저장된 서버 주소를 먼저 적용한 뒤 지역 목록을 받아옴
            ApiClient.baseUrl = repo.serverUrl.first()
            _regions.value = repo.regions()
        }
        viewModelScope.launch { historyStore.load() }
    }

    // ───── 직접 검색 (사진 없이 품목·재질 이름으로) ─────
    val searches: StateFlow<List<String>> = repo.searches.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun openSearch(query: String = "") {
        job?.cancel()
        _state.value = UiState.Search(query)
    }

    fun search(raw: String) {
        val query = raw.trim().replace(Regex("\\s+"), " ").take(40)
        if (query.isEmpty()) return
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = UiState.Search(query, loading = true)
            val t0 = SystemClock.elapsedRealtime()
            try {
                val guide = repo.search(query, region.value)
                repo.addSearch(query)
                val ms = SystemClock.elapsedRealtime() - t0
                recordSearch(query, guide, ms)
                _state.value = UiState.SearchResult(query, guide, ms)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "search failed", e)
                _state.value = UiState.Search(query)
                _toast.value = friendlyMessage(e).replace("\n", " ").replace("분석을", "검색을")
            }
        }
    }

    fun removeSearch(query: String) = viewModelScope.launch { repo.removeSearch(query) }
    fun clearSearches() = viewModelScope.launch { repo.clearSearches() }

    // ───── 검색 기록 ─────
    /** 결과를 기록에 남기고(같은 사진의 재판독이면 같은 기록을 갱신) id를 붙여 돌려줌 */
    private fun record(r: UiState.Result): UiState.Result {
        val id = r.historyId ?: UUID.randomUUID().toString()
        val entry = HistoryEntry(
            id = id,
            time = System.currentTimeMillis(),
            material = r.guide.material ?: r.local.label,
            item = r.guide.item,
            method = r.guide.official?.method ?: r.guide.method,
            guide = r.guide,
            local = r.local,
            totalMs = r.totalMs,
        )
        viewModelScope.launch { historyStore.upsert(entry, r.bitmap) }
        return r.copy(historyId = id)
    }

    /** 이름 검색 결과를 기록에 남김 (안내를 찾은 경우만, 같은 검색어는 최신 것 하나만) */
    private fun recordSearch(query: String, guide: GuideResponse, totalMs: Long) {
        val material = guide.finalLabel ?: guide.material ?: return
        val entry = HistoryEntry(
            id = UUID.randomUUID().toString(),
            time = System.currentTimeMillis(),
            material = material,
            item = guide.item,
            method = guide.official?.method ?: guide.method,
            guide = guide,
            local = null,
            totalMs = totalMs,
            query = query,
        )
        viewModelScope.launch { historyStore.upsert(entry, null) }
    }

    fun openHistory() {
        job?.cancel()
        _state.value = UiState.History
    }

    fun openHistoryEntry(e: HistoryEntry) = viewModelScope.launch {
        if (e.query != null || e.local == null) {  // 이름 검색 기록: 사진 없이 검색 결과 카드로
            _state.value = UiState.SearchResult(e.query ?: e.material, e.guide, e.totalMs, fromHistory = true)
            return@launch
        }
        val bmp = withContext(Dispatchers.IO) { historyStore.photo(e.id) } ?: run {
            _toast.value = "이 기록의 사진을 찾지 못했어요."
            return@launch
        }
        _state.value = UiState.Result(
            bitmap = bmp, local = e.local, guide = e.guide, totalMs = e.totalMs,
            saved = if (e.confirmed) savedMessage(e.guide.finalLabel ?: e.material) else null,
            historyId = e.id, fromHistory = true,
        )
    }

    suspend fun historyPhoto(id: String): Bitmap? = withContext(Dispatchers.IO) { historyStore.photo(id) }

    fun deleteHistory(id: String) = viewModelScope.launch { historyStore.remove(id) }

    fun clearHistory() = viewModelScope.launch { historyStore.clear() }

    /** 결과 화면의 뒤로가기: 기록에서 연 결과면 기록 화면으로, 아니면 홈으로 */
    fun back() {
        when (val s = _state.value) {
            is UiState.Result -> if (s.fromHistory) openHistory() else reset()
            is UiState.SearchResult -> if (s.fromHistory) openHistory() else openSearch()  // 검색 결과 → 검색 화면 (다른 품목을 바로 검색)
            is UiState.Search -> if (s.loading) openSearch(s.query) else reset()  // 검색 중이면 취소만
            else -> reset()
        }
    }

    private fun savedMessage(label: String) =
        if (label in SPECIAL_LABELS) "해당 결과는 '$label' 안내를 더 정확하게 만드는 데 사용됩니다."  // 전지·전자제품은 모델 학습 대상이 아님
        else "해당 결과는 '$label'(으)로 판독 모델을 더 정확하게 만드는 데 사용됩니다."

    fun setRegion(r: String) = viewModelScope.launch { repo.saveRegion(r) }

    /** 진행 중인 분석 작업 (분석 중 화면에서 '취소'·뒤로가기로 중단) */
    private var job: Job? = null
    /** 재판독·직접 입력 중 취소하면 돌아갈 이전 결과 */
    private var previous: UiState.Result? = null
    /** 오류 화면의 '다시 시도'용 마지막 사진 */
    private var lastUri: Uri? = null

    fun analyze(uri: Uri) {
        lastUri = uri
        previous = null
        job?.cancel()
        job = viewModelScope.launch { runAnalyze(uri) }
    }

    fun retry() { lastUri?.let(::analyze) }

    /** 분석 중 취소: 재판독·직접 입력이었다면 이전 결과로, 처음 분석이었다면 홈으로 */
    fun cancelLoading() {
        job?.cancel()
        job = null
        _state.value = previous ?: UiState.Idle
        previous = null
    }

    private suspend fun runAnalyze(uri: Uri) {
        _state.value = UiState.Loading(null)
        val t0 = SystemClock.elapsedRealtime()
        try {
            val bmp = withContext(Dispatchers.IO) { ImageUtils.load(getApplication(), uri) }
            _state.value = UiState.Loading(bmp)

            // 1단계: 온디바이스 MobileNetV3 판독 + 신뢰도
            val local = withContext(Dispatchers.Default) { classifier.classify(bmp) }

            // 2~4단계: 서버(하이브리드 분기 → RAG → LLM 안내 생성)
            val guide = repo.guide(bmp, local, region.value)

            _state.value = record(UiState.Result(bmp, local, guide, SystemClock.elapsedRealtime() - t0))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "analyze failed", e)  // 기술적인 원인은 로그(Logcat)에만 남김
            _state.value = UiState.Error(friendlyMessage(e), canRetry = true)
        }
    }

    private fun friendlyMessage(e: Exception): String = when (e) {
        is SocketTimeoutException -> "응답이 너무 늦어요.\n잠시 후 다시 시도해 주세요."
        is ConnectException, is UnknownHostException ->
            "서버에 연결하지 못했어요.\nPC에서 서버(start_server.bat)가 켜져 있는지 확인해 주세요."
        is IOException -> "사진을 읽거나 보내는 중에 문제가 생겼어요.\n다시 시도하거나 다른 사진을 골라 주세요."
        else -> "분석을 마치지 못했어요.\n다시 시도해 주세요."
    }

    /** 결과 화면의 'AI로 다시 판독': 같은 사진을 LLM이 다시 판독하도록 서버에 재요청 */
    fun reanalyzeWithLlm() {
        val s = _state.value as? UiState.Result ?: return
        previous = s
        job?.cancel()
        job = viewModelScope.launch { runReanalyze(s) }
    }

    private suspend fun runReanalyze(s: UiState.Result) {
        _state.value = UiState.Loading(s.bitmap)
        val t0 = SystemClock.elapsedRealtime()
        try {
            val guide = repo.guide(s.bitmap, s.local, region.value, forceLlm = true)
            _state.value = record(UiState.Result(s.bitmap, s.local, guide, SystemClock.elapsedRealtime() - t0, historyId = s.historyId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "reanalyze failed", e)
            _toast.value = "AI가 다시 확인하지 못했어요. 이전 결과를 보여 드려요."
            _state.value = s
        } finally {
            previous = null
        }
    }

    /** '아니오 (직접 입력)': 사용자가 입력한 정보로 공식 API·규정 검색 → 새 결과 (다시 예/아니오 확인) */
    fun manualInput(label: String, contaminated: Boolean?, broken: Boolean, item: String) {
        val s = _state.value as? UiState.Result ?: return
        previous = s
        job?.cancel()
        job = viewModelScope.launch { runManual(s, label, contaminated, broken, item) }
    }

    private suspend fun runManual(s: UiState.Result, label: String, contaminated: Boolean?, broken: Boolean, item: String) {
        _state.value = UiState.Loading(s.bitmap)
        val t0 = SystemClock.elapsedRealtime()
        try {
            val guide = repo.guideManual(s.guide.requestId, label, contaminated, broken, item.ifBlank { null }, region.value)
            _state.value = record(UiState.Result(s.bitmap, s.local, guide, SystemClock.elapsedRealtime() - t0, historyId = s.historyId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "manual search failed", e)
            _toast.value = "검색하지 못했어요. 이전 결과를 보여 드려요."
            _state.value = s
        } finally {
            previous = null
        }
    }

    /** '결과가 정확한가요?' → 예: 현재 결과를 학습 데이터로 저장 */
    fun confirmCorrect() = viewModelScope.launch {
        val s = _state.value as? UiState.Result ?: return@launch
        if (s.saving || s.saved != null) return@launch  // 중복 저장 방지
        _state.value = s.copy(saving = true)
        val label = s.guide.finalLabel ?: s.local.label
        val ok = repo.confirm(s.guide.requestId, label)
        val now = _state.value as? UiState.Result ?: return@launch  // 그사이 다른 화면으로 이동했으면 무시
        if (ok) {
            _state.value = now.copy(saving = false, saved = savedMessage(label))
            now.historyId?.let { historyStore.markConfirmed(it) }
        } else {
            _state.value = now.copy(saving = false)
            _toast.value = "저장하지 못했어요. 서버 연결을 확인해 주세요."
        }
    }

    fun sendFeedback(correct: String, comment: String) = viewModelScope.launch {
        val s = _state.value as? UiState.Result ?: return@launch
        val ok = repo.feedback(
            FeedbackRequest(
                requestId = s.guide.requestId,
                predicted = s.guide.material ?: s.local.label,
                correct = correct,
                region = region.value,
                comment = comment,
            )
        )
        if (ok) {
            _state.value = s.copy(saved = "정답 '$correct'(으)로 학습 데이터에 저장되었습니다. 감사합니다!")
        } else {
            _toast.value = "전송에 실패했습니다. 서버 연결을 확인하세요."
        }
    }

    fun consumeToast() { _toast.value = null }

    fun reset() {
        job?.cancel()
        job = null
        previous = null
        _state.value = UiState.Idle
    }

    companion object { private const val TAG = "MainViewModel" }

    override fun onCleared() {
        classifier.close()
    }
}
