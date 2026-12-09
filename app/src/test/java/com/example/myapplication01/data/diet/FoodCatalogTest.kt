package com.example.myapplication01.data.diet

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 앱에 넣은 음식 목록(assets/foods_kr.json) · 검색 · 인분 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FoodCatalogTest {

    private val catalog get() = FoodCatalog.get(ApplicationProvider.getApplicationContext<Context>())

    private fun names(query: String) = catalog.search(query).map { it.name }

    @Test
    fun 목록은_코드가_겹치지_않고_kcal_와_1인분_표시가_있다() {
        val foods = catalog.foods
        assertTrue(foods.size >= 100)
        assertEquals(foods.size, foods.map { it.code }.toSet().size)
        assertEquals(foods.size, foods.map { it.name }.toSet().size)
        assertTrue(foods.all { it.kcal in 1..2000 && it.serving.isNotBlank() && it.group.isNotBlank() })
        assertTrue(foods.all { it.code.matches(Regex("F[0-9]{3}")) })
    }

    @Test
    fun 코드로_찾기() {
        assertEquals("쌀밥", catalog.byCode("F001")!!.name)
        assertEquals(315, catalog.byCode("F001")!!.kcal)
        assertNull(catalog.byCode("X999"))
        assertNull(catalog.byCode(null))
    }

    @Test
    fun 이름으로_시작하는_음식이_먼저_나온다() {
        val result = names("김치")
        assertTrue(result.take(3).all { it.startsWith("김치") }) // 같은 순위끼리는 목록 순서
        assertTrue(result.containsAll(listOf("김치찌개", "김치볶음밥", "김치전", "두부김치", "배추김치")))
        assertTrue(result.indexOf("김치전") < result.indexOf("두부김치")) // 시작하는 것 → 들어 있는 것
    }

    @Test
    fun 다른_이름으로도_찾는다() {
        assertTrue(names("치킨").containsAll(listOf("후라이드 치킨", "양념 치킨")))
        assertEquals("짜장면", names("자장면").first())
        assertEquals("돈가스", names("돈까스").first())
        assertTrue(names("밥").contains("쌀밥"))
    }

    @Test
    fun 띄어쓰기는_무시한다() {
        assertEquals("삼겹살 구이", names("삼겹살구이").first())
        assertEquals("토마토 스파게티", names("토마토 스 파게티").first())
    }

    @Test
    fun 초성만_넣어도_찾는다() {
        assertEquals("김치찌개", names("ㄱㅊㅉㄱ").first())
        assertEquals("된장찌개", names("ㄷㅈㅉㄱ").first())
        assertEquals("ㄱㅊㅉㄱ", FoodCatalog.chosungOf("김치찌개"))
        assertEquals("ㄹㅁ 1", FoodCatalog.chosungOf("라면 1"))
    }

    @Test
    fun 없는_음식과_빈_검색어() {
        assertTrue(names("마라탕").isEmpty())
        assertTrue(names("   ").isEmpty())
    }

    @Test
    fun 인분에_따른_kcal_와_표시() {
        val stew = catalog.search("김치찌개").first() // 230 kcal
        assertEquals(115, stew.kcalFor(0.5))
        assertEquals(345, stew.kcalFor(1.5))
        assertEquals(460, stew.kcalFor(2.0))
        assertEquals(listOf("½인분", "1인분", "1½인분", "2인분"), Servings.CHOICES.map { Servings.label(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>(), it) })
        assertEquals("0.75인분", Servings.label(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>(), 0.75))
    }

    @Test
    fun JSON_을_읽는다() {
        val parsed = FoodCatalog.parse(
            """{"foods":[{"code":"F001","name":"밥","serving":"1공기","kcal":300,"group":"밥"},
               {"code":"F002","name":"국","serving":"1그릇","kcal":80,"group":"국","aliases":["탕"]}]}"""
        )
        assertEquals(2, parsed.foods.size)
        assertEquals(listOf("탕"), parsed.foods[1].aliases)
        assertEquals("국", parsed.search("탕").single().name)
    }
}
