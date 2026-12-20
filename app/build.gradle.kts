plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 37
        versionName = "0.37"
    }
}

dependencies {
    implementation(project(":core"))
}

