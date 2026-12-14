package com.hinata.fitlog.ui.meal

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hinata.fitlog.FitLogApp
import com.hinata.fitlog.data.GoogleHealthRules
import com.hinata.fitlog.data.GoogleHealthStatusUi
import com.hinata.fitlog.data.entity.MealEntity
import com.hinata.fitlog.data.isoNow
import com.hinata.fitlog.domain.MealListItem
import com.hinata.fitlog.domain.MealTotals
import com.hinata.fitlog.domain.mealListOf
import com.hinata.fitlog.domain.mealTotalsOf
import com.hinata.fitlog.domain.parseOptionalDouble
import com.hinata.fitlog.domain.parseOptionalInt
import com.hinata.fitlog.ui.common.DateUtil
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 食事の記録（FR-04）。保存・一覧の取得・削除（FR-05）・当日合計（FR-10）を担う。
 *
 * 食事は Google Health で写真・音声から記録するのがふだんの使い方なので、
 * ラズパイから取った Google Health の食事も一覧と合計に入れる（FitLog からは消せない）。
 */
class MealViewModel(app: Application) : AndroidViewModel(app) {
    private val fitLogApp = app as FitLogApp
    private val dao = fitLogApp.database.mealDao()
    private val meals = dao.observeAll()
    private val googleHealth = fitLogApp.googleHealthData

    /** 手入力の記録と Google Health の食事（日付の新しい順）。DBの変更に追従する（FR-09） */
    val items: StateFlow<List<MealListItem>> = combine(meals, googleHealth) { m, gh ->
        mealListOf(m, gh?.nutrition.orEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 当日の合計（FR-10）。手入力の食事と Google Health の食事を合わせたもの。
     * 「今日」は購読を開始した時点ではなく集計するたびに評価するため、
     * 日付をまたいでも記録を追加した時点で正しい日の合計になる。
     */
    val todayTotals: StateFlow<MealTotals> = combine(meals, googleHealth) { m, gh ->
        mealTotalsOf(m, DateUtil.today(), gh?.nutrition.orEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MealTotals())

    /** Google Health の写しがいつ時点のものか */
    val googleHealthStatus: StateFlow<GoogleHealthStatusUi> = combine(
        fitLogApp.serverSyncStore.settings,
        fitLogApp.googleHealthStore.cache,
        fitLogApp.serverRefreshing,
        fitLogApp.googleHealthStore.message,
    ) { settings, cache, refreshing, message ->
        GoogleHealthRules.statusOf(settings, cache, refreshing, message)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoogleHealthStatusUi())

    /** 「更新」。ラズパイに Google Health から取り直してもらってから受け取る */
    fun refreshGoogleHealth() {
        fitLogApp.refreshFromServer(manual = true)
    }

    /**
     * 保存する。日付と内容は必須、カロリー・PFC は任意。
     * 任意項目は未入力なら null として保存し、入力があるのに数値として読めない場合は
     * 黙って捨てずに保存を失敗させる。
     * @return 入力が正しく保存できたら true
     */
    fun save(
        date: String,
        nameText: String,
        kcalText: String,
        pText: String,
        fText: String,
        cText: String,
    ): Boolean {
        val name = nameText.trim()
        if (date.isBlank() || name.isEmpty()) return false

        val kcal = parseOptionalInt(kcalText) ?: return false
        val p = parseOptionalDouble(pText) ?: return false
        val f = parseOptionalDouble(fText) ?: return false
        val c = parseOptionalDouble(cText) ?: return false

        viewModelScope.launch {
            dao.upsert(
                MealEntity(
                    date = date,
                    name = name,
                    kcal = kcal.value,
                    p = p.value,
                    f = f.value,
                    c = c.value,
                    createdAt = isoNow(),
                )
            )
        }
        return true
    }

    /** 手入力の記録を1件削除する（FR-05）。Google Health の食事は Google Health で消す */
    fun delete(item: MealEntity) {
        viewModelScope.launch { dao.deleteById(item.id) }
    }
}
