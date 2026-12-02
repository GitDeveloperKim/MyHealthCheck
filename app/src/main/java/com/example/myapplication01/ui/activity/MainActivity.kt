package com.example.myapplication01.ui.activity

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import com.example.myapplication01.ui.fragment.MainFragment
import com.example.myapplication01.R
import com.example.myapplication01.vo.Sex
import com.example.myapplication01.vo.User
import com.example.myapplication01.databinding.ActivityMainBinding
import com.example.myapplication01.ui.fragment.HealthFragment
import com.example.myapplication01.ui.fragment.RecordFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import com.example.myapplication01.util.PreferenceManager
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.myapplication01.reminder.WorkoutReminder

class MainActivity : AppCompatActivity() {
    lateinit var data1: String // lateinit + var // Long, Short, Double, Floate, Boolean, Byte 타입 불가
    var data2: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 바인딩 객체 획득
        val binding = ActivityMainBinding.inflate(layoutInflater)

        // 액티비티 화면 출력
        setContentView(binding.root)

        // 로그인한 사용자 이름을 타이틀에 표시
        PreferenceManager.getName(this)?.let { title = it }

        // 운동 알림: 이 계정 설정대로 다시 예약 (로그인 · 앱 재설치 후에도 이어지게)
        WorkoutReminder.sync(this)

        // 첫 화면: 프로필 + body 사진(MainFragment)을 바로 보여준다.
        // 화면 회전 등으로 다시 만들어질 때는 FragmentManager 가 이전 프래그먼트를 복원하므로 처음에만 추가.
        if (savedInstanceState == null) showProfile()

        binding.profileButton.setOnClickListener { showProfile() }
        binding.exerciseListButton.setOnClickListener { showExerciseList() }
        binding.recordButton.setOnClickListener { showRecord() }
    }

    fun showProfile() = showFragment(MainFragment())

    fun showExerciseList() = showFragment(HealthFragment())

    /** 기록(오늘의 오운완) 화면 */
    fun showRecord() = showFragment(RecordFragment.newInstance())

    /**
     * 지난 날짜의 기록을 보기 전용으로 (Calendar 탭에서 날짜를 눌렀을 때).
     * 뒤로가기를 누르면 달력으로 돌아온다.
     */
    fun showRecordOf(date: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_view, RecordFragment.newInstance(date))
            .addToBackStack(null)
            .commit()
    }

    /** 아래 버튼으로 화면을 바꿀 때는 뒤로가기 기록(지난 날짜 보기)을 비운다 */
    private fun showFragment(fragment: Fragment) {
        supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_view, fragment)
            .commit()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.action_logout) {
            logout()
            return true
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
            WorkoutReminder.cancel(this@MainActivity) // 로그아웃하면 운동 알림도 멈춤
            startActivity(Intent(this@MainActivity, LoginActivity::class.java))
            finish()
        }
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