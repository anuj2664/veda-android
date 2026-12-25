package com.friday.jarvis2.ai

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

enum class CallAudioRoute { SPEAKERPHONE, BLUETOOTH_SCO, EARPIECE }

object AudioBridgeHelper {

    fun routeCallAudio(context: Context, preferred: CallAudioRoute = CallAudioRoute.SPEAKERPHONE): String {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.mode = AudioManager.MODE_IN_COMMUNICATION

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val desiredTypes = when (preferred) {
                    CallAudioRoute.BLUETOOTH_SCO -> listOf(
                        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                        AudioDeviceInfo.TYPE_BLE_HEADSET
                    )
                    CallAudioRoute.EARPIECE -> listOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
                    CallAudioRoute.SPEAKERPHONE -> listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
                }

                val target = am.availableCommunicationDevices.firstOrNull { device ->
                    device.type in desiredTypes
                }
                if (target != null && am.setCommunicationDevice(target)) {
                    return "Audio routed via ${target.productName} (${preferred.name})"
                }
            }

            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = (preferred == CallAudioRoute.SPEAKERPHONE)
            if (preferred == CallAudioRoute.BLUETOOTH_SCO) {
                @Suppress("DEPRECATION")
                am.startBluetoothSco()
                @Suppress("DEPRECATION")
                am.isBluetoothScoOn = true
            }
            "Fallback audio route active: ${preferred.name}"
        } catch (e: Exception) {
            "Audio routing failed: ${e.localizedMessage}"
        }
    }

    fun release(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
                @Suppress("DEPRECATION")
                am.stopBluetoothSco()
            }
            am.mode = AudioManager.MODE_NORMAL
        } catch (_: Exception) {
        }
    }
}
