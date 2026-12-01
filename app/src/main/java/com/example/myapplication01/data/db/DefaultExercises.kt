package com.example.myapplication01.data.db

import android.content.ContentValues

/**
 * 앱에 기본으로 들어있는 운동. DB 가 처음 만들어질 때 [AppDatabase] 가 한 번 넣는다.
 * (예전에 HealthFragment 에 하드코딩돼 있던 목록. 중복이던 "아령들기" 9개는 1개로 정리)
 */
object DefaultExercises {

    val all: List<ExerciseEntity> = listOf(
        ExerciseEntity(name = "벤치프레스", category = ExerciseCategory.CHEST, description = "가슴운동", imageResName = "ic_muscle_chest_64"),
        ExerciseEntity(name = "스쿼트", category = ExerciseCategory.LEG, description = "다리운동", imageResName = "ic_muscle_quadriceps_64"),
        ExerciseEntity(name = "데드리프트", category = ExerciseCategory.BACK, description = "등운동", imageResName = "ic_muscle_back_64"),
        ExerciseEntity(name = "렛풀다운", category = ExerciseCategory.BACK, description = "등운동", imageResName = "ic_muscle_back_64"),
        ExerciseEntity(name = "아령들기", category = ExerciseCategory.ARM, description = "이두근 발달", imageResName = "ic_muscle_biceps_64"),
        // DB 버전 2 에서 추가 (기존 설치는 AppDatabase.MIGRATION_1_2 가 넣는다)
        ExerciseEntity(name = "크런치", category = ExerciseCategory.ABS, description = "복근운동", imageResName = "ic_muscle_abs_64"),
        ExerciseEntity(name = "플랭크", category = ExerciseCategory.ABS, description = "코어운동", imageResName = "ic_muscle_abs_64"),
    )

    /** 버전 2 에서 추가된 기본 운동 */
    val addedInVersion2: List<ExerciseEntity> get() = all.filter { it.name == "크런치" || it.name == "플랭크" }

    /** DB 생성 콜백(Room DAO 를 아직 쓸 수 없는 시점)에서 쓰는 insert 값 */
    fun toContentValues(e: ExerciseEntity): ContentValues = ContentValues().apply {
        putNull("owner_id")
        put("name", e.name)
        put("category", e.category.name)
        put("description", e.description)
        put("image_res_name", e.imageResName)
        putNull("custom_image_path")
        put("is_deleted", 0)
        put("created_at", e.createdAt)
    }
}
