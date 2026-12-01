package com.example.myapplication01.ui.activity

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.DailyPhotoEntity
import com.example.myapplication01.data.photo.PhotoStore
import com.example.myapplication01.databinding.ActivityPanoramaBinding
import com.example.myapplication01.ui.fragment.RecordFragment
import com.example.myapplication01.util.OwnerId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 파노라마 보기 (README 기획안 4장): 그동안의 오운완 사진을 날짜 순서대로 보여주는 슬라이드쇼.
 * - 사진이 서서히 겹치며 바뀐다(크로스페이드). 마지막 사진 다음에는 처음으로 돌아간다.
 * - 바뀌는 간격은 아래 슬라이더로 1 ~ 3초(0.5초 단위) 사이에서 고르고, 다음에 열 때도 유지된다.
 * - 메모리를 아끼려고 사진은 보여줄 때마다 한 장씩 복호화해서 읽는다.
 */
class PanoramaActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPanoramaBinding
    private var photos: List<DailyPhotoEntity> = emptyList()
    private var index = 0

    /** 지금 앞에 보이는 사진 뷰 (두 장을 번갈아 쓴다) */
    private lateinit var front: ImageView
    private lateinit var back: ImageView

    val intervalMs: Long get() = intervalFromProgress(binding.intervalSeek.progress)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPanoramaBinding.inflate(layoutInflater)
        setContentView(binding.root)
        front = binding.photoFront
        back = binding.photoBack

        binding.closeButton.setOnClickListener { finish() }
        binding.intervalSeek.progress = progressFromInterval(prefs().getLong(KEY_INTERVAL, DEFAULT_INTERVAL_MS))
        updateIntervalLabel()
        binding.intervalSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                updateIntervalLabel()
                prefs().edit().putLong(KEY_INTERVAL, intervalMs).apply()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })

        val ownerId = OwnerId.current(this)
        if (ownerId == null) {
            showEmpty()
            return
        }
        lifecycleScope.launch {
            photos = withContext(AppDispatchers.io) { AppDatabase.getInstance(this@PanoramaActivity).dailyPhotoDao().getAll(ownerId) }
            if (photos.isEmpty()) {
                showEmpty()
                return@launch
            }
            // 화면이 보이는 동안만 넘긴다 (홈 화면으로 나가면 멈췄다가 돌아오면 이어서)
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    show(ownerId, index)
                    delay(intervalMs)
                    index = (index + 1) % photos.size
                }
            }
        }
    }

    private suspend fun show(ownerId: String, i: Int) {
        val photo = photos[i]
        val bitmap: Bitmap? = withContext(AppDispatchers.io) { PhotoStore.get(this@PanoramaActivity).load(ownerId, photo.date) }
        binding.dateCaption.text = getString(R.string.record_photo_badge, RecordFragment.prettyDate(photo.date))
        binding.counter.text = getString(R.string.panorama_counter, i + 1, photos.size)
        crossfadeTo(bitmap)
    }

    /** 뒤에 있던 뷰에 새 사진을 놓고 서서히 나타나게, 앞의 사진은 서서히 사라지게 한 뒤 앞뒤를 바꾼다 */
    private fun crossfadeTo(bitmap: Bitmap?) {
        val fadeMs = minOf(FADE_MS, intervalMs / 2)
        val incoming = back
        val outgoing = front
        incoming.animate().cancel()
        outgoing.animate().cancel()
        incoming.setImageBitmap(bitmap)
        incoming.alpha = 0f
        incoming.bringToFront()
        incoming.animate().alpha(1f).setDuration(fadeMs).start()
        outgoing.animate().alpha(0f).setDuration(fadeMs).withEndAction { outgoing.setImageDrawable(null) }.start()
        // 위에 그려지는 컨트롤(닫기, 날짜, 간격)은 계속 사진 위에 있도록
        binding.closeButton.bringToFront()
        (binding.dateCaption.parent as View).bringToFront()
        binding.intervalPanel.bringToFront()
        front = incoming
        back = outgoing
    }

    private fun showEmpty() {
        binding.emptyText.visibility = View.VISIBLE
        binding.dateCaption.visibility = View.GONE
        binding.counter.visibility = View.GONE
    }

    private fun updateIntervalLabel() {
        binding.intervalLabel.text = getString(R.string.panorama_interval, intervalMs / 1000f)
    }

    private fun prefs() = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 테스트용: 지금 보이는 사진의 날짜 */
    val currentDate: String? get() = photos.getOrNull(index)?.date

    companion object {
        private const val PREFS_NAME = "panorama_prefs"
        private const val KEY_INTERVAL = "interval_ms"
        const val MIN_INTERVAL_MS = 1_000L
        const val MAX_INTERVAL_MS = 3_000L
        private const val STEP_MS = 500L
        const val DEFAULT_INTERVAL_MS = 2_000L
        private const val FADE_MS = 600L

        /** 슬라이더 0..4 → 1.0 ~ 3.0초 (0.5초 단위) */
        fun intervalFromProgress(progress: Int): Long = (MIN_INTERVAL_MS + progress * STEP_MS).coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS)

        fun progressFromInterval(ms: Long): Int = ((ms.coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS) - MIN_INTERVAL_MS) / STEP_MS).toInt()

        fun newIntent(context: Context) = Intent(context, PanoramaActivity::class.java)
    }
}
