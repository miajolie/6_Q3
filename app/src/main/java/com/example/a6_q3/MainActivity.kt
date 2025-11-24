package com.example.a6_q3

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
//New Imports
import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlin.math.*

class MainActivity : ComponentActivity() {
    private var audioRecord: AudioRecord? = null
    private var isRecording = mutableStateOf(false)
    private var currentDb = mutableStateOf(0f)
    private var maxDb = mutableStateOf(0f)
    private var minDb = mutableStateOf(0f)
    private var isAlertActive = mutableStateOf(false)
    private val dbHistory = mutableStateListOf<Float>()
    private var recordingJob: Job? = null

    private val sampleRate = 44100
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT
    private val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)

    private val thresholdDb = 80f // Alert threshold

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startRecording()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            SoundMeterTheme {
                SoundMeterScreen(
                    currentDb = currentDb.value,
                    maxDb = maxDb.value,
                    minDb = minDb.value,
                    isRecording = isRecording.value,
                    isAlertActive = isAlertActive.value,
                    dbHistory = dbHistory,
                    thresholdDb = thresholdDb,
                    onToggleRecording = { toggleRecording() }
                )
            }
        }
    }

    private fun toggleRecording() {
        if (isRecording.value) {
            stopRecording()
        } else {
            checkPermissionAndStart()
        }
    }

    private fun checkPermissionAndStart() {
        when {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED -> {
                startRecording()
            }
            else -> {
                requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    private fun startRecording() {
        try {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }

            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                audioFormat,
                bufferSize
            )

            audioRecord?.startRecording()
            isRecording.value = true
            minDb.value = 999f
            maxDb.value = 0f
            dbHistory.clear()

            recordingJob = CoroutineScope(Dispatchers.IO).launch {
                val buffer = ShortArray(bufferSize)

                while (isActive && isRecording.value) {
                    val readSize = audioRecord?.read(buffer, 0, bufferSize) ?: 0

                    if (readSize > 0) {
                        // Calculate RMS (Root Mean Square)
                        var sum = 0.0
                        for (i in 0 until readSize) {
                            sum += buffer[i] * buffer[i]
                        }
                        val rms = sqrt(sum / readSize)

                        // Convert to decibels
                        // Reference: 20 * log10(rms / reference)
                        // Using a reference value for normalization
                        val db = if (rms > 1) {
                            20 * log10(rms / 1.0)
                        } else {
                            0.0
                        }

                        val dbValue = db.toFloat().coerceIn(0f, 120f)

                        withContext(Dispatchers.Main) {
                            currentDb.value = dbValue

                            // Update min/max
                            if (dbValue > maxDb.value) maxDb.value = dbValue
                            if (dbValue < minDb.value && dbValue > 0) minDb.value = dbValue

                            // Update history for waveform
                            dbHistory.add(dbValue)
                            if (dbHistory.size > 100) {
                                dbHistory.removeAt(0)
                            }

                            // Check threshold
                            isAlertActive.value = dbValue > thresholdDb
                        }
                    }

                    delay(50) // Update ~20 times per second
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            isRecording.value = false
        }
    }

    private fun stopRecording() {
        isRecording.value = false
        recordingJob?.cancel()
        audioRecord?.stop()
        audioRecord?.release()
        audioRecord = null
        isAlertActive.value = false
    }

    override fun onDestroy() {
        super.onDestroy()
        stopRecording()
    }
}

@Composable
fun SoundMeterScreen(
    currentDb: Float,
    maxDb: Float,
    minDb: Float,
    isRecording: Boolean,
    isAlertActive: Boolean,
    dbHistory: List<Float>,
    thresholdDb: Float,
    onToggleRecording: () -> Unit
) {
    val backgroundColor = if (isAlertActive) {
        Color(0xFF4A0E0E)
    } else {
        Color(0xFF0A1929)
    }

    val animatedBg by animateColorAsState(
        targetValue = backgroundColor,
        animationSpec = tween(300),
        label = "bg"
    )

    // Alert pulse animation
    val infiniteTransition = rememberInfiniteTransition(label = "alert")
    val alertPulse by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = animatedBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Title
            Text(
                text = "SOUND METER",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(top = 16.dp)
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Alert indicator
            if (isAlertActive) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFFF5252).copy(alpha = alertPulse)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Alert",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "LOUD NOISE DETECTED!",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Main circular meter
            CircularSoundMeter(
                currentDb = currentDb,
                thresholdDb = thresholdDb,
                isRecording = isRecording
            )

            Spacer(modifier = Modifier.height(32.dp))

            // Waveform visualization
            if (isRecording) {
                WaveformVisualizer(
                    dbHistory = dbHistory,
                    thresholdDb = thresholdDb
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Stats cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatCard(
                    label = "MIN",
                    value = if (minDb < 999f) minDb else 0f,
                    icon = Icons.Default.KeyboardArrowDown,
                    color = Color(0xFF4CAF50)
                )
                StatCard(
                    label = "MAX",
                    value = maxDb,
                    icon = Icons.Default.KeyboardArrowUp,
                    color = Color(0xFFFF5252)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Sound level bar
            SoundLevelBar(currentDb = currentDb, thresholdDb = thresholdDb)

            Spacer(modifier = Modifier.weight(1f))

            // Control button
            Button(
                onClick = onToggleRecording,
                modifier = Modifier
                    .size(80.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRecording) Color(0xFFFF5252) else Color(0xFF4CAF50)
                )
            ) {
                Icon(
                    imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.PlayArrow,
                    contentDescription = if (isRecording) "Stop" else "Start",
                    modifier = Modifier.size(40.dp),
                    tint = Color.White
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = if (isRecording) "Tap to stop" else "Tap to start",
                fontSize = 16.sp,
                color = Color.White.copy(alpha = 0.7f)
            )

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
fun CircularSoundMeter(currentDb: Float, thresholdDb: Float, isRecording: Boolean) {
    val animatedDb by animateFloatAsState(
        targetValue = currentDb,
        animationSpec = tween(100, easing = LinearEasing),
        label = "db"
    )

    val meterColor = when {
        currentDb > thresholdDb -> Color(0xFFFF5252)
        currentDb > 60 -> Color(0xFFFFA726)
        currentDb > 40 -> Color(0xFFFFD54F)
        else -> Color(0xFF4CAF50)
    }

    Box(
        modifier = Modifier.size(280.dp),
        contentAlignment = Alignment.Center
    ) {
        // Outer glow
        if (isRecording) {
            Canvas(modifier = Modifier.size(300.dp)) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            meterColor.copy(alpha = 0.3f),
                            Color.Transparent
                        )
                    ),
                    radius = size.width / 2
                )
            }
        }

        // Circular progress
        Canvas(modifier = Modifier.size(280.dp)) {
            val centerX = size.width / 2
            val centerY = size.height / 2
            val radius = size.width / 2 - 30f

            // Background arc
            drawArc(
                color = Color.White.copy(alpha = 0.1f),
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                style = Stroke(width = 30f, cap = StrokeCap.Round),
                topLeft = Offset(centerX - radius, centerY - radius),
                size = Size(radius * 2, radius * 2)
            )

            // Progress arc (0-120 dB range)
            val progress = (animatedDb / 120f).coerceIn(0f, 1f)
            val sweepAngle = progress * 270f

            drawArc(
                brush = Brush.sweepGradient(
                    0f to Color(0xFF4CAF50),
                    0.5f to Color(0xFFFFD54F),
                    0.7f to Color(0xFFFFA726),
                    1f to Color(0xFFFF5252)
                ),
                startAngle = 135f,
                sweepAngle = sweepAngle,
                useCenter = false,
                style = Stroke(width = 30f, cap = StrokeCap.Round),
                topLeft = Offset(centerX - radius, centerY - radius),
                size = Size(radius * 2, radius * 2)
            )

            // Threshold indicator
            val thresholdAngle = 135f + (thresholdDb / 120f) * 270f
            val thresholdRad = Math.toRadians(thresholdAngle.toDouble())
            val thresholdX = centerX + (radius * cos(thresholdRad)).toFloat()
            val thresholdY = centerY + (radius * sin(thresholdRad)).toFloat()

            drawCircle(
                color = Color.White,
                radius = 8f,
                center = Offset(thresholdX, thresholdY)
            )
        }

        // Center display
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "${animatedDb.toInt()}",
                fontSize = 64.sp,
                fontWeight = FontWeight.Bold,
                color = meterColor
            )
            Text(
                text = "dB",
                fontSize = 24.sp,
                fontWeight = FontWeight.Light,
                color = Color.White.copy(alpha = 0.7f)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = getSoundLevel(currentDb),
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.9f)
            )
        }
    }
}

@Composable
fun WaveformVisualizer(dbHistory: List<Float>, thresholdDb: Float) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White.copy(alpha = 0.05f)
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (dbHistory.isEmpty()) return@Canvas

            val width = size.width
            val height = size.height
            val barWidth = width / 100f
            val maxDb = 120f

            for (i in dbHistory.indices) {
                val db = dbHistory[i]
                val barHeight = (db / maxDb * height * 0.8f).coerceIn(0f, height)
                val x = i * barWidth

                val color = if (db > thresholdDb) {
                    Color(0xFFFF5252)
                } else if (db > 60) {
                    Color(0xFFFFA726)
                } else {
                    Color(0xFF4CAF50)
                }

                drawRoundRect(
                    color = color.copy(alpha = 0.8f),
                    topLeft = Offset(x, height - barHeight),
                    size = Size(barWidth * 0.8f, barHeight),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            }

            // Threshold line
            val thresholdY = height - (thresholdDb / maxDb * height * 0.8f)
            drawLine(
                color = Color.White.copy(alpha = 0.5f),
                start = Offset(0f, thresholdY),
                end = Offset(width, thresholdY),
                strokeWidth = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
            )
        }
    }
}

@Composable
fun StatCard(label: String, value: Float, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color) {
    Card(
        modifier = Modifier
            .width(160.dp)
            .height(100.dp),
        colors = CardDefaults.cardColors(
            containerColor = color.copy(alpha = 0.15f)
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = color,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = label,
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.7f),
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${value.toInt()} dB",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}

@Composable
fun SoundLevelBar(currentDb: Float, thresholdDb: Float) {
    val animatedDb by animateFloatAsState(
        targetValue = currentDb,
        animationSpec = tween(100),
        label = "bar"
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Quiet",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.5f)
            )
            Text(
                text = "Loud",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.5f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White.copy(alpha = 0.1f))
        ) {
            // Gradient fill
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((animatedDb / 120f).coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF4CAF50),
                                Color(0xFFFFD54F),
                                Color(0xFFFFA726),
                                Color(0xFFFF5252)
                            )
                        )
                    )
            )

            // Threshold marker
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(3.dp)
                    .align(Alignment.CenterStart)
                    .offset(x = ((thresholdDb / 120f) * 360).dp)
                    .background(Color.White)
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Threshold: ${thresholdDb.toInt()} dB",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.5f),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

fun getSoundLevel(db: Float): String {
    return when {
        db < 20 -> "Very Quiet"
        db < 40 -> "Quiet"
        db < 60 -> "Moderate"
        db < 80 -> "Loud"
        db < 100 -> "Very Loud"
        else -> "Extremely Loud"
    }
}

@Composable
fun SoundMeterTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF4CAF50),
            secondary = Color(0xFFFF5252)
        ),
        content = content
    )
}