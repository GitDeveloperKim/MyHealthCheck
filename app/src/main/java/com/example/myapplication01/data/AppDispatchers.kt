package com.example.myapplication01.data

import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** 파일 · DB 처럼 오래 걸리는 작업을 돌릴 곳. 테스트에서는 바로 실행되는 디스패처로 바꿔 끼운다 */
object AppDispatchers {
    @VisibleForTesting
    var io: CoroutineDispatcher = Dispatchers.IO
}
