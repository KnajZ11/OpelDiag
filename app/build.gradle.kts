plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 38
        versionName = "0.38"
    }
}

dependencies {
    implementation(project(":core"))
}

