package com.hinata.fitlog.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.hinata.fitlog.data.dao.ExerciseDao
import com.hinata.fitlog.data.dao.MealDao
import com.hinata.fitlog.data.dao.GoalDao
import com.hinata.fitlog.data.dao.RunningDao
import com.hinata.fitlog.data.dao.RunningPointDao
import com.hinata.fitlog.data.dao.RunningSplitDao
import com.hinata.fitlog.data.dao.StrengthDao
import com.hinata.fitlog.data.dao.StrengthSetDao
import com.hinata.fitlog.data.dao.WeightDao
import com.hinata.fitlog.data.dao.WeeklyPlanDao
import com.hinata.fitlog.data.dao.WeeklyStrengthTargetDao
import com.hinata.fitlog.data.entity.ExerciseEntity
import com.hinata.fitlog.data.entity.GoalEntity
import com.hinata.fitlog.data.entity.MealEntity
import com.hinata.fitlog.data.entity.RunningEntity
import com.hinata.fitlog.data.entity.RunningPointEntity
import com.hinata.fitlog.data.entity.RunningSplitEntity
import com.hinata.fitlog.data.entity.StrengthEntity
import com.hinata.fitlog.data.entity.StrengthSetEntity
import com.hinata.fitlog.data.entity.WeightEntity
import com.hinata.fitlog.data.entity.WeeklyPlanEntity
import com.hinata.fitlog.data.entity.WeeklyStrengthTargetEntity
import java.util.UUID

/**
 * アプリのローカルDB（Room）。記録は端末内に保存する。
 * 体重・筋トレの写しだけを、自宅のラズパイ（インターネットには非公開）へ送る（[ServerSync]）。
 * それ以外の外部サーバーへは送信しない。
 */
@Database(
    entities = [
        WeightEntity::class,
        StrengthEntity::class,
        RunningEntity::class,
        MealEntity::class,
        RunningSplitEntity::class,
        StrengthSetEntity::class,
        RunningPointEntity::class,
        GoalEntity::class,
        WeeklyPlanEntity::class,
        WeeklyStrengthTargetEntity::class,
        ExerciseEntity::class,
    ],
    version = 10,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun weightDao(): WeightDao
    abstract fun strengthDao(): StrengthDao
    abstract fun runningDao(): RunningDao
    abstract fun mealDao(): MealDao
    abstract fun runningSplitDao(): RunningSplitDao
    abstract fun strengthSetDao(): StrengthSetDao
    abstract fun runningPointDao(): RunningPointDao
    abstract fun goalDao(): GoalDao
    abstract fun weeklyPlanDao(): WeeklyPlanDao
    abstract fun weeklyStrengthTargetDao(): WeeklyStrengthTargetDao
    abstract fun exerciseDao(): ExerciseDao

    companion object {
        /**
         * 筋トレ記録に部位（part）を足した。列の追加だけなので既存の記録はそのまま残る。
         * 破壊的フォールバックは使わない（利用者の実データが消えるため）。
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE strength ADD COLUMN part TEXT")
            }
        }

        /**
         * GPS計測したランの1分ごとの内訳を持つテーブルを追加した。
         * 既存の running テーブルには変更がないため、手入力済みの記録はそのまま残る。
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `running_split` (
                        `id` TEXT NOT NULL,
                        `runId` TEXT NOT NULL,
                        `minuteIndex` INTEGER NOT NULL,
                        `distanceKm` REAL NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_running_split_runId` ON `running_split` (`runId`)"
                )
            }
        }

        /**
         * ランの記録にメモを足した。列の追加だけなので既存の記録はそのまま残る。
         * 破壊的フォールバックは使わない（利用者の実データが消えるため）。
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE running ADD COLUMN memo TEXT")
            }
        }

        /**
         * 筋トレの記録をセット単位に分割した。1レコードにまとめていた重量・回数・セット数では
         * セットごとに重量や回数を変えられなかったため、セットごとの子テーブル（strength_set）に移す。
         * 既存記録は「セット数」件の strength_set 行として展開し、重量・回数はセット数ぶん複製することで
         * データを失わずに引き継ぐ（セット数が未入力でも重量か回数のどちらかがあれば1セット分は残す）。
         * 破壊的フォールバックは使わない（利用者の実データが消えるため）。
         */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `strength_set` (
                        `id` TEXT NOT NULL,
                        `recordId` TEXT NOT NULL,
                        `setIndex` INTEGER NOT NULL,
                        `weight` REAL,
                        `reps` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_strength_set_recordId` ON `strength_set` (`recordId`)"
                )

                db.query("SELECT id, weight, reps, sets FROM strength").use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow("id")
                    val weightIdx = cursor.getColumnIndexOrThrow("weight")
                    val repsIdx = cursor.getColumnIndexOrThrow("reps")
                    val setsIdx = cursor.getColumnIndexOrThrow("sets")
                    while (cursor.moveToNext()) {
                        val recordId = cursor.getString(idIdx)
                        val weight = if (cursor.isNull(weightIdx)) null else cursor.getDouble(weightIdx)
                        val reps = if (cursor.isNull(repsIdx)) null else cursor.getInt(repsIdx)
                        val setsCount = if (cursor.isNull(setsIdx)) 0 else cursor.getInt(setsIdx)
                        val expanded = when {
                            setsCount > 0 -> setsCount
                            weight != null || reps != null -> 1
                            else -> 0
                        }
                        for (setIndex in 0 until expanded) {
                            db.execSQL(
                                "INSERT INTO strength_set (id, recordId, setIndex, weight, reps) " +
                                    "VALUES (?, ?, ?, ?, ?)",
                                arrayOf<Any?>(UUID.randomUUID().toString(), recordId, setIndex, weight, reps),
                            )
                        }
                    }
                }

                // strength から重量・回数・セット数の列を落とす（SQLiteのDROP COLUMNに版差があるため作り直す）
                db.execSQL(
                    """
                    CREATE TABLE `strength_new` (
                        `id` TEXT NOT NULL,
                        `date` TEXT NOT NULL,
                        `ex` TEXT NOT NULL,
                        `part` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("INSERT INTO strength_new (id, date, ex, part) SELECT id, date, ex, part FROM strength")
                db.execSQL("DROP TABLE strength")
                db.execSQL("ALTER TABLE strength_new RENAME TO strength")
            }
        }

        /**
         * GPS計測したランの経路（緯度経度の並び）を持つテーブルを追加した。
         * 既存のテーブルには変更がないため、それまでの記録はそのまま残る
         * （手入力の記録、およびこの変更より前に計測した記録には経路データがない）。
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `running_point` (
                        `id` TEXT NOT NULL,
                        `runId` TEXT NOT NULL,
                        `sequence` INTEGER NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_running_point_runId` ON `running_point` (`runId`)"
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS goal (createdAt TEXT NOT NULL, title TEXT NOT NULL, targetDate TEXT, PRIMARY KEY(createdAt))")
                db.execSQL("CREATE TABLE IF NOT EXISTS weekly_plan (weekStart TEXT NOT NULL, goalId TEXT, targetRunningKm REAL, memo TEXT, PRIMARY KEY(weekStart))")
                db.execSQL("CREATE TABLE IF NOT EXISTS weekly_strength_target (weekPlanId TEXT NOT NULL, exerciseName TEXT NOT NULL, targetReps INTEGER, targetSets INTEGER, PRIMARY KEY(weekPlanId, exerciseName))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_weekly_strength_target_weekPlanId ON weekly_strength_target (weekPlanId)")
            }
        }

        /**
         * 種目の定義（exercise）を持つテーブルと、記録ごとのメモ（strength.memo）を追加した。
         *
         * それまで種目は「記録に書かれた名前」でしかなく、説明を書き残す場所が無かった。
         * 既存の記録にある種目名はすべて exercise に取り込み、どの種目にもすぐ説明を書ける状態にする
         * （部位はその種目の直近の記録から引く）。テーブルと列の追加だけなので既存の記録はそのまま残り、
         * 破壊的フォールバックも使わない。
         */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE strength ADD COLUMN memo TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `exercise` (
                        `name` TEXT NOT NULL,
                        `part` TEXT,
                        `description` TEXT,
                        `hiddenAt` TEXT,
                        `createdAt` TEXT,
                        `updatedAt` TEXT,
                        PRIMARY KEY(`name`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO exercise (name, part, description, hiddenAt, createdAt, updatedAt)
                    SELECT s.ex,
                           (SELECT s2.part FROM strength AS s2
                             WHERE s2.ex = s.ex AND s2.part IS NOT NULL
                             ORDER BY s2.date DESC LIMIT 1),
                           NULL, NULL,
                           strftime('%Y-%m-%dT%H:%M:%SZ', 'now'),
                           strftime('%Y-%m-%dT%H:%M:%SZ', 'now')
                    FROM strength AS s GROUP BY s.ex
                    """.trimIndent()
                )
            }
        }

        /**
         * 4種別（体重・筋トレ・ラン・食事）の記録に「登録した日時」(createdAt) を足した。
         *
         * それまで記録が持つ日時は記録日（date = yyyy-MM-dd）だけで、いつ入力したかが残っていなかった。
         * 同じ日の記録の前後や、後からまとめて入力したのかを書き出しJSONから読めるようにするため、
         * 種目の定義（exercise.createdAt）と同じ形（ISO-8601・秒まで・UTC）で持たせる。
         *
         * 列の追加だけなので既存の記録はそのまま残る。過去の記録は登録日時が分からないため null のままにし、
         * 記録日から推測した値を入れてしまわない（あとから「いつ入力したか」として読めなくなるため）。
         * 破壊的フォールバックは使わない（利用者の実データが消えるため）。
         */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE weight ADD COLUMN createdAt TEXT")
                db.execSQL("ALTER TABLE strength ADD COLUMN createdAt TEXT")
                db.execSQL("ALTER TABLE running ADD COLUMN createdAt TEXT")
                db.execSQL("ALTER TABLE meal ADD COLUMN createdAt TEXT")
            }
        }

        /**
         * 筋トレのセットに RPE（きつさ）を足した。翌日のメニューを決めるときに
         * 「前回どれだけ追い込んだか」を使えるようにするため。
         *
         * 列の追加だけなので既存の記録はそのまま残る。過去のセットの RPE は分からないので null のままにし、
         * 推測した値は入れない。破壊的フォールバックは使わない（利用者の実データが消えるため）。
         */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE strength_set ADD COLUMN rpe REAL")
            }
        }

        /** 版を上げる手順のすべて。足したら MigrationTest の版ごとの記録にも加える */
        internal val MIGRATIONS = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
            MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
        )

        /** アプリと MigrationTest が、同じ設定で DB を開くための入り口 */
        internal fun builder(context: Context, name: String): RoomDatabase.Builder<AppDatabase> =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
                .addMigrations(*MIGRATIONS)

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: builder(context, "fitlog.db").build().also { INSTANCE = it }
            }
        }
    }
}
