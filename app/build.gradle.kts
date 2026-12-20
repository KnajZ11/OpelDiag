plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 35
        versionName = "0.35"
    }
}

dependencies {
    implementation(project(":core"))
}

