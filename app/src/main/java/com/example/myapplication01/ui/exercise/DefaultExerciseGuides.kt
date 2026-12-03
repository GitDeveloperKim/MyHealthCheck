package com.example.myapplication01.ui.exercise

import androidx.annotation.DrawableRes
import com.example.myapplication01.R

/**
 * 기본 운동 7개의 방법(단계) · 주의할 점 (README 2차 기획 C-2 · C-4).
 * 앱 업데이트로 고칠 수 있게 DB 가 아니라 코드에 둔다. 기본 운동 이름([com.example.myapplication01.data.db.DefaultExercises])으로 찾는다.
 *
 * 그림: 벤치프레스만 견본 일러스트(픽토그램)가 있고, 나머지는 견본 확인 후 같은 스타일로 추가 예정 (그 전에는 글만).
 */
object DefaultExerciseGuides {

    data class Step(val text: String, @DrawableRes val imageRes: Int? = null)

    data class Guide(val steps: List<Step>, val cautions: List<String>)

    fun forName(name: String): Guide? = GUIDES[name]

    private val GUIDES: Map<String, Guide> = mapOf(
        "벤치프레스" to Guide(
            steps = listOf(
                Step("벤치에 누워 발을 바닥에 붙이고, 바벨을 어깨너비보다 조금 넓게 잡아 팔을 펴서 가슴 위로 들어요.", R.drawable.guide_bench_press_1),
                Step("숨을 들이마시며 팔꿈치를 굽혀 바벨을 가슴 중간까지 천천히 내려요.", R.drawable.guide_bench_press_2),
                Step("숨을 내쉬며 가슴으로 밀어 처음 자세로 올려요.", R.drawable.guide_bench_press_3),
            ),
            cautions = listOf(
                "엉덩이를 벤치에서 띄우지 않기",
                "바벨을 가슴에 튕기지 않기",
                "무거운 무게는 보조자와 함께",
            ),
        ),
        "스쿼트" to Guide(
            steps = listOf(
                Step("발을 어깨너비로 벌리고 발끝은 살짝 바깥으로, 가슴을 펴고 서요."),
                Step("의자에 앉듯 엉덩이를 뒤로 빼며 허벅지가 바닥과 평행해질 때까지 앉아요."),
                Step("발바닥 전체로 바닥을 밀며 일어나요."),
            ),
            cautions = listOf(
                "무릎이 안쪽으로 모이지 않게",
                "허리를 둥글게 말지 않기",
                "뒤꿈치가 들리지 않게",
            ),
        ),
        "데드리프트" to Guide(
            steps = listOf(
                Step("발을 엉덩이 너비로 벌리고, 바벨이 발 중앙 위에 오게 서요."),
                Step("허리를 곧게 편 채 엉덩이를 뒤로 빼며 몸을 숙여 바벨을 어깨너비로 잡아요."),
                Step("바벨을 몸에 붙여 다리와 엉덩이 힘으로 일어선 뒤, 같은 길로 천천히 내려요."),
            ),
            cautions = listOf(
                "허리를 둥글게 말지 않기",
                "바벨이 몸에서 멀어지지 않게",
                "일어설 때 허리를 과하게 젖히지 않기",
            ),
        ),
        "렛풀다운" to Guide(
            steps = listOf(
                Step("무릎 패드를 허벅지에 맞추고 앉아, 바를 어깨너비보다 넓게 잡아요."),
                Step("가슴을 펴고 팔꿈치를 아래로 당겨 바를 쇄골 앞까지 내려요."),
                Step("등에 힘을 유지하며 바를 천천히 올려 팔을 펴요."),
            ),
            cautions = listOf(
                "몸을 뒤로 크게 젖히지 않기",
                "바를 목 뒤로 당기지 않기",
                "반동 없이 천천히",
            ),
        ),
        "아령들기" to Guide(
            steps = listOf(
                Step("아령을 양손에 들고 손바닥이 앞을 보게 서서, 팔꿈치를 옆구리에 붙여요."),
                Step("팔꿈치를 고정한 채 아령을 어깨 쪽으로 들어 올려요."),
                Step("천천히 내려 팔을 거의 다 펴요."),
            ),
            cautions = listOf(
                "몸을 흔들어 반동 쓰지 않기",
                "팔꿈치가 앞으로 나가지 않게",
                "손목을 꺾지 않기",
            ),
        ),
        "크런치" to Guide(
            steps = listOf(
                Step("등을 대고 누워 무릎을 세우고, 손은 가슴에 모으거나 귀 옆에 가볍게 대요."),
                Step("숨을 내쉬며 배에 힘을 주어 어깨가 바닥에서 떨어질 만큼 상체를 말아 올려요."),
                Step("숨을 들이마시며 천천히 내려요."),
            ),
            cautions = listOf(
                "손으로 목을 당기지 않기",
                "허리까지 다 일어나지 않기 (윗몸일으키기와 다름)",
                "반동 쓰지 않기",
            ),
        ),
        "플랭크" to Guide(
            steps = listOf(
                Step("엎드려 팔꿈치를 어깨 바로 아래에 대요."),
                Step("발끝으로 몸을 들어 머리부터 발뒤꿈치까지 일직선을 만들어요."),
                Step("배와 엉덩이에 힘을 주고 정해진 시간 동안 버텨요."),
            ),
            cautions = listOf(
                "엉덩이가 처지거나 너무 올라가지 않게",
                "숨을 참지 않기",
                "허리가 아프면 바로 멈추기",
            ),
        ),
        // 유산소 (DB 버전 7)
        "걷기" to Guide(
            steps = listOf(
                Step("등을 펴고 시선은 10~15m 앞을 봐요."),
                Step("팔을 자연스럽게 흔들며 발뒤꿈치 → 발끝 순서로 디뎌요."),
                Step("숨이 조금 차지만 대화는 할 수 있는 빠르기로 걸어요."),
            ),
            cautions = listOf(
                "발에 맞는 운동화 신기",
                "처음에는 10~20분부터 천천히 늘리기",
            ),
        ),
        "달리기" to Guide(
            steps = listOf(
                Step("5분 정도 빠르게 걸으며 몸을 데워요."),
                Step("상체를 살짝 앞으로 기울이고, 발은 몸 바로 아래에 가볍게 디뎌요."),
                Step("끝나면 5분 걷기로 숨을 고르고 다리를 풀어요."),
            ),
            cautions = listOf(
                "처음에는 걷기와 달리기를 번갈아 하기",
                "무릎 · 발목이 아프면 멈추기",
                "물 마시기",
            ),
        ),
        "실내 자전거" to Guide(
            steps = listOf(
                Step("페달이 가장 아래일 때 무릎이 살짝 굽혀지도록 안장 높이를 맞춰요."),
                Step("가벼운 강도로 5분 페달을 밟아 몸을 데워요."),
                Step("숨이 조금 찰 만큼 강도를 올려 일정하게 밟고, 끝에는 다시 가볍게 풀어요."),
            ),
            cautions = listOf(
                "허리를 너무 구부리지 않기",
                "무릎이 안쪽으로 모이지 않게",
            ),
        ),
        "줄넘기" to Guide(
            steps = listOf(
                Step("줄 가운데를 밟고 손잡이가 겨드랑이 높이에 오도록 길이를 맞춰요."),
                Step("팔꿈치를 옆구리에 붙이고 손목으로 줄을 돌려요."),
                Step("발끝으로 낮게(2~3cm) 뛰고, 힘들면 쉬었다가 다시 해요."),
            ),
            cautions = listOf(
                "딱딱한 바닥보다 매트 위에서",
                "무릎 · 발목이 아프면 멈추기",
                "처음에는 1분 뛰고 1분 쉬기부터",
            ),
        ),
    )
}
