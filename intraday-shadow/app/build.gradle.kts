plugins { id("com.android.application") }
android {
    namespace = "com.multify.intraday"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.multify.intraday.release"
        minSdk = 26
        targetSdk = 35
        versionCode = 19
        versionName = "3.8.1"
        resValue("string", "app_name", "Multify 3.8.1")
    }
    signingConfigs {
        if (System.getenv("MULTIFY_STORE") != null) {
            create("personal") {
                storeFile = file(System.getenv("MULTIFY_STORE"))
                storePassword = System.getenv("MULTIFY_SIGN")
                keyAlias = "multify"
                keyPassword = System.getenv("MULTIFY_SIGN")
            }
        }
    }
    buildTypes {
        getByName("release") {
            isDebuggable = false
            signingConfig = signingConfigs.findByName("personal")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        it.systemProperty("robolectric.dependency.repo.url", System.getenv("TEST_MAVEN_MIRROR") ?: "https://repo.maven.apache.org/maven2")
    }
}
dependencies {
    implementation("androidx.work:work-runtime:2.10.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.crypto.tink:tink-android:1.15.0")
    implementation("com.google.protobuf:protobuf-javalite:3.25.5")
    implementation("com.google.android.material:material:1.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
