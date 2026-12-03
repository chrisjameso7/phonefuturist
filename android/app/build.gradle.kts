// PhoneFuturist Labs: a Trusted Web Activity that opens https://phonefuturist.com/app
// full screen in Chrome. Version and signing come from CI (see .github/workflows/android.yml).
plugins {
    id("com.android.application")
}

val launchHost = "phonefuturist.com"
val launchUrl = "https://$launchHost/app"

android {
    namespace = "com.phonefuturist.labs"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.phonefuturist.labs"
        minSdk = 23
        targetSdk = 36
        versionCode = (System.getenv("ANDROID_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("ANDROID_VERSION_NAME") ?: "1.0.0"
        manifestPlaceholders["hostName"] = launchHost
        manifestPlaceholders["launchUrl"] = launchUrl
    }

    signingConfigs {
        create("release") {
            val keystore = System.getenv("ANDROID_KEYSTORE_PATH")
            if (keystore != null) {
                storeFile = file(keystore)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (System.getenv("ANDROID_KEYSTORE_PATH") != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

dependencies {
    implementation("com.google.androidbrowserhelper:androidbrowserhelper:2.5.0")
}
