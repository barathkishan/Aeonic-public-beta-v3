plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Google sign-in: put your Firebase project's google-services.json in this folder (see Settings → Google account in the app).
// Read here directly, so no Google build plugin or Firebase code is added to the app.
val firebase: Triple<String, String, String> = file("google-services.json").takeIf { it.exists() }?.let { f ->
    @Suppress("UNCHECKED_CAST")
    val j = groovy.json.JsonSlurper().parse(f) as Map<String, Any?>
    val project = (j["project_info"] as Map<String, Any?>)["project_id"] as String
    val clients = j["client"] as List<Map<String, Any?>>
    val mine = clients.firstOrNull { ((it["client_info"] as Map<*, *>)["android_client_info"] as Map<*, *>)["package_name"] == "local.sprout.budget" } ?: clients.first()
    val key = ((mine["api_key"] as List<Map<*, *>>).first())["current_key"] as String
    val oauth = clients.flatMap { c ->
        (c["oauth_client"] as? List<Map<*, *>>).orEmpty() +
            ((((c["services"] as? Map<*, *>)?.get("appinvite_service") as? Map<*, *>)?.get("other_platform_oauth_client") as? List<Map<*, *>>).orEmpty())
    }
    val web = oauth.firstOrNull { (it["client_type"] as? Number)?.toInt() == 3 }?.get("client_id") as? String ?: ""
    Triple(key, project, web)
} ?: Triple("", "", "")

android {
    namespace = "local.sprout.budget"
    compileSdk = 35
    defaultConfig {
        applicationId = "local.sprout.budget"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
        buildConfigField("String", "FIREBASE_API_KEY", "\"${firebase.first}\"")
        buildConfigField("String", "FIREBASE_PROJECT", "\"${firebase.second}\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT", "\"${firebase.third}\"")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Fine for installing the APK directly. Google Play needs your own signing key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-text-google-fonts")
    implementation("dev.chrisbanes.haze:haze:1.5.4")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}

// The parity check hands its files over this way (see ParityTest).
tasks.withType<Test> { System.getenv("SPROUT_PARITY")?.let { environment("SPROUT_PARITY", it) } }
