package com.friday.jarvis2.ai

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import com.friday.jarvis2.data.JarvisPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class AcousticVoiceprint(
    val bands: DoubleArray,
    val pitchHz: Double,
    val centroidNorm: Double,
    val rolloffNorm: Double,
    val zcr: Double,
    val noiseFloorRms: Double = 0.024
)

data class SpeakerCheckResult(
    val score: Int,
    val confirmed: Boolean,
    val voicedFrames: Int,
    val message: String
)

/**
 * On-device Owner Voiceprint Verification (Awaaz Pehchan).
 * Uses hardware NoiseSuppressor + AcousticEchoCanceler (when supported),
 * 16 Goertzel speech-formant bands (80-4400 Hz), autocorrelation pitch (F0),
 * spectral centroid/rolloff, ZCR, and an RMS noise gate.
 * 100% private on-device — no voice audio ever leaves the phone.
 */
class SpeakerVerifier(private val context: Context) {

    private val prefs = JarvisPreferences(context.applicationContext)

    companion object {
        private const val SAMPLE_RATE = 16000
        private const val FRAME_SIZE = 512
        private val BAND_CENTERS_HZ = doubleArrayOf(
            100.0, 150.0, 210.0, 290.0, 390.0, 510.0, 650.0, 830.0,
            1040.0, 1280.0, 1580.0, 1940.0, 2370.0, 2870.0, 3440.0, 4050.0
        )
    }

    fun isEnrolled(): Boolean = loadVoiceprint() != null

    fun loadVoiceprint(): AcousticVoiceprint? {
        val raw = prefs.ownerVoiceprintJson
        if (raw.isBlank()) return null
        return try {
            val obj = JSONObject(raw)
            val arr = obj.getJSONArray("bands")
            if (arr.length() != 16) return null
            val bands = DoubleArray(16) { i -> arr.getDouble(i) }
            AcousticVoiceprint(
                bands = bands,
                pitchHz = obj.optDouble("pitchHz", 0.0),
                centroidNorm = obj.optDouble("centroidNorm", 0.4),
                rolloffNorm = obj.optDouble("rolloffNorm", 0.5),
                zcr = obj.optDouble("zcr", 0.15),
                noiseFloorRms = obj.optDouble("noiseFloorRms", 0.024).coerceIn(0.015, 0.07)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveVoiceprint(profile: AcousticVoiceprint) {
        val obj = JSONObject().apply {
            put("version", 1)
            put("bands", JSONArray().apply { profile.bands.forEach { put(it) } })
            put("pitchHz", profile.pitchHz)
            put("centroidNorm", profile.centroidNorm)
            put("rolloffNorm", profile.rolloffNorm)
            put("zcr", profile.zcr)
            put("noiseFloorRms", profile.noiseFloorRms)
        }
        prefs.ownerVoiceprintJson = obj.toString()
    }

    fun clearVoiceprint() {
        prefs.ownerVoiceprintJson = ""
    }

    /**
     * Records a single enrollment sample (default 2.5s) and returns its extracted vector.
     */
    @SuppressLint("MissingPermission")
    suspend fun recordEnrollmentSample(durationMs: Long = 2500L): Result<AcousticVoiceprint> =
        withContext(Dispatchers.IO) {
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return@withContext Result.failure(IllegalStateException("AudioRecord unavailable"))

            val record = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    max(minBuf, FRAME_SIZE * 4)
                )
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }

            val ns = attachNoiseSuppressor(record.audioSessionId)
            val aec = attachEchoCanceler(record.audioSessionId)
            val pcm = ShortArray(FRAME_SIZE)
            val frames = mutableListOf<AcousticVoiceprint>()
            var rmsSum = 0.0
            var rmsCount = 0

            try {
                if (record.state != AudioRecord.STATE_INITIALIZED) {
                    return@withContext Result.failure(IllegalStateException("Mic init failed"))
                }
                record.startRecording()
                val endAt = System.currentTimeMillis() + durationMs
                while (System.currentTimeMillis() < endAt) {
                    val read = record.read(pcm, 0, FRAME_SIZE)
                    if (read < FRAME_SIZE / 2) continue
                    val rms = computeRms(pcm, read)
                    rmsSum += rms
                    rmsCount++
                    extractFrame(pcm, read, noiseGateRms = 0.018)?.let { frames.add(it) }
                }
            } finally {
                try { record.stop() } catch (_: Exception) {}
                try { record.release() } catch (_: Exception) {}
                try { ns?.release() } catch (_: Exception) {}
                try { aec?.release() } catch (_: Exception) {}
            }

            if (frames.size < 5) {
                return@withContext Result.failure(
                    IllegalStateException("Awaaz saaf nahi mili — mic ke paas bolkar phir try karein.")
                )
            }
            val avgRms = if (rmsCount > 0) rmsSum / rmsCount else 0.03
            val averaged = averageVectors(frames, (avgRms * 0.45).coerceIn(0.018, 0.05))
            Result.success(averaged)
        }

    /**
     * Averages 3 enrollment samples into the final saved owner voiceprint.
     */
    fun finalizeEnrollment(samples: List<AcousticVoiceprint>): AcousticVoiceprint {
        val gate = samples.map { it.noiseFloorRms }.average().coerceIn(0.018, 0.05)
        val merged = averageVectors(samples, gate)
        saveVoiceprint(merged)
        prefs.ownerVoiceLockEnabled = true
        return merged
    }

    /**
     * Tests the current speaker against the saved owner voiceprint once (2.0s window).
     */
    suspend fun testCurrentVoice(durationMs: Long = 2000L): SpeakerCheckResult {
        val owner = loadVoiceprint()
            ?: return SpeakerCheckResult(0, false, 0, "Pehle apni awaaz enroll karein.")
        val sample = recordEnrollmentSample(durationMs).getOrElse {
            return SpeakerCheckResult(0, false, 0, it.message ?: "Mic error")
        }
        val score = scoreSimilarity(owner, sample)
        val threshold = prefs.ownerVoiceThreshold
        val ok = score >= threshold
        return SpeakerCheckResult(
            score = score,
            confirmed = ok,
            voicedFrames = 10,
            message = if (ok) "Identity Confirmed ($score%)" else "Ignored — awaaz match nahi hui ($score%)"
        )
    }

    /**
     * Blocking owner voice gate used by JarvisCoreService BEFORE waking SpeechRecognizer.
     * Silently skips room noise and ignores non-owner voices completely.
     */
    @SuppressLint("MissingPermission")
    fun checkLiveWindowForOwner(windowMs: Long = 1600L): SpeakerCheckResult {
        val owner = loadVoiceprint()
            ?: return SpeakerCheckResult(100, true, 0, "Voice lock not enrolled")
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return SpeakerCheckResult(0, false, 0, "AudioRecord unavailable")

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                max(minBuf, FRAME_SIZE * 4)
            )
        } catch (_: Exception) {
            return SpeakerCheckResult(0, false, 0, "Mic busy")
        }

        val ns = attachNoiseSuppressor(record.audioSessionId)
        val aec = attachEchoCanceler(record.audioSessionId)
        val pcm = ShortArray(FRAME_SIZE)
        val frames = mutableListOf<AcousticVoiceprint>()

        try {
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                return SpeakerCheckResult(0, false, 0, "Mic init failed")
            }
            record.startRecording()
            val endAt = System.currentTimeMillis() + windowMs
            while (System.currentTimeMillis() < endAt) {
                val read = record.read(pcm, 0, FRAME_SIZE)
                if (read < FRAME_SIZE / 2) continue
                extractFrame(pcm, read, noiseGateRms = owner.noiseFloorRms)?.let { frames.add(it) }
            }
        } catch (_: Exception) {
            return SpeakerCheckResult(0, false, 0, "Capture interrupted")
        } finally {
            try { record.stop() } catch (_: Exception) {}
            try { record.release() } catch (_: Exception) {}
            try { ns?.release() } catch (_: Exception) {}
            try { aec?.release() } catch (_: Exception) {}
        }

        if (frames.size < 3) {
            return SpeakerCheckResult(0, false, frames.size, "Noise/silence ignored")
        }

        val avgFrame = averageVectors(frames, owner.noiseFloorRms)
        val avgScore = scoreSimilarity(owner, avgFrame)
        val topScores = frames.map { scoreSimilarity(owner, it) }.sortedDescending()
        val takeCount = max(2, (topScores.size * 0.45).toInt())
        val topAvg = topScores.take(takeCount).average().toInt()
        val finalScore = (avgScore * 0.65 + topAvg * 0.35).toInt().coerceIn(0, 100)
        val threshold = prefs.ownerVoiceThreshold
        return SpeakerCheckResult(
            score = finalScore,
            confirmed = finalScore >= threshold,
            voicedFrames = frames.size,
            message = if (finalScore >= threshold) "Owner confirmed ($finalScore%)" else "Other voice ignored ($finalScore%)"
        )
    }

    private fun attachNoiseSuppressor(sessionId: Int): NoiseSuppressor? {
        return try {
            if (NoiseSuppressor.isAvailable()) {
                NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun attachEchoCanceler(sessionId: Int): AcousticEchoCanceler? {
        return try {
            if (AcousticEchoCanceler.isAvailable()) {
                AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun computeRms(pcm: ShortArray, len: Int): Double {
        var sum = 0.0
        for (i in 0 until len) {
            val s = pcm[i] / 32768.0
            sum += s * s
        }
        return sqrt(sum / max(1, len))
    }

    private fun computeZcr(pcm: ShortArray, len: Int): Double {
        var cross = 0
        for (i in 1 until len) {
            if ((pcm[i - 1] >= 0 && pcm[i] < 0) || (pcm[i - 1] < 0 && pcm[i] >= 0)) cross++
        }
        return cross.toDouble() / max(1, len - 1)
    }

    private fun goertzelPower(samples: DoubleArray, len: Int, targetHz: Double): Double {
        val omega = 2.0 * PI * targetHz / SAMPLE_RATE
        val coeff = 2.0 * cos(omega)
        var sPrev = 0.0
        var sPrev2 = 0.0
        for (i in 0 until len) {
            val s = samples[i] + coeff * sPrev - sPrev2
            sPrev2 = sPrev
            sPrev = s
        }
        return sPrev2 * sPrev2 + sPrev * sPrev - coeff * sPrev * sPrev2
    }

    private fun estimatePitchHz(samples: DoubleArray, len: Int): Double {
        val minLag = SAMPLE_RATE / 340
        val maxLag = min(SAMPLE_RATE / 75, len / 2)
        if (maxLag <= minLag) return 0.0
        var energy0 = 0.0
        for (i in 0 until len - maxLag) energy0 += samples[i] * samples[i]
        if (energy0 < 1e-5) return 0.0

        var bestLag = 0
        var bestCorr = 0.0
        for (lag in minLag..maxLag) {
            var corr = 0.0
            for (i in 0 until len - maxLag) {
                corr += samples[i] * samples[i + lag]
            }
            val norm = corr / energy0
            if (norm > bestCorr) {
                bestCorr = norm
                bestLag = lag
            }
        }
        return if (bestCorr >= 0.36 && bestLag > 0) SAMPLE_RATE.toDouble() / bestLag else 0.0
    }

    private fun extractFrame(pcm: ShortArray, len: Int, noiseGateRms: Double): AcousticVoiceprint? {
        val rms = computeRms(pcm, len)
        if (rms < noiseGateRms) return null
        val zcr = computeZcr(pcm, len)
        if (zcr > 0.38) return null

        val norm = DoubleArray(len) { i ->
            val w = 0.54 - 0.46 * cos(2.0 * PI * i / max(1, len - 1))
            (pcm[i] / 32768.0) * w
        }

        val rawBands = DoubleArray(16)
        var totalPower = 0.0
        var weightedFreq = 0.0
        for (b in 0 until 16) {
            val p = max(1e-12, goertzelPower(norm, len, BAND_CENTERS_HZ[b]))
            rawBands[b] = max(0.0, log10(p + 1e-10) + 10.0)
            totalPower += p
            weightedFreq += p * BAND_CENTERS_HZ[b]
        }
        if (totalPower <= 1e-10) return null

        val bands = l2Normalize(rawBands)
        val centroidHz = weightedFreq / totalPower
        var cum = 0.0
        var rolloffHz = 4050.0
        for (b in 0 until 16) {
            cum += max(1e-12, goertzelPower(norm, len, BAND_CENTERS_HZ[b]))
            if (cum >= totalPower * 0.85) {
                rolloffHz = BAND_CENTERS_HZ[b]
                break
            }
        }

        return AcousticVoiceprint(
            bands = bands,
            pitchHz = estimatePitchHz(norm, len),
            centroidNorm = (centroidHz / 3500.0).coerceIn(0.0, 1.0),
            rolloffNorm = (rolloffHz / 4500.0).coerceIn(0.0, 1.0),
            zcr = (zcr * 2.5).coerceIn(0.0, 1.0),
            noiseFloorRms = noiseGateRms
        )
    }

    private fun averageVectors(list: List<AcousticVoiceprint>, gateRms: Double): AcousticVoiceprint {
        val bandSum = DoubleArray(16)
        val pitches = mutableListOf<Double>()
        var cSum = 0.0
        var rSum = 0.0
        var zSum = 0.0
        for (v in list) {
            for (i in 0 until 16) bandSum[i] += v.bands[i]
            if (v.pitchHz in 75.0..340.0) pitches.add(v.pitchHz)
            cSum += v.centroidNorm
            rSum += v.rolloffNorm
            zSum += v.zcr
        }
        pitches.sort()
        val medianPitch = if (pitches.isNotEmpty()) pitches[pitches.size / 2] else 0.0
        return AcousticVoiceprint(
            bands = l2Normalize(DoubleArray(16) { i -> bandSum[i] / list.size }),
            pitchHz = medianPitch,
            centroidNorm = cSum / list.size,
            rolloffNorm = rSum / list.size,
            zcr = zSum / list.size,
            noiseFloorRms = gateRms
        )
    }

    private fun scoreSimilarity(owner: AcousticVoiceprint, cand: AcousticVoiceprint): Int {
        var dot = 0.0
        var nA = 0.0
        var nB = 0.0
        for (i in 0 until 16) {
            dot += owner.bands[i] * cand.bands[i]
            nA += owner.bands[i] * owner.bands[i]
            nB += cand.bands[i] * cand.bands[i]
        }
        val denom = sqrt(nA) * sqrt(nB)
        val rawCos = if (denom < 1e-8) 0.0 else (dot / denom).coerceIn(0.0, 1.0)
        val formantScore = ((rawCos - 0.72) / 0.27).coerceIn(0.0, 1.0)

        val pitchScore = if (owner.pitchHz >= 75.0 && cand.pitchHz >= 75.0) {
            (1.0 - abs(owner.pitchHz - cand.pitchHz) / 70.0).coerceIn(0.0, 1.0)
        } else 0.55

        val cScore = (1.0 - abs(owner.centroidNorm - cand.centroidNorm) * 2.4).coerceIn(0.0, 1.0)
        val rScore = (1.0 - abs(owner.rolloffNorm - cand.rolloffNorm) * 2.2).coerceIn(0.0, 1.0)
        val zScore = (1.0 - abs(owner.zcr - cand.zcr) * 2.0).coerceIn(0.0, 1.0)

        val total = formantScore * 0.55 + pitchScore * 0.25 + cScore * 0.09 + rScore * 0.06 + zScore * 0.05
        return (total * 100.0).toInt().coerceIn(0, 100)
    }

    private fun l2Normalize(vec: DoubleArray): DoubleArray {
        var sumSq = 0.0
        for (v in vec) sumSq += v * v
        val norm = sqrt(sumSq)
        if (norm < 1e-8) return DoubleArray(vec.size)
        return DoubleArray(vec.size) { i -> vec[i] / norm }
    }
}
