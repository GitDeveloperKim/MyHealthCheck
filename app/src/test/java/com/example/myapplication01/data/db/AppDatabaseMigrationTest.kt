package com.example.myapplication01.data.db

import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 이미 설치된 앱(DB 버전 1)이 업데이트될 때의 마이그레이션.
 * app/schemas 에 기록된 버전별 스키마로 검증한다.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AppDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private val dbName = "migration-test"

    /** 버전 1 시절 기본 운동 5개를 넣은 DB */
    private fun createVersion1(extra: (SupportSQLiteDatabase) -> Unit = {}) {
        helper.createDatabase(dbName, 1).use { db ->
            DefaultExercises.all
                .filterNot { it in DefaultExercises.addedInVersion2 }
                .forEach { db.insert("exercise", SQLiteDatabase.CONFLICT_ABORT, DefaultExercises.toContentValues(it)) }
            extra(db)
        }
    }

    private fun SupportSQLiteDatabase.defaultNames(): List<String> =
        query("SELECT name FROM exercise WHERE owner_id IS NULL ORDER BY id").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    @Test
    fun 버전1에서_2로_올리면_크런치와_플랭크가_추가된다() {
        createVersion1()

        val db = helper.runMigrationsAndValidate(dbName, 2, true, AppDatabase.MIGRATION_1_2)

        assertEquals(
            listOf("벤치프레스", "스쿼트", "데드리프트", "렛풀다운", "아령들기", "크런치", "플랭크"),
            db.defaultNames(),
        )
        db.query("SELECT category, image_res_name, is_deleted FROM exercise WHERE name = '크런치'").use { c ->
            c.moveToFirst()
            assertEquals("ABS", c.getString(0))
            assertEquals("ic_muscle_abs_64", c.getString(1))
            assertEquals(0, c.getInt(2))
        }
    }

    @Test
    fun 같은이름_기본운동이_이미_있으면_중복으로_넣지_않는다() {
        createVersion1 { db ->
            val crunch = DefaultExercises.addedInVersion2.first { it.name == "크런치" }
            db.insert("exercise", SQLiteDatabase.CONFLICT_ABORT, DefaultExercises.toContentValues(crunch))
        }

        val db = helper.runMigrationsAndValidate(dbName, 2, true, AppDatabase.MIGRATION_1_2)

        assertEquals(1, db.defaultNames().count { it == "크런치" })
        assertEquals(1, db.defaultNames().count { it == "플랭크" })
    }

    @Test
    fun 사용자가_만든_같은이름_운동은_기본운동_추가를_막지_않는다() {
        createVersion1 { db ->
            db.execSQL(
                "INSERT INTO exercise (owner_id, name, category, description, is_deleted, created_at) " +
                    "VALUES ('user-a', '크런치', 'ABS', '', 0, 0)"
            )
        }

        val db = helper.runMigrationsAndValidate(dbName, 2, true, AppDatabase.MIGRATION_1_2)

        assertEquals(1, db.defaultNames().count { it == "크런치" })
    }

    // ---------- 2 → 3: 운동 완료 기록 테이블 ----------

    private val recordValues = arrayOf<Any?>("user-a", 1, "벤치프레스", "CHEST", "2026-12-01", 1_000L, 2_000L, 3, 10, 360_000L, 120_000L)
    private val insertRecordSql =
        "INSERT INTO workout_record (owner_id, exercise_id, exercise_name, category, date, started_at, finished_at, " +
            "sets, reps, exercise_ms, rest_ms) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"

    @Test
    fun 버전2에서_3으로_올리면_기록테이블이_생기고_운동목록은_그대로다() {
        helper.createDatabase(dbName, 2).use { db ->
            DefaultExercises.all.forEach {
                db.insert("exercise", SQLiteDatabase.CONFLICT_ABORT, DefaultExercises.toContentValues(it))
            }
        }

        val db = helper.runMigrationsAndValidate(dbName, 3, true, AppDatabase.MIGRATION_2_3)

        assertEquals(DefaultExercises.all.map { it.name }, db.defaultNames())
        db.execSQL(insertRecordSql, recordValues)
        db.query("SELECT exercise_name, sets, rest_ms FROM workout_record").use { c ->
            c.moveToFirst()
            assertEquals("벤치프레스", c.getString(0))
            assertEquals(3, c.getInt(1))
            assertEquals(120_000L, c.getLong(2))
        }
    }

    @Test
    fun 버전1에서_3까지_한번에_올릴수_있다() {
        createVersion1()

        val db = helper.runMigrationsAndValidate(dbName, 3, true, AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)

        assertEquals(DefaultExercises.all.map { it.name }, db.defaultNames())
        db.execSQL(insertRecordSql, recordValues)
    }

    // ---------- 3 → 4: 오늘의 오운완 사진 테이블 ----------

    @Test
    fun 버전3에서_4로_올리면_사진테이블이_생기고_기존기록은_그대로다() {
        helper.createDatabase(dbName, 3).use { db ->
            DefaultExercises.all.forEach {
                db.insert("exercise", SQLiteDatabase.CONFLICT_ABORT, DefaultExercises.toContentValues(it))
            }
            db.execSQL(insertRecordSql, recordValues)
        }

        val db = helper.runMigrationsAndValidate(dbName, 4, true, AppDatabase.MIGRATION_3_4)

        db.query("SELECT COUNT(*) FROM workout_record").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        db.execSQL(
            "INSERT INTO daily_photo (owner_id, date, photo_path, updated_at) VALUES ('user-a', '2026-12-01', 'p1', 1)"
        )
        // 같은 계정 · 같은 날은 한 장만 (기본키)
        db.execSQL(
            "INSERT OR REPLACE INTO daily_photo (owner_id, date, photo_path, updated_at) VALUES ('user-a', '2026-12-01', 'p2', 2)"
        )
        db.query("SELECT photo_path FROM daily_photo").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("p2", c.getString(0))
        }
    }

    @Test
    fun 버전1에서_4까지_한번에_올릴수_있다() {
        createVersion1()

        helper.runMigrationsAndValidate(
            dbName, 4, true, AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4,
        )
    }

    @Test
    fun 버전4에서_5로_올리면_운동설명_컬럼과_방법단계_테이블이_생기고_기존운동은_그대로다() {
        helper.createDatabase(dbName, 4).use { db ->
            DefaultExercises.all.forEach {
                db.insert("exercise", SQLiteDatabase.CONFLICT_ABORT, DefaultExercises.toContentValues(it))
            }
            db.execSQL(
                "INSERT INTO exercise (owner_id, name, category, description, is_deleted, created_at) VALUES ('user-a', '레그프레스', 'LEG', '하체', 0, 1)"
            )
        }

        val db = helper.runMigrationsAndValidate(dbName, 5, true, AppDatabase.MIGRATION_4_5)

        db.query("SELECT COUNT(*), COUNT(caution), COUNT(video_url) FROM exercise").use { c ->
            c.moveToFirst()
            assertEquals(8, c.getInt(0))
            assertEquals(0, c.getInt(1)) // 새 컬럼은 비어 있음
            assertEquals(0, c.getInt(2))
        }
        val customId = db.query("SELECT id FROM exercise WHERE name = '레그프레스'").use { c -> c.moveToFirst(); c.getLong(0) }
        db.execSQL("INSERT INTO exercise_step (exercise_id, step_no, photo_path, description) VALUES ($customId, 1, NULL, '앉아요')")
        // 같은 운동 · 같은 단계는 하나만
        var duplicateRejected = false
        try {
            db.execSQL("INSERT INTO exercise_step (exercise_id, step_no, photo_path, description) VALUES ($customId, 1, NULL, '또')")
        } catch (e: android.database.SQLException) {
            duplicateRejected = true
        }
        assertEquals(true, duplicateRejected)
    }

    @Test
    fun 버전1에서_5까지_한번에_올릴수_있다() {
        createVersion1()

        helper.runMigrationsAndValidate(
            dbName, 5, true,
            AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5,
        )
    }

    @Test
    fun 버전5에서_6으로_올리면_식단테이블이_생기고_기존기록은_그대로다() {
        helper.createDatabase(dbName, 5).use { db ->
            DefaultExercises.all.forEach {
                db.insert("exercise", SQLiteDatabase.CONFLICT_ABORT, DefaultExercises.toContentValues(it))
            }
            db.execSQL(
                "INSERT INTO workout_record (owner_id, exercise_id, exercise_name, category, date, started_at, finished_at, sets, reps, exercise_ms, rest_ms) " +
                    "VALUES ('user-a', 1, '벤치프레스', 'CHEST', '2026-12-01', 1, 2, 3, 10, 60000, 30000)"
            )
        }

        val db = helper.runMigrationsAndValidate(dbName, 6, true, AppDatabase.MIGRATION_5_6)

        db.query("SELECT COUNT(*) FROM workout_record").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        db.execSQL("INSERT INTO meal (owner_id, date, meal_type, photo_path, skipped, memo, created_at) VALUES ('user-a', '2026-12-01', 'LUNCH', NULL, 0, NULL, 1)")
        val mealId = db.query("SELECT id FROM meal").use { c -> c.moveToFirst(); c.getLong(0) }
        db.execSQL("INSERT INTO meal_item (meal_id, food_code, name, servings, kcal, source) VALUES ($mealId, 'F046', '김치찌개', 1.0, 230, 'PRESET')")
        // 한 사람 · 한 날짜 · 한 끼니에 식사는 하나
        var duplicateRejected = false
        try {
            db.execSQL("INSERT INTO meal (owner_id, date, meal_type, photo_path, skipped, memo, created_at) VALUES ('user-a', '2026-12-01', 'LUNCH', NULL, 0, NULL, 2)")
        } catch (e: android.database.SQLException) {
            duplicateRejected = true
        }
        assertEquals(true, duplicateRejected)
        // 식사를 지우면 음식도 지워짐
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("DELETE FROM meal WHERE id = $mealId")
        db.query("SELECT COUNT(*) FROM meal_item").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    @Test
    fun 버전1에서_6까지_한번에_올릴수_있다() {
        createVersion1()

        helper.runMigrationsAndValidate(
            dbName, 6, true,
            AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5,
            AppDatabase.MIGRATION_5_6,
        )
    }
}
