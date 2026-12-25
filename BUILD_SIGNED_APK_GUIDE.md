# Jarvis 2.0 — Build Signed APK Guide

Created by Friday | Powered by Google Cloud

## 1. Prerequisites
- Android Studio Ladybug (2024.2+) or newer
- JDK 17 (bundled inside Android Studio)
- Android SDK Platform 35 (Android 15) installed via SDK Manager

## 2. Open Project
1. Extract `Jarvis-2.0-Android-Project.zip` to a local folder (no spaces in the path).
2. Open Android Studio -> **Open** -> select the extracted `Jarvis2` folder.
3. Wait for Gradle Sync to download all dependencies automatically.

## 3. Generate a Debug APK (Quick Test)
1. Click **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
2. Output path: `app/build/outputs/apk/debug/app-debug.apk`.

## 4. Build a Signed Release APK
1. Click **Build > Generate Signed Bundle / APK...**
2. Select **APK** and click **Next**.
3. Click **Create new...** under Key store path:
   - Choose a safe file path like `jarvis-release.jks`.
   - Enter a strong Key store password and Key alias (`jarvis2`).
   - Fill out at least Name / Organization and click **OK**.
4. Click **Next**, choose **release** build variant, and click **Create**.
5. Output path: `app/build/outputs/apk/release/app-release.apk`.

## 5. First Launch on Android 10–15
1. Install the APK on your Android phone (allow "Install unknown apps").
2. Open **Jarvis 2.0** -> enter your Google Gemini API Key -> tap **Verify & Save Key**.
3. In the **All Permissions Wizard**, grant all 8 permissions (including Accessibility Service, Notification Listener, Overlay, and Battery Optimization Exemption).
4. Optional: Set Jarvis 2.0 as your default **Caller ID & Spam App** in Android Settings for `CallScreeningService` priority.
