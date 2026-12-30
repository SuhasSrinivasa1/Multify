plugins { id("com.android.application") }
android {
    namespace = "com.multify.intraday"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.multify.intraday.simple24"
        minSdk = 26
        targetSdk = 35
        versionCode = 7
        versionName = "2.4.0-simple"
        resValue("string", "app_name", "Multify Simple 2.4")
    }
    buildTypes {
        getByName("release") {
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    }
}
dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.crypto.tink:tink-android:1.15.0")
    implementation("com.google.protobuf:protobuf-javalite:3.25.5")
    implementation("com.google.android.material:material:1.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
