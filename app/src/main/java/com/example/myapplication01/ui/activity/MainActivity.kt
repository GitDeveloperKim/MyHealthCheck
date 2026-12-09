package com.example.myapplication01.ui.activity

import com.example.myapplication01.reminder.PlanReminder
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import androidx.core.view.MenuCompat
import com.example.myapplication01.ui.fragment.MainFragment
import com.example.myapplication01.R
import com.example.myapplication01.vo.Sex
import com.example.myapplication01.vo.User
import com.example.myapplication01.databinding.ActivityMainBinding
import com.example.myapplication01.ui.fragment.DietFragment
import com.example.myapplication01.ui.fragment.InputFragment
import com.example.myapplication01.ui.fragment.RecordFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.widget.QuickLogWidget
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.myapplication01.reminder.MealReminder
import com.example.myapplication01.reminder.WorkoutReminder
import com.google.android.material.bottomnavigation.BottomNavigationView

class MainActivity : AppCompatActivity() {
    lateinit var data1: String // lateinit + var // Long, Short, Double, Floate, Boolean, Byte 타입 불가
    var data2: Int? = null

    private lateinit var bottomNav: BottomNavigationView

    /** 입력하기 탭을 열 때 처음 보여줄 페이지 ([showDiet] 이면 Diet) */

    private var pendingInputTab = InputFragment.TAB_HEALTH

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 바인딩 객체 획득
        val binding = ActivityMainBinding.inflate(layoutInflater)

        // 액티비티 화면 출력
        setContentView(binding.root)

        // 로그인한 사용자 이름을 타이틀에 표시
        PreferenceManager.getName(this)?.let { title = it }

        // 운동 · 식사 알림: 이 계정 설정대로 다시 예약 (로그인 · 앱 재설치 후에도 이어지게)
        WorkoutReminder.sync(this)
        MealReminder.sync(this)
        PlanReminder.syncLater(this) // 운동 계획 알림 (DB 에서 다음 알림을 찾아 건다)

        // 첫 화면: 프로필 + body 사진(MainFragment)을 바로 보여준다.
        // 화면 회전 등으로 다시 만들어질 때는 FragmentManager 가 이전 프래그먼트를 복원하므로 처음에만 추가.
        bottomNav = binding.bottomNav
        val openDiet = savedInstanceState == null && intent.getBooleanExtra(EXTRA_OPEN_DIET, false)
        val openHealth = savedInstanceState == null && !openDiet && intent.getBooleanExtra(EXTRA_OPEN_HEALTH, false)
        if (savedInstanceState == null && !openDiet && !openHealth) showFragment(MainFragment())

        // 아래 탭: 프로필 / 입력하기 / 기록 보기
        binding.bottomNav.setOnNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_profile -> showFragment(MainFragment())
                R.id.nav_input -> {
                    showFragment(InputFragment.newInstance(pendingInputTab))
                    pendingInputTab = InputFragment.TAB_HEALTH
                }
                R.id.nav_records -> showFragment(RecordFragment.newInstance())
                else -> return@setOnNavigationItemSelectedListener false
            }
            true
        }
        // 지금 탭을 다시 누르면: 지난 날짜 기록을 보고 있었다면 닫고 탭 첫 화면으로
        binding.bottomNav.setOnNavigationItemReselectedListener {
            supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        // 식사 알림을 눌러 열었으면 바로 입력하기 › Diet (오늘)
        if (openDiet) showDiet()
        // 운동 계획 알림을 눌러 열었으면 바로 입력하기 › Health (운동 목록)
        if (openHealth) showExerciseList()
    }

    /*
     * 다른 화면에서 아래 탭 화면으로 갈 때는 아래 탭을 선택한다 → 탭 강조와 화면이 항상 일치.
     * (예: 기록 화면의 [운동 목록으로], 달력에서 오늘 누르기)
     */
    fun showProfile() { bottomNav.selectedItemId = R.id.nav_profile }

    /** 입력하기 (Health | Diet 탭, Health = 운동 목록이 먼저 보임) */
    fun showExerciseList() { bottomNav.selectedItemId = R.id.nav_input }

    /** 입력하기의 Diet 탭 (기록 보기의 식단 카드를 눌렀을 때) */
    fun showDiet() {
        pendingInputTab = InputFragment.TAB_DIET
        bottomNav.selectedItemId = R.id.nav_input
    }

    /** 기록 보기(오늘의 오운완) 화면 */
    fun showRecord() { bottomNav.selectedItemId = R.id.nav_records }

    /**
     * 지난 날짜의 기록 (Calendar 탭에서 날짜를 눌렀을 때). 운동 기록 고치기 · 지우기, 식단 카드를 누르면 그날 식단 고치기.
     * 뒤로가기를 누르면 달력으로 돌아온다.
     */
    fun showRecordOf(date: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_view, RecordFragment.newInstance(date))
            .addToBackStack(null)
            .commit()
    }

    /**
     * 지난 날짜의 식단 고치기 (달력 → 그날 기록 → 식단 카드). 뒤로가기를 누르면 그날 기록으로 돌아온다.
     * 입력하기 › Diet 와 같은 화면이라 음식 넣기 · 인분 · 지우기 · 안 먹었어요 · 사진 모두 된다.
     */
    fun showDietOf(date: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_view, DietFragment.newInstance(date))
            .addToBackStack(null)
            .commit()
    }

    /** 아래 탭으로 화면을 바꿀 때는 뒤로가기 기록(지난 날짜 보기)을 비운다 */
    private fun showFragment(fragment: Fragment) {
        supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_view, fragment)
            .commit()
    }

    /** 앱을 나갈 때 홈 화면 위젯을 다시 그린다 (로그인한 계정 · 추가 / 삭제한 운동 반영) */
    override fun onStop() {
        super.onStop()
        QuickLogWidget.refreshAll(this)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        MenuCompat.setGroupDividerEnabled(menu, true) // 계정 정보와 버튼 사이 구분선
        return true
    }

    /** 메뉴를 열 때마다 지금 계정의 이름 · 이메일을 맨 위에 보여준다 (누를 수 없는 줄) */
    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_account_name)?.title = PreferenceManager.getName(this) ?: getString(R.string.profile_unknown_name)
        menu.findItem(R.id.action_account_email)?.let { item ->
            val email = PreferenceManager.getEmail(this)
            item.title = email.orEmpty()
            item.isVisible = !email.isNullOrEmpty()
        }
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_edit_profile -> {
                // 신체 정보 수정 화면. 돌아오면 프로필이 다시 그려진다 (onResume / 화면 재진입)
                startActivity(ProfileSetupActivity.editIntent(this))
                return true
            }
            R.id.action_logout -> {
                logout()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun logout() {
        lifecycleScope.launch {
            try {
                // Credential Manager 에 저장된 로그인 상태 초기화
                CredentialManager.create(this@MainActivity)
                    .clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.e("MainActivity", "clearCredentialState 실패", e)
            }
            PreferenceManager.clear(this@MainActivity)
            WorkoutReminder.cancel(this@MainActivity) // 로그아웃하면 운동 · 식사 알림도 멈춤
            MealReminder.cancelAll(this@MainActivity)
            PlanReminder.cancelAll(this@MainActivity)
            QuickLogWidget.refreshAll(this@MainActivity) // 위젯: "앱에서 로그인해 주세요"
            startActivity(Intent(this@MainActivity, LoginActivity::class.java))
            finish()
        }
    }

    companion object {
        /** true = 처음에 입력하기 › Diet 를 연다 (식사 알림을 눌렀을 때, [LoginActivity] 가 넘겨줌) */
        const val EXTRA_OPEN_DIET = "open_diet"

        /** true = 처음에 입력하기 › Health 를 연다 (운동 계획 알림을 눌렀을 때) */
        const val EXTRA_OPEN_HEALTH = "open_health"
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_BACK -> Log.d("kkang", "back button click")
            KeyEvent.KEYCODE_VOLUME_UP -> Log.d("kkang", "volume up button click")
            KeyEvent.KEYCODE_VOLUME_DOWN -> Log.d("kkang", "volume down button click")
        }
        return super.onKeyDown(keyCode, event)
    }
}