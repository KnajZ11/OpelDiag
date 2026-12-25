plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 45
        versionName = "0.45"
    }
}

dependencies {
    implementation(project(":core"))
}

