package com.dongseo.smartrecycle.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.dongseo.smartrecycle.ml.LocalResult
import com.google.gson.Gson
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 검색 기록 한 건. 결과 화면을 그대로 다시 열 수 있도록 판독·안내 결과를 함께 저장.
 * 사진 판독 기록은 local·사진이 있고, 이름 검색 기록은 query만 있음 (local = null, 사진 없음).
 */
data class HistoryEntry(
    val id: String,
    val time: Long,
    val material: String,
    val item: String?,
    val method: String?,
    val guide: GuideResponse,
    val local: LocalResult?,
    val totalMs: Long,
    val confirmed: Boolean = false,
    val query: String? = null,  // 이름으로 찾기 검색어 (사진 판독 기록이면 null)
) {
    val isSearch: Boolean get() = query != null
}

/**
 * 검색 기록 저장소 (기기 안에만 저장, 서버로 보내지 않음).
 * files/history/index.json 에 목록, files/history/<id>.jpg 에 사진(긴 변 512px)을 저장. 최근 50건까지.
 */
class HistoryStore(context: Context) {
    private val dir = File(context.filesDir, "history").apply { mkdirs() }
    private val index = File(dir, "index.json")
    private val gson = Gson()
    private val lock = Mutex()

    private val _entries = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        lock.withLock { _entries.value = read() }
    }

    /** 같은 id가 있으면 바꾸고(재판독·직접 입력), 없으면 맨 앞에 추가 */
    suspend fun upsert(entry: HistoryEntry, photo: Bitmap?) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (photo != null) runCatching {
                val scale = MAX_SIDE.toFloat() / maxOf(photo.width, photo.height)
                val small = if (scale < 1f) Bitmap.createScaledBitmap(photo, (photo.width * scale).toInt(), (photo.height * scale).toInt(), true) else photo
                File(dir, "${entry.id}.jpg").outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            }.onFailure { Log.e(TAG, "thumbnail save failed", it) }
            // 같은 검색어를 다시 찾으면 예전 기록을 지우고 맨 앞에 새로 남김
            val list = (listOf(entry) + _entries.value.filter {
                it.id != entry.id && !(entry.query != null && it.query == entry.query)
            }).take(MAX_ENTRIES)
            _entries.value.filter { old -> list.none { it.id == old.id } }.forEach { File(dir, "${it.id}.jpg").delete() }
            write(list)
        }
    }

    suspend fun markConfirmed(id: String) = withContext(Dispatchers.IO) {
        lock.withLock { write(_entries.value.map { if (it.id == id) it.copy(confirmed = true) else it }) }
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            File(dir, "$id.jpg").delete()
            write(_entries.value.filter { it.id != id })
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        lock.withLock {
            _entries.value.forEach { File(dir, "${it.id}.jpg").delete() }
            write(emptyList())
        }
    }

    /** 사진 불러오기 (화면에서 IO 스레드로 호출) */
    fun photo(id: String): Bitmap? = runCatching { BitmapFactory.decodeFile(File(dir, "$id.jpg").path) }.getOrNull()

    private fun read(): List<HistoryEntry> = try {
        if (!index.exists()) emptyList()
        else gson.fromJson(index.readText(), Array<HistoryEntry>::class.java)?.toList().orEmpty()
    } catch (e: Exception) {
        Log.e(TAG, "history read failed", e)
        emptyList()
    }

    private fun write(list: List<HistoryEntry>) {
        try {
            index.writeText(gson.toJson(list))
        } catch (e: Exception) {
            Log.e(TAG, "history write failed", e)
        }
        _entries.value = list
    }

    companion object {
        private const val TAG = "HistoryStore"
        private const val MAX_ENTRIES = 50
        private const val MAX_SIDE = 512
    }
}
