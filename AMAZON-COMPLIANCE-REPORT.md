# Amazon Appstore Security & Advertising SDK Compliance Audit — VEYRA Browser (v1.0.4 / B5)

**Application ID:** `com.veyra.aurastudio`  
**Version:** `1.0.4` (`versionCode = 5`)  
**Audit Date:** 2026-12-30  
**Target Rejection Reason:** Amazon Appstore rejected v1.0.4 for containing potentially risky advertising network libraries.

---

## 1. Executive Summary & Confirmed Root Cause

Inspection of Gradle scripts, `gradle/libs.versions.toml`, cached POMs/AAR manifests (163 AARs and 750 POMs in `/opt/gradle/.gradle/caches/modules-2/files-2.1/`), `app/src/main/AndroidManifest.xml`, source files, and native code (`app/src/main/cpp/`) confirmed **one single active advertising SDK** in VEYRA Browser:

- **`com.google.android.gms:play-services-ads:25.6.0`** (Google Mobile Ads / AdMob)
  - Previously declared via `implementation(libs.play.services.ads)` in `app/build.gradle.kts`, which bundled AdMob and all of its transitive ad/tracking/measurement artifacts into **every** build.
  - Previously declared `com.google.android.gms.permission.AD_ID` and three `com.google.android.gms.ads.*` `<meta-data>` entries directly inside `app/src/main/AndroidManifest.xml` (using Google's official test App ID `ca-app-pub-3940256099942544~3347511713`).

### Isolation Strategy Implemented (No Product Flavors Added)

To keep Google Play (`debug` / `release`) and Amazon Appstore builds strictly separated **without** adding product flavors or modifying existing `debug`/`release` `signingConfigs`:

| Build Type | `DISTRIBUTION_STORE` | `ADS_ENABLED` | Source Set | Google Mobile Ads (`play-services-ads`) |
| --- | --- | --- | --- | --- |
| `debug` | `"play"` | `true` | `src/main` + `src/playAds` | Included via `"debugImplementation"` |
| `release` | `"play"` | `true` | `src/main` + `src/playAds` | Included via `"releaseImplementation"` |
| `amazonDebug` | `"amazon"` | `false` | `src/main` + `src/amazon` | **Completely excluded** + `configurations` exclude guard |
| `amazonRelease` | `"amazon"` | `false` | `src/main` + `src/amazon` | **Completely excluded** + `configurations` exclude guard |

All existing VEYRA features are preserved identically in Amazon builds: GeckoView browsing, Firebase Auth (Google Sign-In & Email/Password), Cloud Firestore, downloads, bookmarks, privacy settings, built-in ad blocker, and offline AI (`llama.cpp`).

---

## 2. Removed Libraries (Excluded from `amazonDebug` / `amazonRelease`)

Confirmed directly from `play-services-ads-25.6.0.pom`, `play-services-ads-api-25.6.0.pom`, and cached AAR manifests:

| Artifact | Version | Pulled By | Reason Excluded from Amazon |
| --- | --- | --- | --- |
| `com.google.android.gms:play-services-ads` | `25.6.0` | Direct (`app/build.gradle.kts`) | Primary Google Mobile Ads / AdMob SDK |
| `com.google.android.gms:play-services-ads-api` | `25.6.0` | Transitive of `play-services-ads` | Declares `AdActivity`, `MobileAdsInitProvider`, `AdService`, `OutOfContextTestingActivity`, `NotificationHandlerActivity`, `AD_ID`, `ACCESS_ADSERVICES_*`, and MRAID intents |
| `com.google.android.gms:play-services-ads-identifier` | `18.0.0` | Transitive of `play-services-ads` | Advertising ID client; injects `com.google.android.gms.permission.AD_ID` |
| `com.google.android.gms:play-services-appset` | `16.0.1` | Transitive of `play-services-ads` | App Set ID cross-app identifier (confirmed unused by any other cached POM) |
| `com.google.android.ump:user-messaging-platform` | `4.0.0` | Transitive of `play-services-ads-api` | Google ad consent / UMP SDK (`com.google.android.ads.consent`) |
| `com.google.android.gms:play-services-measurement-sdk-api` | `20.1.2` | Transitive of `play-services-ads-api` | Google Analytics / Measurement SDK API |
| `com.google.android.gms:play-services-measurement-base` | `20.1.2` | Transitive of `measurement-sdk-api` | Measurement base runtime |
| `com.google.android.play:hsdp` | `2.2.0` | Transitive of `play-services-ads-api` | Play SDK helper pulled exclusively by AdMob (confirmed unused by any other cached POM) |
| `androidx.privacysandbox.ads:ads-adservices` | `1.0.0-beta05` | Transitive of `play-services-ads` | Privacy Sandbox AdServices; injects `<uses-library android:name="android.ext.adservices" android:required="false" />` |
| `androidx.privacysandbox.ads:ads-adservices-java` | `1.0.0-beta05` | Transitive of `play-services-ads` | Java wrapper for Privacy Sandbox AdServices |

Defensive `exclude(...)` rules in `app/build.gradle.kts` (`configurations.configureEach` matching `name.contains("amazon", ignoreCase = true)`) also block `play-services-ads-lite`, `play-services-ads-base`, `play-services-measurement`, `play-services-measurement-api`, `play-services-measurement-impl`, `play-services-measurement-sdk`, and `firebase-analytics` if any future dependency attempts to introduce them.

---

## 3. Manifest Entries Removed / Blocked in Amazon Builds

Removed from shared `app/src/main/AndroidManifest.xml` (moved into `app/src/playAds/AndroidManifest.xml` for Google Play builds only) **and** guarded with `tools:node="remove"` in `app/src/amazon/AndroidManifest.xml`:

- **Permissions blocked:**
  - `com.google.android.gms.permission.AD_ID`
  - `android.permission.ACCESS_ADSERVICES_AD_ID`
  - `android.permission.ACCESS_ADSERVICES_ATTRIBUTION`
  - `android.permission.ACCESS_ADSERVICES_TOPICS`
  - `android.permission.ACCESS_ADSERVICES_CUSTOM_AUDIENCES`
- **Metadata blocked:**
  - `com.google.android.gms.ads.APPLICATION_ID`
  - `com.google.android.gms.ads.flag.OPTIMIZE_INITIALIZATION`
  - `com.google.android.gms.ads.flag.OPTIMIZE_AD_LOADING`
- **Components & library tags blocked:**
  - `com.google.android.gms.ads.MobileAdsInitProvider`
  - `com.google.android.gms.ads.AdActivity`
  - `com.google.android.gms.ads.AdService`
  - `com.google.android.gms.ads.OutOfContextTestingActivity`
  - `com.google.android.gms.ads.NotificationHandlerActivity`
  - `<uses-library android:name="android.ext.adservices" />`

> **Additional Finding (Play Builds):** `play-services-ads-api-25.6.0.aar`'s manifest also contains `<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" tools:node="remove" />` and MRAID `<queries>` intents (`INSERT` calendar event, `sms`, `tel:`). Because `play-services-ads-api` is excluded from Amazon builds, Amazon builds preserve `RECEIVE_BOOT_COMPLETED` cleanly and drop MRAID queries automatically.

---

## 4. Retained Libraries & Non-Ad Assets (Audited & Justified)

Cached POM and AAR manifest scans across the remaining dependencies showed **zero** ad SDKs, mediation adapters, `AD_ID`, or `ACCESS_ADSERVICES_*` permissions:

| Category | Libraries Retained | Justification |
| --- | --- | --- |
| Firebase & Auth | `firebase-bom:35.1.0`, `firebase-auth`, `firebase-firestore`, `androidx.credentials`, `credentials-play-services-auth`, `googleid`, `play-services-fido` | Required for user login, WebAuthn/Passkeys, and synced account features. (`firebase-analytics` appears only inside `firebase-bom-35.1.0.pom` `<dependencyManagement>` and is **not** resolved as a dependency.) |
| Location | `play-services-location:21.3.0` | Required for user-approved weather/geolocation in browser & Discover. |
| Browser Engine | `org.mozilla.geckoview:geckoview:153.0.20260810162159`, `androidx.browser:browser:1.8.0` | Core browser rendering engine and Custom Tabs support. |
| Storage & Security | `androidx.room:*`, `androidx.datastore:*`, `androidx.sqlite`, `net.zetetic:sqlcipher-android:4.13.0`, `androidx.biometric:1.1.0` | Local encrypted AI chat DB, bookmarks, downloads, preferences, and Ghost Lock biometrics. |
| Networking & UI | `okhttp:4.10.0`, `retrofit:2.12.0`, `jsoup:1.18.3`, `coil-compose:2.7.0`, Compose/Material 3, `work-runtime-ktx:2.10.0`, coroutines | Standard browser networking, HTML parsing, image loading, UI, and background download scheduling. |
| Native Code | `app/src/main/cpp/CMakeLists.txt`, `veyra_llama_jni.cpp` | Builds `libveyra_llama_jni.so` from pinned `ggml-org/llama.cpp` commit (`04eb4c446d22b63449d5dc41c038987d4d8cc3a6`) for local offline AI only. No `jniLibs/` directory or prebuilt ad `.so` binaries exist in `app/`. |
| Commented-out (Inactive) | `razorpay-checkout`, `firebase-ai`, `firebase-appcheck-*`, `accompanist-permissions`, `camera-*`, `navigation-compose`, `converter-moshi`, `logging-interceptor`, `moshi-kotlin` | Already commented out in `app/build.gradle.kts`; not included in any build. |
| Privacy Blocklist (False Positive Note) | `app/src/main/assets/adblock/veyra_blocklist.txt` & `extensions/veyra_adblock/` | Lists ad network domains (`applovin.com`, `vungle.com`, `inmobi.com`, `mopub.com`, `chartboost.com`, `adcolony.com`, etc.) **to block trackers/ads** — these are text rules, not SDKs. |
| Permissions Retained | `REQUEST_INSTALL_PACKAGES` | Independently required for user-initiated APK/APKS/XAPK installation via Android `PackageInstaller` from the browser's Downloads manager. |
| ProGuard Keep Rules | `app/proguard-rules.pro` lines 55–61 (`com.google.android.gms.ads.**`, `com.google.ads.**`) | Retained solely so Play release builds remain unchanged; inert in Amazon builds (`isMinifyEnabled = false` and `play-services-ads` excluded). |

---

## 5. Files Created, Moved, or Updated

### Created — Amazon Zero-Ad Source Set (`app/src/amazon/`)
- `app/src/amazon/AndroidManifest.xml` — Defense-in-depth `tools:node="remove"` guards for ad permissions, meta-data, activities, provider, service, and `android.ext.adservices`.
- `app/src/amazon/java/com/example/ads/AdMobConfig.kt` — `NATIVE_FEED_ADS_ENABLED = false`, `resolveNativeAdUnitId() = null`, zero AdMob IDs.
- `app/src/amazon/java/com/example/ads/VeyraAdMobManager.kt` — Pure no-op (`initializeAsync`, `awaitInitialized = false`), zero ad imports.
- `app/src/amazon/java/com/example/ads/DiscoverNativeAdController.kt` — Pure no-op controller + `NativeAdPayload` placeholder, zero ad imports.
- `app/src/amazon/java/com/example/ui/home/DiscoverNativeAdCard.kt` — Empty `@Composable` stubs, zero ad imports.

### Created / Moved — Google Play AdMob Source Set (`app/src/playAds/`)
- `app/src/playAds/AndroidManifest.xml` — `AD_ID` permission + AdMob meta-data.
- `app/src/playAds/res/values/ids.xml` — `tag_native_ad_holder` resource ID.
- `app/src/playAds/java/com/example/ads/AdMobConfig.kt` — AdMob configuration (`NATIVE_FEED_ADS_ENABLED = BuildConfig.ADS_ENABLED`).
- `app/src/playAds/java/com/example/ads/VeyraAdMobManager.kt` — Full `MobileAds` initializer.
- `app/src/playAds/java/com/example/ads/DiscoverNativeAdController.kt` — Full `AdLoader` / `NativeAd` controller (`typealias NativeAdPayload = NativeAd`).
- `app/src/playAds/java/com/example/ui/home/DiscoverNativeAdCard.kt` — Full `NativeAdView` composable card.

### Shared (`app/src/main/`) & Gradle
- `app/src/main/java/com/example/ads/DiscoverFeedEntry.kt` — Feed entry model & interleaving helper (zero AdMob references or IDs).
- Deleted duplicate files from `app/src/main/`: `AdMobConfig.kt`, `VeyraAdMobManager.kt`, `DiscoverNativeAdController.kt`, `DiscoverNativeAdCard.kt`, `res/values/ids.xml`.
- `app/src/main/AndroidManifest.xml` — Removed `AD_ID` permission and three AdMob `<meta-data>` entries.
- `app/build.gradle.kts` — Added `ADS_ENABLED` and `DISTRIBUTION_STORE` `BuildConfig` fields, `amazonRelease` / `amazonDebug` build types, `playAds` / `amazon` source sets, `configurations.configureEach` transitive exclusion guard for `amazon*`, and scoped `libs.play.services.ads` to `"debugImplementation"` and `"releaseImplementation"`.

---

## 6. Verification Results & Environment Limitations

### Static Source Verification (Passed in This Environment)
- `grep` over `app/src/main/` and `app/src/amazon/`:
  - **0** references to `com.google.android.gms.ads`, `com.google.ads`, `MobileAds`, `ADSERVICES`, `ca-app-pub-`, `play-services-ads`, `user-messaging-platform`, `firebase-analytics`, `play-services-measurement`, `AdLoader`, `NativeAdView`, `AdChoicesView`, or `MediaView` in Kotlin/Java source files.
  - Only `EXTRA_DOWNLOAD_ID` (unrelated download intent extra) matched `AD_ID` in `app/src/main/`.
  - Only intentional `tools:node="remove"` entries in `app/src/amazon/AndroidManifest.xml` matched ad tokens in `app/src/amazon/`.
- `find app -name '*.so' -o -name 'jniLibs'`: **0** prebuilt `.so` libraries or `jniLibs/` directories.
- Cached Maven audit of `/opt/gradle/.gradle/caches/modules-2/files-2.1/`: confirmed **0** non-AdMob POMs depend on `play-services-ads*`, `play-services-appset`, `hsdp`, `user-messaging-platform`, `play-services-measurement*`, `ads-adservices*`, or `firebase-analytics`.

### Build / Merged Manifest Verification (Blocked by Container Environment — Must Run in CI or Local SDK)
- Running `./gradlew` inside this cloud container fails before evaluation/linking because **Android NDK `28.2.13676358` is not installed** (`/opt/android/sdk/ndk/` does not exist).
- Therefore, **no `amazonRelease` APK/AAB, merged Amazon manifest, or Gradle `amazonReleaseRuntimeClasspath` graph has been compiled or verified inside this container yet.**

Run these exact commands on your local machine or GitHub Actions runner (with NDK `28.2.13676358` installed) before submitting to Amazon Appstore:

```bash
# 1. Verify zero ad/tracking/measurement dependencies in Amazon runtime classpath
./gradlew :app:dependencies --configuration amazonReleaseRuntimeClasspath | \
  grep -iE "play-services-ads|appset|hsdp|user-messaging-platform|measurement|firebase-analytics|adservices" || echo "CLEAN: No ad dependencies"

# 2. Verify Google Play release still includes AdMob cleanly
./gradlew :app:dependencies --configuration releaseRuntimeClasspath | \
  grep -iE "play-services-ads"

# 3. Generate & inspect the final merged Amazon manifest
./gradlew :app:processAmazonReleaseMainManifest
grep -iE "AD_ID|ADSERVICES|gms\.ads|MobileAds|AdActivity|AdService|adservices|ca-app-pub" \
  app/build/intermediates/merged_manifest/amazonRelease/processAmazonReleaseMainManifest/AndroidManifest.xml || echo "CLEAN: No ad manifest entries"

# 4. Build Amazon Release APK and AAB
./gradlew :app:assembleAmazonRelease :app:bundleAmazonRelease

# 5. Inspect APK contents for bundled native libraries or unexpected ad artifacts
unzip -l app/build/outputs/apk/amazonRelease/app-amazonRelease.apk | grep -iE "\.so$|ads|admob"
```
