package com.friday.jarvis2.ai

import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.friday.jarvis2.service.JarvisNotificationService

object DeviceActionExecutor {

    fun openApp(context: Context, appName: String): Result<String> {
        return try {
            val pm = context.packageManager
            val query = appName.trim().lowercase()
            val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolvedApps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launchIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launchIntent, 0)
            }

            val match = resolvedApps.firstOrNull { info ->
                val label = info.loadLabel(pm).toString().lowercase()
                label == query || label.contains(query) || info.activityInfo.packageName.lowercase().contains(query)
            }

            if (match != null) {
                val pkg = match.activityInfo.packageName
                val intent = pm.getLaunchIntentForPackage(pkg)
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    return Result.success("Opened ${match.loadLabel(pm)} successfully.")
                }
            }
            Result.failure(IllegalStateException("App '$appName' not found on this device."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun changeSetting(context: Context, setting: String, value: String): Result<String> {
        return try {
            val normalizedSetting = setting.trim().lowercase()
            val normalizedValue = value.trim().lowercase()
            val turnOn = normalizedValue in listOf("on", "true", "enable", "enabled", "1", "chalu")

            when (normalizedSetting) {
                "flashlight", "torch" -> {
                    val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                    val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                        cameraManager.getCameraCharacteristics(id)
                            .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                    } ?: return Result.failure(IllegalStateException("Flashlight hardware unavailable."))
                    cameraManager.setTorchMode(cameraId, turnOn)
                    Result.success("Flashlight turned ${if (turnOn) "ON" else "OFF"}.")
                }

                "wifi" -> {
                    val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Intent(Settings.Panel.ACTION_WIFI)
                    } else {
                        Intent(Settings.ACTION_WIFI_SETTINGS)
                    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(panelIntent)
                    Result.success("Opened Wi-Fi control panel (Android 10+ requires user toggle confirmation).")
                }

                "bluetooth" -> {
                    val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                    val adapter = btManager?.adapter
                    if (adapter == null) {
                        return Result.failure(IllegalStateException("Bluetooth adapter not found."))
                    }
                    val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    Result.success("Opened Bluetooth settings panel.")
                }

                "brightness" -> {
                    if (!Settings.System.canWrite(context)) {
                        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                        return Result.failure(IllegalStateException("WRITE_SETTINGS permission needed for brightness."))
                    }
                    val pct = normalizedValue.filter { it.isDigit() }.toIntOrNull()?.coerceIn(5, 100) ?: 60
                    val level = (pct / 100f * 255f).toInt().coerceIn(10, 255)
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, level)
                    Result.success("Brightness set to $pct%.")
                }

                "volume" -> {
                    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val pct = normalizedValue.filter { it.isDigit() }.toIntOrNull()?.coerceIn(0, 100) ?: 70
                    val target = (pct / 100f * maxVol).toInt().coerceIn(0, maxVol)
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
                    Result.success("Media volume set to $pct%.")
                }

                "dnd", "do not disturb" -> {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    if (!nm.isNotificationPolicyAccessGranted) {
                        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                        return Result.failure(IllegalStateException("Grant Do Not Disturb access to toggle DND."))
                    }
                    val filter = if (turnOn) {
                        NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    } else {
                        NotificationManager.INTERRUPTION_FILTER_ALL
                    }
                    nm.setInterruptionFilter(filter)
                    Result.success("Do Not Disturb turned ${if (turnOn) "ON" else "OFF"}.")
                }

                "alarm" -> {
                    val parts = value.filter { it.isDigit() || it == ':' }.split(":")
                    val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
                    val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
                    val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                        putExtra(AlarmClock.EXTRA_HOUR, hour)
                        putExtra(AlarmClock.EXTRA_MINUTES, minute)
                        putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis 2.0 Alarm")
                        putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    Result.success("Alarm scheduled for ${String.format("%02d:%02d", hour, minute)}.")
                }

                else -> Result.failure(IllegalArgumentException("Unsupported setting: $setting"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun replyToWhatsApp(sender: String, message: String): Result<String> {
        return try {
            val sent = JarvisNotificationService.sendWhatsAppReply(sender, message)
            if (sent) {
                Result.success("Replied to $sender on WhatsApp.")
            } else {
                Result.failure(
                    IllegalStateException("No active replyable WhatsApp notification found for '$sender'.")
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun sendEmail(context: Context, to: String, subject: String, body: String): Result<String> {
        return try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:")
                putExtra(Intent.EXTRA_EMAIL, arrayOf(to.trim()))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success("Opened email composer for $to (user confirmation required to hit send).")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun makeCall(context: Context, target: String): Result<String> {
        return try {
            val cleaned = target.trim()
            if (cleaned.isEmpty()) {
                return Result.failure(IllegalArgumentException("Contact name or phone number is required."))
            }
            var dialNumber = cleaned.filter { it.isDigit() || it == '+' }
            var displayLabel = cleaned
            if (dialNumber.length < 3) {
                val hasContacts = ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.READ_CONTACTS
                ) == PackageManager.PERMISSION_GRANTED
                if (hasContacts) {
                    val cursor = context.contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        arrayOf(
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER
                        ),
                        "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                        arrayOf("%$cleaned%"),
                        null
                    )
                    cursor?.use {
                        if (it.moveToFirst()) {
                            displayLabel = it.getString(0) ?: cleaned
                            dialNumber = it.getString(1).orEmpty().filter { ch -> ch.isDigit() || ch == '+' }
                        }
                    }
                }
            }
            if (dialNumber.length < 3) {
                return Result.failure(IllegalStateException("Could not find phone number for '$cleaned'."))
            }
            val canDirectCall = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.CALL_PHONE
            ) == PackageManager.PERMISSION_GRANTED
            val action = if (canDirectCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
            val callIntent = Intent(action, Uri.parse("tel:$dialNumber")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(callIntent)
            Result.success(
                if (canDirectCall) "Calling $displayLabel ($dialNumber) now, sir."
                else "Opened dialer for $displayLabel ($dialNumber)."
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
