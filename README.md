# BloodLink: Blood Donor & Emergency Request Platform

Android app (Kotlin + Jetpack Compose) for the S.Y.B.Sc. (CS) field project.

## Features
- Three roles: Admin, Hospital, Donor, with secure sign-in (salted SHA-256 passwords)
- Admin verifies donors and hospitals, sees statistics and donors by blood group
- Hospitals post requests (blood group, units, urgency Critical/Urgent/Normal) and track them: Open, Accepted, Fulfilled, Cancelled
- Donors see matching requests in their city, toggle availability and accept with one tap
- Automatic 90-day gap between donations
- In-app alerts for new requests, acceptances and status changes
- Data is stored on the phone (works offline)

Admin login: `admin@blood.app` / `admin123`

## Get the APK
1. Push this project to a GitHub repository (branch `main`).
2. Open the **Actions** tab. The "Build APK" workflow runs automatically (about 5 minutes).
3. Open the finished run and download **BloodLink-apk** under Artifacts.
4. Unzip it on your phone and install `app-debug.apk` (allow "Install unknown apps").

## Project files
```
.github/workflows/build.yml          builds the APK on GitHub
settings.gradle.kts
build.gradle.kts
gradle.properties
app/build.gradle.kts
app/src/main/AndroidManifest.xml
app/src/main/res/drawable/ic_launcher.xml
app/src/main/java/com/blooddonor/app/MainActivity.kt
```
