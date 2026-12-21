plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 39
        versionName = "0.39"
    }
}

dependencies {
    implementation(project(":core"))
}

