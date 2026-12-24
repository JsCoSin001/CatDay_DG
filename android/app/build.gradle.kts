plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val endpoint = providers.gradleProperty("CATDAY_SERVER_URL").orElse("").get().trim().trimEnd('/')
require(endpoint.isEmpty() || (endpoint.startsWith("https://") && !endpoint.contains('"') && !endpoint.contains('\\'))) { "CATDAY_SERVER_URL must use HTTPS" }
// Thử in khi chưa có máy iMin: app coi như có đầu in và lưu ảnh tem vào thư mục của app (xem MayInThu).
val mayInThu = providers.gradleProperty("CATDAY_MAY_IN_THU").orElse("false").get().toBoolean()
android {
    namespace = "vn.catday.dg"
    compileSdk = 35
    defaultConfig {
        applicationId = "vn.catday.dg"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-alpha"
        buildConfigField("String", "SERVER_URL", "\"$endpoint\"")
        buildConfigField("boolean", "MAY_IN_THU", "$mayInThu")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildTypes { release { isMinifyEnabled = false } }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.zxing:core:3.5.3") // tạo mã QR trên tem
    implementation("com.github.iminsoftware:IminPrinterLibrary:V2.0.0.18") // máy in iMin
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
