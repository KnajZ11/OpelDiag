plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 30
        versionName = "0.30"
    }
}

dependencies {
    implementation(project(":core"))
}

