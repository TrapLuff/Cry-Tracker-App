package com.example.cry_tracker

import android.graphics.Rect

data class FaceDisplayData(
    val rect: Rect,
    val cryScore: Float,
    val id: Int
)