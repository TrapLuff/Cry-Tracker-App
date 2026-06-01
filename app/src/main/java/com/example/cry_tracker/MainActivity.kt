package com.example.cry_tracker

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.widget.TextView
import android.widget.ProgressBar
import android.graphics.Rect
import android.widget.Button

class MainActivity : ComponentActivity() {

    private lateinit var previewView: PreviewView

    private lateinit var stateText: TextView
    private lateinit var scoreText: TextView
    private lateinit var cryProgress: ProgressBar
    private lateinit var overlay: FaceOverlayView
    private var imageRotation = 0
    private val trackedFaces = mutableListOf<TrackedFace>()
    private var nextFaceId = 1

    private var lastFpsTime = System.currentTimeMillis()
    private var frameCount = 0
    private var useFrontCamera = true
    private lateinit var switchCameraButton: Button

    private fun distance(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ): Float {

        val dx = x1 - x2
        val dy = y1 - y2

        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putBoolean(
            "useFrontCamera",
            useFrontCamera
        )
    }

    private fun findTrackedFace(
        centerX: Float,
        centerY: Float
    ): TrackedFace? {

        var best: TrackedFace? = null
        var bestDistance = Float.MAX_VALUE

        for (face in trackedFaces) {

            val d = distance(
                centerX,
                centerY,
                face.centerX,
                face.centerY
            )

            if (d < bestDistance) {
                bestDistance = d
                best = face
            }
        }

        return if (bestDistance < 150f) best else null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        useFrontCamera =
            savedInstanceState?.getBoolean(
                "useFrontCamera",
                true
            ) ?: true

        setContentView(R.layout.activity_main)

        stateText = findViewById(R.id.stateText)
        overlay = findViewById(R.id.overlay)
        previewView = findViewById(R.id.previewView)

        switchCameraButton =
            findViewById(R.id.switchCameraButton)

        switchCameraButton.setOnClickListener {
            useFrontCamera = !useFrontCamera
            startCamera()
        }

        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA),
                100
            )
        }
    }

    private fun calculateCryScore(
        trackedFace: TrackedFace,
        face: com.google.mlkit.vision.face.Face,
        smile: Float,
        leftEye: Float,
        rightEye: Float
    ): Float {

        //  улыбка (главный признак)
        val noSmile = (1f - smile).coerceIn(0f, 1f)

        //  глаза
        val eyeClosed = 1f - ((leftEye + rightEye) / 2f)

        //  анти-моргание (если глаза закрыты коротко — игнорируем)
        if (eyeClosed > 0.6f) {
            trackedFace.lowEyeFrames++
        } else {
            trackedFace.lowEyeFrames = 0
        }

        val eyeFactor =
            if (trackedFace.lowEyeFrames > 10)
                eyeClosed
            else
                0f

        //  наклон головы вниз (усталость / грусть)
        val headDown = (face.headEulerAngleX.coerceIn(0f, 20f)) / 20f

        //  instant score (сырая оценка)
        val instant =
            0.2f * noSmile +
                    0.7f * eyeFactor +
                    0.1f * headDown

        //  накопление (сглаживание)
        val alpha = 0.1f

        trackedFace.cryScore =
            trackedFace.cryScore * (1 - alpha) +
                    instant * alpha

        return trackedFace.cryScore
    }

    private val detector by lazy {
        val options = com.google.mlkit.vision.face.FaceDetectorOptions.Builder()
            .setPerformanceMode(com.google.mlkit.vision.face.FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(com.google.mlkit.vision.face.FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setClassificationMode(com.google.mlkit.vision.face.FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .build()

        com.google.mlkit.vision.face.FaceDetection.getClient(options)
    }

    private fun startCamera() {

        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({

            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build()
            preview.setSurfaceProvider(previewView.surfaceProvider)

            // 🔥 ВОТ ЭТО НОВОЕ — анализ кадров
            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            imageAnalysis.setAnalyzer(
                ContextCompat.getMainExecutor(this)
            ) { imageProxy ->

                frameCount++

                val currentTime = System.currentTimeMillis()

                if (currentTime - lastFpsTime >= 1000) {

                    val fps = frameCount

                    runOnUiThread {
                        stateText.text = "FPS: $fps"
                    }

                    frameCount = 0
                    lastFpsTime = currentTime
                }
                val rotation = imageProxy.imageInfo.rotationDegrees
                imageRotation = rotation


                val mediaImage = imageProxy.image
                if (mediaImage != null) {

                    val image = com.google.mlkit.vision.common.InputImage.fromMediaImage(
                        mediaImage,
                        imageProxy.imageInfo.rotationDegrees
                    )

                    detector.process(image)
                        .addOnSuccessListener { faces ->
                            Log.d("FACES", "Detected faces: ${faces.size}")
                            val displayFaces =
                                mutableListOf<FaceDisplayData>()
                            for (face in faces) {

                                val smile = face.smilingProbability ?: 0f
                                val leftEye = face.leftEyeOpenProbability ?: 1f
                                val rightEye = face.rightEyeOpenProbability ?: 1f


                                val rect = face.boundingBox
                                val centerX = rect.centerX().toFloat()
                                val centerY = rect.centerY().toFloat()

                                var trackedFace = findTrackedFace(
                                    centerX,
                                    centerY
                                )

                                if (trackedFace == null) {

                                    trackedFace = TrackedFace(
                                        id = nextFaceId++,
                                        centerX = centerX,
                                        centerY = centerY
                                    )

                                    trackedFaces.add(trackedFace)
                                }

                                val cryScore = calculateCryScore(
                                    trackedFace,
                                    face,
                                    smile,
                                    leftEye,
                                    rightEye
                                )


                                trackedFace.centerX = centerX
                                trackedFace.centerY = centerY

                                runOnUiThread {
                                    val img = mediaImage!!


                                }

                                /*runOnUiThread {
                                    val percent = (cryScore * 100).toInt()

                                    cryProgress.progress = percent
                                    scoreText.text = "Score: %.2f".format(cryScore)

                                    if (cryScore > 0.95f) {
                                        stateText.text = "State: Рыдание 😭"
                                        stateText.setTextColor(android.graphics.Color.RED)}
                                    else if (cryScore > 0.85f) {
                                        stateText.text = "State: Плач \uD83D\uDE22"
                                        stateText.setTextColor(android.graphics.Color.RED)
                                    } else if (cryScore > 0.65f) {
                                        stateText.text = "State: Легкая грусть 😟"
                                        stateText.setTextColor(android.graphics.Color.YELLOW)
                                    } else {
                                        stateText.text = "State: Стандартное состояние 🙂"
                                        stateText.setTextColor(android.graphics.Color.GREEN)
                                    }
                                }*/
                                displayFaces.add(
                                    FaceDisplayData(
                                        rect = rect,
                                        cryScore = cryScore,
                                        id = trackedFace.id
                                    )
                                )
                            }
                            runOnUiThread {

                                overlay.setFaces(
                                    displayFaces,
                                    mediaImage.width,
                                    mediaImage.height,
                                    useFrontCamera,
                                    imageRotation
                                )
                            }
                        }
                        .addOnCompleteListener {
                            imageProxy.close()
                        }

                } else {
                    imageProxy.close()
                }
            }

            val cameraSelector =
                if (useFrontCamera)
                    CameraSelector.DEFAULT_FRONT_CAMERA
                else
                    CameraSelector.DEFAULT_BACK_CAMERA

            cameraProvider.unbindAll()

            cameraProvider.bindToLifecycle(
                this,
                cameraSelector,
                preview,
                imageAnalysis
            )

        }, ContextCompat.getMainExecutor(this))
    }


}