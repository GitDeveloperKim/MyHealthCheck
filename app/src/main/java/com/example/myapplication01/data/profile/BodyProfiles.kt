package com.example.myapplication01.data.profile

import android.content.Context
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.BodyProfileEntity
import com.example.myapplication01.data.energy.EnergyCalculator
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import kotlinx.coroutines.withContext

/**
 * 지금 로그인한 계정의 신체 정보 (나이 · 키 · 몸무게 · 성별) — 암호화된 DB 의 body_profile.
 *
 * - "신체 정보를 넣었는지" 는 로그인 직후 화면을 바로 정해야 해서 SharedPreferences 에 표시만 남긴다 (값은 없음).
 * - 예전 버전이 SharedPreferences 에 평문으로 남긴 값은 처음 읽을 때 DB 로 옮기고 지운다.
 */
object BodyProfiles {

    /** 신체 정보. 로그인 전이거나 아직 넣지 않았으면 null */
    suspend fun get(context: Context): BodyProfileEntity? {
        val ownerId = OwnerId.current(context) ?: return null
        return withContext(AppDispatchers.io) {
            val dao = AppDatabase.getInstance(context).bodyProfileDao()
            migrateLegacy(context, ownerId)
            dao.get(ownerId)
        }
    }

    /** 권장 섭취량 계산용. 정보를 아직 넣지 않았거나 값이 이상하면 null */
    suspend fun body(context: Context): EnergyCalculator.Body? =
        get(context)?.let { EnergyCalculator.Body(it.age, it.heightCm, it.weightKg, it.sex) }?.takeIf { it.isValid }

    /** 저장하고 "넣었음" 표시. 로그인 전이면 아무것도 하지 않는다 */
    suspend fun save(context: Context, age: Int, heightCm: Float, weightKg: Float, sex: Sex) {
        val ownerId = OwnerId.current(context) ?: return
        withContext(AppDispatchers.io) {
            AppDatabase.getInstance(context).bodyProfileDao()
                .save(BodyProfileEntity(ownerId, age, heightCm, weightKg, sex, System.currentTimeMillis()))
            PreferenceManager.removeLegacyProfile(context) // 옛 평문 값이 남아 있으면 지운다
        }
        PreferenceManager.markProfileCompleted(context)
    }

    /** 옛 평문 값 → DB (DB 에 이미 있으면 DB 값을 두고 평문만 지운다) */
    private suspend fun migrateLegacy(context: Context, ownerId: String) {
        val legacy = PreferenceManager.legacyProfile(context) ?: return
        val dao = AppDatabase.getInstance(context).bodyProfileDao()
        if (dao.get(ownerId) == null) {
            dao.save(BodyProfileEntity(ownerId, legacy.age, legacy.heightCm, legacy.weightKg, legacy.sex, System.currentTimeMillis()))
        }
        PreferenceManager.removeLegacyProfile(context)
    }
}
