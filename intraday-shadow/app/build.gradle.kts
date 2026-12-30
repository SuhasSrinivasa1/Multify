plugins { id("com.android.application") }
android {
    namespace = "com.multify.intraday"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.multify.intraday.control"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "2.2.0-control"
        resValue("string", "app_name", "Multify Control")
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
}
dependencies {
    implementation("com.google.android.material:material:1.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
