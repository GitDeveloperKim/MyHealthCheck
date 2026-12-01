package com.example.myapplication01.ui.activity

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import com.example.myapplication01.ui.fragment.MainFragment
import com.example.myapplication01.R
import com.example.myapplication01.vo.Sex
import com.example.myapplication01.vo.User
import com.example.myapplication01.databinding.ActivityMainBinding
import com.example.myapplication01.ui.fragment.HealthFragment
import com.example.myapplication01.util.PreferenceManager
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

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

        // 첫 화면: 프로필 + body 사진(MainFragment)을 바로 보여준다.
        // 화면 회전 등으로 다시 만들어질 때는 FragmentManager 가 이전 프래그먼트를 복원하므로 처음에만 추가.
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.fragment_view, MainFragment())
                .commit()
        }

        // 뷰 객체 이용
        binding.trainingButton.setOnClickListener{
            Toast.makeText(this, "training btn ", Toast.LENGTH_SHORT).show()
            supportFragmentManager.beginTransaction()
                .replace(
                    R.id.fragment_view,
                    MainFragment()
                )
                .commit()
        }

        binding.calorieButton.setOnClickListener{
            Toast.makeText(this, "calorie btn", Toast.LENGTH_SHORT).show()
            supportFragmentManager.beginTransaction()
                .replace(
                    R.id.fragment_view,
                    HealthFragment()
                )
                .commit()
        }

        binding.timerButton.setOnClickListener{
            Toast.makeText(this, "timer btn", Toast.LENGTH_SHORT).show()
            val intent: Intent = Intent(this, TimerActivity::class.java)
            startActivity(intent)
        }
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