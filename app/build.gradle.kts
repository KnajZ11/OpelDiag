plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 24
        versionName = "0.24"
    }
}

dependencies {
    implementation(project(":core"))
}

