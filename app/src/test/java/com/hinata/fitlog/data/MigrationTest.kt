package com.hinata.fitlog.data

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 古い版の DB を最新版へ上げても、記録が残ること（Issue #142）。
 *
 * どの版の DB も、初版のテーブルに実際のマイグレーションを順に当てて作り、その版で書けた記録を入れてから、
 * アプリと同じ設定で開く。開いたときに Room がテーブルの構造も今の定義と突き合わせるので、
 * 列の抜けや型の違いがあればここで落ちる。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `版の番号が1から最新まで、抜けなくつながっている`() {
        assertEquals((1 until LATEST).map { it to it + 1 }, AppDatabase.MIGRATIONS.map { it.startVersion to it.endVersion })
    }

    @Test
    fun `どの版から上げても、4種別の記録とその中身が残る`() {
        for (version in 1..LATEST) migrated(version) { db ->
            val at = "版$version から"
            val created = if (version >= 9) CREATED_AT else null

            val weight = db.weightDao().getAll().single()
            assertEquals(at, listOf("w1", DATE, 70.2, 18.4, created), weight.run { listOf(id, date, this.weight, fat, createdAt) })

            val run = db.runningDao().getAll().single()
            val memo = if (version >= 4) "気持ちよく走れた" else null
            assertEquals(at, listOf("r1", DATE, 5.0, 27.5, 300, memo, created), run.run { listOf(id, date, dist, min, kcal, this.memo, createdAt) })

            val meal = db.mealDao().getAll().single()
            assertEquals(at, listOf("m1", DATE, "昼食", 600, 30.0, 20.0, 70.0, created), meal.run { listOf(id, date, name, kcal, p, f, c, createdAt) })

            val strength = db.strengthDao().getAll().first { it.id == "s1" }
            assertEquals(at, listOf(DATE, "ベンチプレス", if (version >= 2) "chest" else null, created), strength.run { listOf(date, ex, part, createdAt) })
            assertEquals(at, if (version >= 8) "肩甲骨を寄せた" else null, strength.memo)
        }
    }

    @Test
    fun `どの版から上げても、筋トレのセットごとの重量と回数が残る`() {
        for (version in 1..LATEST) migrated(version) { db ->
            val sets = db.strengthSetDao().getAll().groupBy { it.recordId }
            val rpe = if (version >= 10) 8.5 else null
            assertEquals(
                "版$version から",
                List(3) { listOf(it, 60.0, 10, rpe) },
                sets.getValue("s1").map { listOf(it.setIndex, it.weight, it.reps, it.rpe) },
            )
        }
    }

    @Test
    fun `セット数を書いていない古い記録も、重量か回数があれば1セットとして残る`() {
        for (version in 1..4) migrated(version) { db ->
            val sets = db.strengthSetDao().getAll().groupBy { it.recordId }
            assertEquals(listOf(0 to 15), sets.getValue("s2").map { it.setIndex to it.reps })
            assertNull("何も入力していない記録に、セットを作らない", sets["s3"])
            assertEquals("記録そのものは消さない", 3, db.strengthDao().getAll().size)
        }
    }

    @Test
    fun `種目の定義は、記録から作られるか、書いた説明のまま残る`() {
        for (version in 1..LATEST) migrated(version) { db ->
            val bench = db.exerciseDao().findByName("ベンチプレス")!!
            assertEquals("版$version から", if (version >= 8) "ワイドグリップ" else null, bench.description)
        }
    }

    @Test
    fun `ランの1分ごとの内訳と経路が残る`() {
        for (version in 3..LATEST) migrated(version) { db ->
            assertEquals(listOf(0.18), db.runningSplitDao().getAll().map { it.distanceKm })
            if (version >= 6) {
                assertEquals(listOf(34.66 to 133.93), db.runningPointDao().getAll().map { it.latitude to it.longitude })
            }
        }
    }

    /** [version] の DB を作って記録を入れ、最新版として開いて [check] する */
    private fun migrated(version: Int, check: suspend (AppDatabase) -> Unit) {
        val name = "migration-$version.db"
        context.deleteDatabase(name)
        val callback = object : SupportSQLiteOpenHelper.Callback(version) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                VERSION_1.forEach(db::execSQL)
                AppDatabase.MIGRATIONS.filter { it.endVersion <= version }.forEach { it.migrate(db) }
                insertRecords(db, version)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { it.writableDatabase }

        val db = AppDatabase.builder(context, name).build()
        try {
            runBlocking { check(db) }
        } finally {
            db.close()
        }
    }

    private fun insertRecords(db: SupportSQLiteDatabase, version: Int) {
        fun insert(table: String, vararg values: Pair<String, Any?>?) {
            val row = values.filterNotNull()
            db.execSQL(
                "INSERT INTO `$table` (${row.joinToString { "`${it.first}`" }}) VALUES (${row.joinToString { "?" }})",
                row.map { it.second }.toTypedArray(),
            )
        }
        fun since(from: Int, column: String, value: Any?) = if (version >= from) column to value else null
        val created = since(9, "createdAt", CREATED_AT)

        insert("weight", "id" to "w1", "date" to DATE, "weight" to 70.2, "fat" to 18.4, created)
        insert(
            "running", "id" to "r1", "date" to DATE, "dist" to 5.0, "min" to 27.5, "kcal" to 300,
            since(4, "memo", "気持ちよく走れた"), created,
        )
        insert(
            "meal", "id" to "m1", "date" to DATE, "name" to "昼食", "kcal" to 600,
            "p" to 30.0, "f" to 20.0, "c" to 70.0, created,
        )
        if (version < 5) {
            insert(
                "strength", "id" to "s1", "date" to DATE, "ex" to "ベンチプレス",
                "weight" to 60.0, "reps" to 10, "sets" to 3, since(2, "part", "chest"),
            )
            insert("strength", "id" to "s2", "date" to DATE, "ex" to "懸垂", "reps" to 15)
            insert("strength", "id" to "s3", "date" to DATE, "ex" to "プランク")
        } else {
            insert(
                "strength", "id" to "s1", "date" to DATE, "ex" to "ベンチプレス", "part" to "chest",
                since(8, "memo", "肩甲骨を寄せた"), created,
            )
            repeat(3) {
                insert(
                    "strength_set", "id" to "ss$it", "recordId" to "s1", "setIndex" to it,
                    "weight" to 60.0, "reps" to 10, since(10, "rpe", 8.5),
                )
            }
        }
        if (version >= 3) insert("running_split", "id" to "rs1", "runId" to "r1", "minuteIndex" to 0, "distanceKm" to 0.18)
        if (version >= 6) {
            insert(
                "running_point", "id" to "rp1", "runId" to "r1", "sequence" to 0,
                "latitude" to 34.66, "longitude" to 133.93,
            )
        }
        if (version >= 8) insert("exercise", "name" to "ベンチプレス", "part" to "chest", "description" to "ワイドグリップ")
    }

    private companion object {
        /** AppDatabase の version。上げたら [insertRecords] に、その版で増えた項目を足す */
        const val LATEST = 10
        const val DATE = "2026-08-11"
        const val CREATED_AT = "2026-08-11T21:30:00Z"

        /** 初版（コミット 2897a6e のエンティティ）のテーブル */
        val VERSION_1 = listOf(
            "CREATE TABLE `weight` (`id` TEXT NOT NULL, `date` TEXT NOT NULL, `weight` REAL NOT NULL, `fat` REAL, PRIMARY KEY(`id`))",
            "CREATE TABLE `strength` (`id` TEXT NOT NULL, `date` TEXT NOT NULL, `ex` TEXT NOT NULL, " +
                "`weight` REAL, `reps` INTEGER, `sets` INTEGER, PRIMARY KEY(`id`))",
            "CREATE TABLE `running` (`id` TEXT NOT NULL, `date` TEXT NOT NULL, `dist` REAL NOT NULL, " +
                "`min` REAL, `kcal` INTEGER, PRIMARY KEY(`id`))",
            "CREATE TABLE `meal` (`id` TEXT NOT NULL, `date` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`kcal` INTEGER, `p` REAL, `f` REAL, `c` REAL, PRIMARY KEY(`id`))",
        )
    }
}
