package com.dongseo.smartrecycle.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import com.dongseo.smartrecycle.BuildConfig
import java.io.IOException
import java.nio.FloatBuffer
import kotlin.math.exp

/** 온디바이스 1차 판독 결과 */
data class LocalResult(
    val label: String,           // 가장 확률이 높은 품목
    val confidence: Float,       // softmax 최댓값 = 분류 신뢰도
    val contaminated: Boolean?,  // 오염 head가 없으면 null
    val probs: Map<String, Float>,
    val isMock: Boolean,         // 모델 파일이 없어 가짜 결과를 쓴 경우
    val inferenceMs: Long,
)

/**
 * MobileNetV3(ONNX) 분류기.
 * - assets/trash_mnv3.onnx : 출력 0 = 재질(6), 출력 1 = 오염(2: [깨끗함, 오염됨]) (출력 1은 선택)
 * - assets/labels.txt      : 학습 시 클래스 순서와 반드시 동일
 * 모델 파일이 없으면 Mock 모드로 동작하여 UI/서버 연동을 먼저 테스트할 수 있다.
 */
class Classifier(context: Context) {

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession?
    val labels: List<String>

    init {
        labels = try {
            context.assets.open(LABEL_FILE).bufferedReader().readLines()
                .map { it.trim() }.filter { it.isNotEmpty() }
        } catch (e: IOException) {
            DEFAULT_LABELS
        }
        session = try {
            val bytes = context.assets.open(MODEL_FILE).use { it.readBytes() }
            env.createSession(bytes, OrtSession.SessionOptions())
        } catch (e: Exception) {
            Log.w(TAG, "모델 로드 실패 → Mock 모드로 동작: ${e.message}")
            null
        }
    }

    val isMock: Boolean get() = session == null

    fun classify(bitmap: Bitmap): LocalResult {
        val start = System.currentTimeMillis()
        val s = session ?: return mockResult(start)

        val scaled = Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true)
        // TTA: 좌우 반전 사진의 확률을 함께 평균 (eval_hybrid.py --tta 와 동일한 방식)
        val flippedProbs: FloatArray? = if (BuildConfig.USE_TTA) runMaterial(s, flipHorizontal(scaled)) else null
        val input = OnnxTensor.createTensor(
            env, toNchwBuffer(scaled),
            longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
        )
        input.use {
            s.run(mapOf(s.inputNames.first() to input)).use { out ->
                @Suppress("UNCHECKED_CAST")
                val plain = softmax((out[0].value as Array<FloatArray>)[0])
                val material = if (flippedProbs != null && flippedProbs.size == plain.size) {
                    FloatArray(plain.size) { (plain[it] + flippedProbs[it]) / 2f }
                } else plain
                if (material.size != labels.size) {
                    // 모델 출력 수와 labels.txt 줄 수가 다르면 재질 이름이 어긋나므로 사용하지 않음
                    Log.e(TAG, "모델 클래스 수(${material.size})와 labels.txt(${labels.size})가 다릅니다. 같은 학습 결과의 두 파일을 함께 넣으세요.")
                    return mockResult(start)
                }
                val contaminated: Boolean? = if (BuildConfig.USE_CONTAM_HEAD && out.size() > 1) {
                    @Suppress("UNCHECKED_CAST")
                    val c = softmax((out[1].value as Array<FloatArray>)[0])
                    c[1] > c[0]
                } else null

                val best = material.indices.maxBy { material[it] }
                return LocalResult(
                    label = labels.getOrElse(best) { "class_$best" },
                    confidence = material[best],
                    contaminated = contaminated,
                    probs = labels.zip(material.toList()).toMap(),
                    isMock = false,
                    inferenceMs = System.currentTimeMillis() - start,
                )
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun runMaterial(s: OrtSession, bmp: Bitmap): FloatArray =
        OnnxTensor.createTensor(
            env, toNchwBuffer(bmp), longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
        ).use { t ->
            s.run(mapOf(s.inputNames.first() to t)).use { out ->
                softmax((out[0].value as Array<FloatArray>)[0])
            }
        }

    private fun flipHorizontal(bmp: Bitmap): Bitmap {
        val m = Matrix().apply { preScale(-1f, 1f) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, false)
    }

    /** 학습 시 전처리와 동일해야 함: RGB, 224x224, ImageNet mean/std, NCHW */
    private fun toNchwBuffer(bmp: Bitmap): FloatBuffer {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val area = w * h
        val buf = FloatBuffer.allocate(3 * area)
        for (i in 0 until area) {
            val p = pixels[i]
            val r = ((p shr 16) and 0xFF) / 255f
            val g = ((p shr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            buf.put(i, (r - MEAN[0]) / STD[0])
            buf.put(area + i, (g - MEAN[1]) / STD[1])
            buf.put(2 * area + i, (b - MEAN[2]) / STD[2])
        }
        buf.rewind()
        return buf
    }

    private fun softmax(logits: FloatArray): FloatArray {
        val max = logits.max()
        val exps = logits.map { exp((it - max).toDouble()).toFloat() }
        val sum = exps.sum()
        return exps.map { it / sum }.toFloatArray()
    }

    /** 모델이 없을 때: 신뢰도를 낮게 주어 서버의 LLM 재판단 경로를 테스트 */
    private fun mockResult(start: Long): LocalResult {
        val probs = labels.associateWith { 1f / labels.size }.toMutableMap()
        probs[labels[1 % labels.size]] = 0.5f
        return LocalResult(
            label = labels[1 % labels.size],
            confidence = 0.5f,
            contaminated = null,
            probs = probs,
            isMock = true,
            inferenceMs = System.currentTimeMillis() - start,
        )
    }

    fun close() {
        session?.close()
    }

    companion object {
        private const val TAG = "Classifier"
        const val MODEL_FILE = "trash_mnv3.onnx"
        const val LABEL_FILE = "labels.txt"
        const val INPUT_SIZE = 224
        private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)
        val DEFAULT_LABELS = listOf("종이", "투명PET", "플라스틱", "비닐", "캔·고철", "유리병", "일반", "스티로폼")
    }
}
