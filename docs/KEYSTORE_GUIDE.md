# Release Signing Key Guide (Phase 11)

CashVision does **not** include a fake or committed release key. You must create your own private signing key **once** and keep it safe forever.

> **Warning:** If you lose this keystore file or password, you cannot ship updates over an already-installed CashVision app without uninstalling it (which wipes saved wallet data).

## 1. Create your private keystore (outside the Git repo!)
Open PowerShell and run:

```powershell
$keytool = "$env:USERPROFILE\AndroidToolchain\jdk-17.0.17+10\bin\keytool.exe"
New-Item -ItemType Directory -Force "C:\Users\$env:USERNAME\CashVisionKeys" | Out-Null
& $keytool -genkeypair -v `
  -keystore "C:\Users\$env:USERNAME\CashVisionKeys\cashvision-release.jks" `
  -alias cashvision `
  -keyalg RSA -keysize 2048 -validity 10000
```

Choose a strong password and save it in a password manager.

## 2. Back it up safely
Copy `cashvision-release.jks` (and keep the password separately) in **at least two safe places** (for example, an encrypted USB drive and personal private backup). **Never** upload it to GitHub or email it publicly.

## 3. Create `keystore.properties` (already git-ignored!)
Copy `keystore.properties.example` to `c:\projects\cashvision\keystore.properties` and fill in your real values:

```properties
storeFile=C:\\Users\\YOUR_NAME\\CashVisionKeys\\cashvision-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=cashvision
keyPassword=YOUR_KEY_PASSWORD
```

## 4. Build the signed release APK
Only after you have copied real `cashvision.tflite` + `labels.txt` into `app/src/main/assets/` and your recorded audio clips into `app/src/main/res/raw/`:

```powershell
$env:JAVA_HOME = "$env:USERPROFILE\AndroidToolchain\jdk-17.0.17+10"
$env:ANDROID_HOME = "$env:USERPROFILE\AndroidToolchain\sdk"
.\gradlew.bat assembleRelease testDebugUnitTest --no-daemon
```

The signed APK is saved at:
`app\build\outputs\apk\release\app-release.apk`

## 5. Verify on a second Android phone
1. Copy `app-release.apk` to a **second** Android phone (Android 8.0 or newer).
2. Install it (allow "Install unknown apps" for that file manager once).
3. Put the second phone in **Flight mode** and test counting, wallet restart, payment check, TalkBack, and torch.
