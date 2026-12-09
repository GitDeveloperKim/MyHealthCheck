package com.example.myapplication01.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.myapplication01.data.security.DatabaseKeyManager
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.util.concurrent.Executor

/**
 * 앱 DB (README 기획안 6장). SQLCipher 로 DB 파일 전체를 암호화한다.
 * - 버전 1: exercise 테이블
 * - 버전 2: 기본 운동에 크런치 · 플랭크 추가 (스키마 변경 없음, 데이터만)
 * - 버전 3: workout_record 테이블 (운동 완료 기록)
 * - 버전 4: daily_photo 테이블 (오늘의 오운완 사진, 하루 1장)
 * - 버전 5: exercise.caution · video_url 컬럼 + exercise_step 테이블 (운동 설명 화면, 내 운동 방법 사진)
 * - 버전 6: meal · meal_item 테이블 (식단 기록)
 * - 버전 7: exercise.met (운동 강도) · workout_record.weight_kg (무게) · met 컬럼 + 유산소 기본 운동 4개
 * - 버전 8: body_profile 테이블 (신체 정보 — SharedPreferences 평문에서 옮김)
 * - 버전 9: workout_plan · plan_alarm 테이블 (앞으로 할 운동 계획 · 그날 알림)
 */
@Database(
    entities = [
        ExerciseEntity::class, WorkoutRecordEntity::class, DailyPhotoEntity::class, ExerciseStepEntity::class,
        MealEntity::class, MealItemEntity::class, BodyProfileEntity::class,
        WorkoutPlanEntity::class, PlanAlarmEntity::class,
    ],
    version = 9,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun exerciseDao(): ExerciseDao
    abstract fun workoutRecordDao(): WorkoutRecordDao
    abstract fun dailyPhotoDao(): DailyPhotoDao
    abstract fun exerciseStepDao(): ExerciseStepDao
    abstract fun mealDao(): MealDao
    abstract fun bodyProfileDao(): BodyProfileDao
    abstract fun workoutPlanDao(): WorkoutPlanDao

    companion object {
        /** 백업 제외 규칙(res/xml)에서도 이 이름을 쓴다 */
        const val DB_NAME = "my_health.db"
        private const val TAG = "AppDatabase"

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: buildEncrypted(context.applicationContext).also { instance = it }
            }

        /** 테스트에서 암호화 없는 메모리 DB 로 바꿔 끼운다 (null 이면 원래대로) */
        @VisibleForTesting
        fun setInstanceForTesting(db: AppDatabase?) {
            synchronized(this) { instance = db }
        }

        /** 암호화된 실제 DB */
        private fun buildEncrypted(context: Context): AppDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = obtainPassphrase(context)
            return Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                .addCallback(SeedDefaultExercises)
                .build()
        }

        /**
         * 테스트용 메모리 DB (암호화 없음 — SQLCipher 네이티브 라이브러리는 JVM 테스트에서 쓸 수 없다).
         * 기본 운동 채우기 콜백은 실제 DB 와 같다.
         */
        fun buildInMemory(context: Context, synchronous: Boolean = false): AppDatabase =
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .addCallback(SeedDefaultExercises)
                .apply {
                    // 쿼리를 호출한 스레드에서 바로 실행 → 테스트에서 저장이 끝나기를 기다릴 필요가 없다
                    if (synchronous) {
                        val direct = Executor { it.run() }
                        setQueryExecutor(direct)
                        setTransactionExecutor(direct)
                    }
                }
                .build()

        /**
         * 1 → 2: 이미 설치된 앱에 크런치 · 플랭크 기본 운동을 추가한다.
         * 같은 이름의 기본 운동이 이미 있으면 넣지 않는다 (두 번 실행돼도 중복 없음).
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                DefaultExercises.addedInVersion2.forEach { e ->
                    db.execSQL(
                        """
                        INSERT INTO exercise (owner_id, name, category, description, image_res_name, custom_image_path, is_deleted, created_at)
                        SELECT NULL, ?, ?, ?, ?, NULL, 0, ?
                        WHERE NOT EXISTS (SELECT 1 FROM exercise WHERE owner_id IS NULL AND name = ?)
                        """.trimIndent(),
                        arrayOf<Any?>(e.name, e.category.name, e.description, e.imageResName, System.currentTimeMillis(), e.name)
                    )
                }
            }
        }

        /** 2 → 3: 운동 완료 기록 테이블 추가 (app/schemas/.../3.json 의 createSql 과 같아야 한다) */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `workout_record` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`owner_id` TEXT NOT NULL, " +
                        "`exercise_id` INTEGER, " +
                        "`exercise_name` TEXT NOT NULL, " +
                        "`category` TEXT NOT NULL, " +
                        "`date` TEXT NOT NULL, " +
                        "`started_at` INTEGER NOT NULL, " +
                        "`finished_at` INTEGER NOT NULL, " +
                        "`sets` INTEGER NOT NULL, " +
                        "`reps` INTEGER NOT NULL, " +
                        "`exercise_ms` INTEGER NOT NULL, " +
                        "`rest_ms` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`exercise_id`) REFERENCES `exercise`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_record_owner_id_date` ON `workout_record` (`owner_id`, `date`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_record_exercise_id` ON `workout_record` (`exercise_id`)")
            }
        }

        /** 3 → 4: 오늘의 오운완 사진 테이블 추가 (app/schemas/.../4.json 의 createSql 과 같아야 한다) */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `daily_photo` (" +
                        "`owner_id` TEXT NOT NULL, " +
                        "`date` TEXT NOT NULL, " +
                        "`photo_path` TEXT NOT NULL, " +
                        "`updated_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`owner_id`, `date`))"
                )
            }
        }

        /** 4 → 5: 운동 설명(주의할 점 · 영상 링크) 컬럼 + 운동 방법 단계 테이블 (app/schemas/.../5.json 과 같아야 한다) */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `exercise` ADD COLUMN `caution` TEXT")
                db.execSQL("ALTER TABLE `exercise` ADD COLUMN `video_url` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `exercise_step` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`exercise_id` INTEGER NOT NULL, " +
                        "`step_no` INTEGER NOT NULL, " +
                        "`photo_path` TEXT, " +
                        "`description` TEXT NOT NULL, " +
                        "FOREIGN KEY(`exercise_id`) REFERENCES `exercise`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_exercise_step_exercise_id_step_no` ON `exercise_step` (`exercise_id`, `step_no`)")
            }
        }

        /** 5 → 6: 식단 기록 테이블 (app/schemas/.../6.json 의 createSql 과 같아야 한다) */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `meal` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`owner_id` TEXT NOT NULL, " +
                        "`date` TEXT NOT NULL, " +
                        "`meal_type` TEXT NOT NULL, " +
                        "`photo_path` TEXT, " +
                        "`skipped` INTEGER NOT NULL, " +
                        "`memo` TEXT, " +
                        "`created_at` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_meal_owner_id_date_meal_type` ON `meal` (`owner_id`, `date`, `meal_type`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `meal_item` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`meal_id` INTEGER NOT NULL, " +
                        "`food_code` TEXT, " +
                        "`name` TEXT NOT NULL, " +
                        "`servings` REAL NOT NULL, " +
                        "`kcal` INTEGER NOT NULL, " +
                        "`source` TEXT NOT NULL, " +
                        "FOREIGN KEY(`meal_id`) REFERENCES `meal`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_meal_item_meal_id` ON `meal_item` (`meal_id`)")
            }
        }

        /**
         * 6 → 7: 운동 강도(MET) · 무게 컬럼 + 유산소 기본 운동 (app/schemas/.../7.json 과 같아야 한다).
         * 지난 기록은 무게 · MET 이 비어 있다 (MET 은 부위 기본값으로 계산).
         * 같은 이름의 기본 운동이 이미 있으면 넣지 않는다.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `exercise` ADD COLUMN `met` REAL")
                db.execSQL("ALTER TABLE `workout_record` ADD COLUMN `weight_kg` REAL")
                db.execSQL("ALTER TABLE `workout_record` ADD COLUMN `met` REAL")
                DefaultExercises.addedInVersion7.forEach { e ->
                    db.execSQL(
                        """
                        INSERT INTO exercise (owner_id, name, category, description, image_res_name, custom_image_path, is_deleted, created_at, met)
                        SELECT NULL, ?, ?, ?, ?, NULL, 0, ?, ?
                        WHERE NOT EXISTS (SELECT 1 FROM exercise WHERE owner_id IS NULL AND name = ?)
                        """.trimIndent(),
                        arrayOf<Any?>(e.name, e.category.name, e.description, e.imageResName, System.currentTimeMillis(), e.met, e.name)
                    )
                }
            }
        }

        /**
         * 7 → 8: 신체 정보 테이블 (app/schemas/.../8.json 의 createSql 과 같아야 한다).
         * 값은 앱이 처음 읽을 때 SharedPreferences 에서 옮긴다 (BodyProfiles).
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `body_profile` (" +
                        "`owner_id` TEXT NOT NULL, " +
                        "`age` INTEGER NOT NULL, " +
                        "`height_cm` REAL NOT NULL, " +
                        "`weight_kg` REAL NOT NULL, " +
                        "`sex` TEXT NOT NULL, " +
                        "`updated_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`owner_id`))"
                )
            }
        }

        /** 8 → 9: 운동 계획 · 계획 알림 테이블 (app/schemas/.../9.json 의 createSql 과 같아야 한다) */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `workout_plan` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`owner_id` TEXT NOT NULL, " +
                        "`date` TEXT NOT NULL, " +
                        "`exercise_id` INTEGER, " +
                        "`exercise_name` TEXT NOT NULL, " +
                        "`category` TEXT NOT NULL, " +
                        "`sets` INTEGER NOT NULL, " +
                        "`reps` INTEGER NOT NULL, " +
                        "`minutes` INTEGER, " +
                        "`created_at` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`exercise_id`) REFERENCES `exercise`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_plan_owner_id_date` ON `workout_plan` (`owner_id`, `date`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_plan_exercise_id` ON `workout_plan` (`exercise_id`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `plan_alarm` (" +
                        "`owner_id` TEXT NOT NULL, " +
                        "`date` TEXT NOT NULL, " +
                        "`hour` INTEGER NOT NULL, " +
                        "`minute` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`owner_id`, `date`))"
                )
            }
        }

        /**
         * DB 암호를 가져온다. 저장된 암호를 풀 수 없으면(Keystore 키 분실 — 예: 다른 기기로 복원)
         * 기존 DB 는 어차피 열 수 없으므로 지우고 새 암호로 새로 만든다.
         */
        private fun obtainPassphrase(context: Context): ByteArray {
            val keyManager = DatabaseKeyManager(context)
            keyManager.loadPassphrase()?.let { return it }
            if (keyManager.hasPassphrase() || context.getDatabasePath(DB_NAME).exists()) {
                Log.w(TAG, "DB 암호를 복호화할 수 없어 DB 를 새로 만듭니다")
                context.deleteDatabase(DB_NAME)
            }
            return keyManager.createPassphrase()
        }
    }

    /** DB 가 처음 만들어질 때 기본 운동을 넣는다 (테이블 생성과 같은 트랜잭션) */
    private object SeedDefaultExercises : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            DefaultExercises.all.forEach {
                db.insert("exercise", SQLiteDatabase.CONFLICT_ABORT, DefaultExercises.toContentValues(it))
            }
        }
    }
}
