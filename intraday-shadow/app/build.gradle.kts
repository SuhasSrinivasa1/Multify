plugins { id("com.android.application") }
android {
    namespace = "com.multify.intraday"
    compileSdk = 35
    defaultConfig {
        val preview = providers.gradleProperty("previewInstall").orNull == "true"
        applicationId = if (preview) "com.multify.intraday.shadow.preview" else "com.multify.intraday.shadow"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "2.1.0-shadow"
        resValue("string", "app_name", if (preview) "Multify Shadow 2.1" else "Multify Intraday")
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
