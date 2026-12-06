package com.example.myapplication01.data.profile

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.energy.EnergyCalculator
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 신체 정보: 암호화된 DB 에 계정별 저장, 옛 평문(SharedPreferences) 값 옮기기 — DB 버전 8 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BodyProfilesTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private val email = "body@example.com"
    private val prefs get() = context.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        PreferenceManager.saveUser(context, email = email, name = null, photoUrl = null)
    }

    @After
    fun tearDown() {
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    private fun plainKeys() = prefs.all.keys.filter { k -> listOf("_age", "_height_cm", "_weight_kg", "_sex").any { k.endsWith(it) } }

    @Test
    fun 저장하면_DB_에_들어가고_넣었음_표시만_남는다() = runBlocking {
        assertNull(BodyProfiles.get(context))
        assertFalse(PreferenceManager.isProfileCompleted(context))

        BodyProfiles.save(context, 30, 175f, 70f, Sex.MALE)

        val row = db.bodyProfileDao().get(OwnerId.of(email))!!
        assertEquals(30, row.age)
        assertEquals(175f, row.heightCm, 0f)
        assertEquals(70f, row.weightKg, 0f)
        assertEquals(Sex.MALE, row.sex)
        assertTrue(PreferenceManager.isProfileCompleted(context))
        assertEquals(emptyList<String>(), plainKeys()) // 평문 값 없음
        assertEquals(EnergyCalculator.Body(30, 175f, 70f, Sex.MALE), BodyProfiles.body(context))
    }

    @Test
    fun 다시_저장하면_덮어쓴다() = runBlocking {
        BodyProfiles.save(context, 30, 175f, 70f, Sex.MALE)
        BodyProfiles.save(context, 31, 175f, 68.5f, Sex.FEMALE)
        val p = BodyProfiles.get(context)!!
        assertEquals(31, p.age)
        assertEquals(68.5f, p.weightKg, 0f)
        assertEquals(Sex.FEMALE, p.sex)
        assertEquals(1, db.query("SELECT COUNT(*) FROM body_profile", null).use { it.moveToFirst(); it.getInt(0) })
    }

    @Test
    fun 이상한_값이면_계산용_정보는_없다() = runBlocking {
        BodyProfiles.save(context, 30, 175f, 0f, Sex.MALE)
        assertNull(BodyProfiles.body(context))
    }

    @Test
    fun 계정마다_따로() = runBlocking {
        BodyProfiles.save(context, 30, 175f, 70f, Sex.MALE)
        PreferenceManager.saveUser(context, email = "other@example.com", name = null, photoUrl = null)
        assertNull(BodyProfiles.get(context))
        assertFalse(PreferenceManager.isProfileCompleted(context))

        PreferenceManager.clear(context)
        assertNull(BodyProfiles.get(context)) // 로그인 전
    }

    @Test
    fun 옛_평문_값은_처음_읽을_때_DB_로_옮기고_지운다() = runBlocking {
        PreferenceManager.saveLegacyProfileForTesting(context, 40, 160.5f, 55f, Sex.FEMALE)
        assertEquals(4, plainKeys().size)
        assertTrue(PreferenceManager.isProfileCompleted(context))

        val p = BodyProfiles.get(context)!!

        assertEquals(40, p.age)
        assertEquals(160.5f, p.heightCm, 0f)
        assertEquals(55f, p.weightKg, 0f)
        assertEquals(Sex.FEMALE, p.sex)
        assertEquals(emptyList<String>(), plainKeys())
        assertTrue(PreferenceManager.isProfileCompleted(context)) // 입력 화면으로 다시 가지 않는다
        assertEquals(p, BodyProfiles.get(context)) // 두 번째부터는 DB 에서
    }

    @Test
    fun DB_에_이미_있으면_DB_값을_두고_평문만_지운다() = runBlocking {
        BodyProfiles.save(context, 30, 175f, 70f, Sex.MALE)
        PreferenceManager.saveLegacyProfileForTesting(context, 40, 160f, 55f, Sex.FEMALE)

        assertEquals(30, BodyProfiles.get(context)!!.age)
        assertEquals(emptyList<String>(), plainKeys())
    }
}
