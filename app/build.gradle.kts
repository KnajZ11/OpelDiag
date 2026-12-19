plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 28
        versionName = "0.28"
    }
}

dependencies {
    implementation(project(":core"))
}

