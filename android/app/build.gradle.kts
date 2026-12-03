plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.dongseo.smartrecycle"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dongseo.smartrecycle"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        // 에뮬레이터에서 PC(localhost)의 FastAPI 서버 = 10.0.2.2
        // 실기기 테스트 시 PC의 내부 IP(예: http://192.168.0.10:8000/)로 변경
        buildConfigField("String", "BASE_URL", "\"http://10.0.2.2:18080/\"")
        // true: 서버 없이 가짜 응답으로 UI만 테스트
        buildConfigField("boolean", "USE_MOCK_SERVER", "false")
        // 하이브리드 분기 기준. 실험(exp3) 결과로 0.85 → 0.95 상향 (서버 main.py의 CONF_THRESHOLD와 같게)
        buildConfigField("float", "CONF_THRESHOLD", "0.95f")
        // TTA: 사진을 좌우 반전해 한 번 더 판독하고 두 확률을 평균 (추론 시간 약 2배, 수 ms 수준)
        // eval_hybrid.py --tta 로 정확도가 오르는 것을 확인한 경우에만 true
        buildConfigField("boolean", "USE_TTA", "true")
        // 모델의 오염 판별 출력 사용 여부. 오염(clean/dirty) 라벨 사진으로 학습한 경우에만 true
        // (false면 오염 여부는 서버의 LLM이 판단)
        buildConfigField("boolean", "USE_CONTAM_HEAD", "false")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        // .onnx 모델 파일을 압축하지 않음
        noCompress += "onnx"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // 온디바이스 추론 (MobileNetV3 → ONNX)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")

    // 서버 통신
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
}
