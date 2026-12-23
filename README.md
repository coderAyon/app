# ShieldGuard — Dual-Role Parental Control & Digital Wellbeing App

> **Live Website, Direct APK Download & 6-Step Setup Guide:** https://coderayon.github.io/app/  
> **Direct APK Download (Latest Release):** https://github.com/coderAyon/app/releases/download/latest/ShieldGuard-latest.apk

A production-grade **Dual-Role Android Parental Control & Digital Wellbeing** application built in **Kotlin** with **Jetpack Compose (Material 3)**, **MVVM + Clean Architecture**, **Room Database**, and **Firebase (Free Spark Plan)**.

## Architecture & Packages

```text
app/src/main/java/com/example/app/
├── GuardianApplication.kt
├── MainActivity.kt
├── di/
│   └── AppContainer.kt
├── domain/model/
│   ├── AppRole.kt
│   ├── ChildDevicePolicy.kt
│   ├── PermissionCheckItem.kt
│   ├── PinHasher.kt
│   ├── PairingPayloadParser.kt
│   └── SocialAppCatalog.kt
├── data/local/
│   ├── AppPreferences.kt
│   ├── GuardianDatabase.kt
│   ├── PolicyEntity.kt / PolicyDao.kt
│   ├── DailyUsageEntity.kt / DailyUsageDao.kt
│   ├── AppNetworkUsageEntity.kt / AppNetworkUsageDao.kt
│   └── PendingSyncEventEntity.kt / PendingSyncEventDao.kt
├── data/remote/
│   ├── FirebaseRepository.kt
│   ├── FirebasePresenceManager.kt
│   ├── UsageStatsCollector.kt
│   └── NetworkUsageCollector.kt
├── service/
│   ├── admin/
│   │   ├── GuardianDeviceAdminReceiver.kt
│   │   └── BootReceiver.kt
│   ├── accessibility/
│   │   ├── GuardianAccessibilityService.kt
│   │   ├── ReelsDetector.kt
│   │   └── AntiTamperDetector.kt
│   ├── vpn/
│   │   └── SmartControlVpnService.kt
│   └── monitor/
│       ├── GuardianForegroundService.kt
│       ├── OverlayLockManager.kt
│       └── PolicyEnforcementCoordinator.kt
└── ui/
    ├── theme/ (Color.kt, Type.kt, Theme.kt)
    ├── components/ (CircularGauge.kt, QrCodeView.kt, StatusBadges.kt, Formatters.kt)
    ├── onboarding/RoleSelectionScreen.kt
    ├── parent/ (ParentViewModel, ParentAuthScreen, ParentDashboardScreen, OverviewTab, SocialControlTab, NetworkMonitorTab, PairChildSheet)
    └── child/ (ChildViewModel, ChildPairingScreen, QrScannerDialog, ChildSetupWizardScreen, ChildProtectedScreen)
```

## Firebase Spark Plan Setup (100% Free Tier)

A sample `app/google-services.example.json` is included in the repository (the real `app/google-services.json` is excluded via `.gitignore` for security). Before building and running live cloud sync between two phones:

1. Create a free Firebase Spark Plan project in [Firebase Console](https://console.firebase.google.com/).
2. Register an Android app with package name **`com.example.app`** and download your real **`google-services.json`**, placing it at `app/google-services.json` (matching the structure in `app/google-services.example.json`).
3. Enable **Authentication** sign-in providers:
   - **Email/Password** (for Parent accounts)
   - **Anonymous** (for Child device sessions)
4. Create **Cloud Firestore** database and apply the rules from `firebase/firestore.rules`.
5. Create **Firebase Realtime Database** and apply the rules from `firebase/database.rules.json` (used for instant `/status/{childDeviceId}` `onDisconnect()` presence detection).
