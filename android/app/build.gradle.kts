// 家用KTV app 模組建置腳本：單一 Activity + Compose 全 UI、Room 資料層。
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.hairay.ktv"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.hairay.ktv"
        minSdk = 29
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    lint {
        // 階段 A：不讓 lint 阻擋建置，正式化時再收緊
        abortOnError = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    // Compose：版本統一由 BOM 管理
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    // ⭐、拖曳把手等延伸圖示（版本由 BOM 管理）
    implementation(libs.androidx.compose.material.icons.extended)

    // Media3 ExoPlayer 播放引擎（階段 B：引擎實作；PlayerView 於階段 C 雙螢幕使用）
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    // 佇列拖曳排序（FR-05）：釘選 2.4.3，查證結論見 gradle/libs.versions.toml
    implementation(libs.reorderable)

    // Room（KSP 產生DAO 實作）
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
}
