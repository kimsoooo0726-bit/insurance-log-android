plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

// 고정 서명 키: KEYSTORE_PATH / KEYSTORE_PASS / KEY_ALIAS 환경변수가 모두 있고
// 키스토어 파일이 실제로 존재할 때만 고정 PKCS12 키로 서명한다.
// 하나라도 없으면 기존 기본 디버그 서명으로 폴백하므로 시크릿 등록 전에도 빌드는 깨지지 않는다.
val fixedStorePath: String? = System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val fixedStorePass: String? = System.getenv("KEYSTORE_PASS")?.takeIf { it.isNotBlank() }
val fixedKeyAlias: String? = System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() }
val hasFixedKeystore: Boolean =
    fixedStorePath != null && fixedStorePass != null && fixedKeyAlias != null &&
        java.io.File(fixedStorePath!!).isFile

android {
    namespace = "app.insurancelog"
    compileSdk = 35
    defaultConfig { applicationId = "app.insurancelog"; minSdk = 29; targetSdk = 35; versionCode = 5; versionName = "1.4" }
    signingConfigs {
        if (hasFixedKeystore) {
            create("fixed") {
                storeFile = java.io.File(fixedStorePath!!)
                storePassword = fixedStorePass
                keyAlias = fixedKeyAlias
                keyPassword = fixedStorePass
                storeType = "pkcs12"
            }
        }
    }
    buildTypes {
        getByName("debug") {
            if (hasFixedKeystore) {
                signingConfig = signingConfigs.getByName("fixed")
            }
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
