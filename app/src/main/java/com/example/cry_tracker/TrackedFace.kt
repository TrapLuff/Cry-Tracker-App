package com.example.cry_tracker

data class TrackedFace(
    val id: Int,
    var centerX: Float,
    var centerY: Float,

    var cryScore: Float = 0f,
    var lowEyeFrames: Int = 0
)