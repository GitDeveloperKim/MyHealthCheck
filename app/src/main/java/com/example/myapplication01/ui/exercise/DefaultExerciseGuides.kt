package com.example.myapplication01.ui.exercise

import android.content.Context
import androidx.annotation.ArrayRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.myapplication01.R
import com.example.myapplication01.data.db.ExerciseEntity

/**
 * 기본 운동 11개의 화면 문구: 이름 · 설명 · 방법(단계) · 주의할 점 (README 2차 기획 C-2 · C-4, 다국어 2단계).
 *
 * 글은 res/values/exercises.xml (한국어) · values-en/exercises.xml (영어) 에 있고, 여기서는 기본 운동의 한국어 이름
 * ([com.example.myapplication01.data.db.DefaultExercises], DB · 기록에 남는 이름)으로 찾는다.
 * 앱 업데이트로 고칠 수 있게 DB 가 아니라 앱에 둔다.
 *
 * 그림: 벤치프레스만 견본 일러스트(픽토그램)가 있고, 나머지는 견본 확인 후 같은 스타일로 추가 예정 (그 전에는 글만).
 */
object DefaultExerciseGuides {

    data class Step(val text: String, @DrawableRes val imageRes: Int? = null)

    data class Guide(val steps: List<Step>, val cautions: List<String>)

    private class Texts(
        @StringRes val name: Int,
        @StringRes val description: Int,
        @ArrayRes val steps: Int,
        @ArrayRes val cautions: Int,
        /** 단계 그림 (단계 순서대로, 없으면 글만) */
        val images: List<Int> = emptyList(),
    )

    private val TEXTS: Map<String, Texts> = mapOf(
        "벤치프레스" to Texts(
            R.string.exercise_name_bench_press, R.string.exercise_desc_bench_press,
            R.array.guide_bench_press_steps, R.array.guide_bench_press_cautions,
            listOf(R.drawable.guide_bench_press_1, R.drawable.guide_bench_press_2, R.drawable.guide_bench_press_3),
        ),
        "스쿼트" to Texts(R.string.exercise_name_squat, R.string.exercise_desc_squat, R.array.guide_squat_steps, R.array.guide_squat_cautions),
        "데드리프트" to Texts(
            R.string.exercise_name_deadlift, R.string.exercise_desc_deadlift, R.array.guide_deadlift_steps, R.array.guide_deadlift_cautions,
        ),
        "렛풀다운" to Texts(
            R.string.exercise_name_lat_pulldown, R.string.exercise_desc_lat_pulldown,
            R.array.guide_lat_pulldown_steps, R.array.guide_lat_pulldown_cautions,
        ),
        "아령들기" to Texts(
            R.string.exercise_name_dumbbell_curl, R.string.exercise_desc_dumbbell_curl,
            R.array.guide_dumbbell_curl_steps, R.array.guide_dumbbell_curl_cautions,
        ),
        "크런치" to Texts(R.string.exercise_name_crunch, R.string.exercise_desc_crunch, R.array.guide_crunch_steps, R.array.guide_crunch_cautions),
        "플랭크" to Texts(R.string.exercise_name_plank, R.string.exercise_desc_plank, R.array.guide_plank_steps, R.array.guide_plank_cautions),
        // 유산소 (DB 버전 7)
        "걷기" to Texts(R.string.exercise_name_walking, R.string.exercise_desc_walking, R.array.guide_walking_steps, R.array.guide_walking_cautions),
        "달리기" to Texts(R.string.exercise_name_running, R.string.exercise_desc_running, R.array.guide_running_steps, R.array.guide_running_cautions),
        "실내 자전거" to Texts(
            R.string.exercise_name_indoor_cycling, R.string.exercise_desc_indoor_cycling,
            R.array.guide_indoor_cycling_steps, R.array.guide_indoor_cycling_cautions,
        ),
        "줄넘기" to Texts(
            R.string.exercise_name_jump_rope, R.string.exercise_desc_jump_rope, R.array.guide_jump_rope_steps, R.array.guide_jump_rope_cautions,
        ),
    )

    /** 기본 운동이면 방법 · 주의할 점 (기기 언어), 아니면 null */
    fun forName(context: Context, name: String): Guide? {
        val t = TEXTS[name] ?: return null
        val steps = context.resources.getStringArray(t.steps).mapIndexed { i, text -> Step(text, t.images.getOrNull(i)) }
        return Guide(steps, context.resources.getStringArray(t.cautions).toList())
    }

    /**
     * 화면에 보일 운동 이름. 기본 운동이면 기기 언어로 바꾸고, 내 운동은 넣은 그대로.
     * 기록(workout_record · workout_plan)의 이름 스냅샷에도 쓴다 — 기본 운동은 이름을 고칠 수 없어 이름으로 찾아도 된다.
     */
    fun displayName(context: Context, name: String): String = TEXTS[name]?.let { context.getString(it.name) } ?: name

    /** 화면에 보일 설명. 기본 운동(owner 없음)이면 기기 언어로, 내 운동은 넣은 그대로 */
    fun displayDescription(context: Context, exercise: ExerciseEntity): String =
        TEXTS[exercise.name]?.takeIf { exercise.ownerId == null }?.let { context.getString(it.description) } ?: exercise.description
}
