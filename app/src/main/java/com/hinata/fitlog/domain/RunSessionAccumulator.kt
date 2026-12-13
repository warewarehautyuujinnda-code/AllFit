package com.hinata.fitlog.domain

import com.hinata.fitlog.data.entity.RunningEntity
import com.hinata.fitlog.data.entity.RunningPointEntity
import com.hinata.fitlog.data.entity.RunningSplitEntity

/** 計測中の最新スナップショット（UI・通知の表示に使う） */
data class RunSessionSnapshot(
    val elapsedSec: Long,
    val distanceKm: Double,
    val splits: List<RunningSplitEntity>,
)

/** 計測終了時に保存する1回分のラン記録と内訳 */
data class TrackedRunResult(
    val run: RunningEntity,
    val splits: List<RunningSplitEntity>,
    val points: List<RunningPointEntity>,
)

/**
 * GPS 計測中の1セッション分の距離・経路・1分スプリットを蓄積する純粋 Kotlin クラス。
 *
 * [com.hinata.fitlog.running.RunTrackingService] から状態計算を切り離すことで、
 * 精度フィルタ・スプリット生成・保存可否判定を Android に依存せず JVM 単体テストで検証できる。
 * 呼び出し側（Service）はメインスレッド単一で直列に呼び出す前提。
 */
class RunSessionAccumulator(
    val runId: String,
    val startDate: String,
    private val maxAccuracyMeters: Float = DEFAULT_MAX_ACCURACY_METERS,
    private val minSaveSeconds: Long = DEFAULT_MIN_SAVE_SECONDS,
) {
    private var lastLatitude: Double? = null
    private var lastLongitude: Double? = null
    private var distanceMeters: Double = 0.0
    private var lastRecordedMinute: Int = 0
    private val splits = mutableListOf<RunningSplitEntity>()
    private val points = mutableListOf<RunningPointEntity>()

    val distanceKm: Double
        get() = distanceMeters / 1000.0

    /**
     * 位置情報を取り込む。精度がしきい値より悪い点や不正な値は距離ブレ防止のため無視する。
     * @return 取り込んだら true、無視したら false
     */
    fun recordLocation(latitude: Double, longitude: Double, accuracyMeters: Float): Boolean {
        if (accuracyMeters.isNaN() || accuracyMeters > maxAccuracyMeters) return false

        val prevLat = lastLatitude
        val prevLon = lastLongitude
        if (prevLat != null && prevLon != null) {
            distanceMeters += haversineMeters(prevLat, prevLon, latitude, longitude)
        }
        lastLatitude = latitude
        lastLongitude = longitude
        points.add(
            RunningPointEntity(
                runId = runId,
                sequence = points.size,
                latitude = latitude,
                longitude = longitude,
            )
        )
        return true
    }

    /**
     * 経過秒数を進め、新しい分に入っていれば1分スプリットを追加して最新スナップショットを返す。
     */
    fun advanceElapsed(elapsedSec: Long): RunSessionSnapshot {
        val safeElapsed = elapsedSec.coerceAtLeast(0L)
        val minute = (safeElapsed / 60).toInt()
        if (minute > lastRecordedMinute) {
            lastRecordedMinute = minute
            splits.add(
                RunningSplitEntity(
                    runId = runId,
                    minuteIndex = minute,
                    distanceKm = distanceKm,
                )
            )
        }
        return RunSessionSnapshot(
            elapsedSec = safeElapsed,
            distanceKm = distanceKm,
            splits = splits.toList(),
        )
    }

    /**
     * 計測終了時の保存データを組み立てる。誤操作での極端に短い計測や移動なしの計測は null を返す。
     */
    fun finish(elapsedSec: Long, createdAt: String): TrackedRunResult? {
        val safeElapsed = elapsedSec.coerceAtLeast(0L)
        val km = distanceKm
        if (safeElapsed < minSaveSeconds || km <= 0.0) return null

        val run = RunningEntity(
            id = runId,
            date = startDate,
            dist = km,
            min = safeElapsed / 60.0,
            kcal = null,
            createdAt = createdAt,
        )
        return TrackedRunResult(
            run = run,
            splits = splits.toList(),
            points = points.toList(),
        )
    }

    companion object {
        /** これより精度(誤差半径)が悪い位置情報は距離計算に使わない */
        const val DEFAULT_MAX_ACCURACY_METERS = 20f

        /** これより短い計測は誤操作とみなして保存しない */
        const val DEFAULT_MIN_SAVE_SECONDS = 10L
    }
}
