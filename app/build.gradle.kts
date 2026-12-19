plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 23
        versionName = "0.23"
    }
}

dependencies {
    implementation(project(":core"))
}

