plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 34
        versionName = "0.34"
    }
}

dependencies {
    implementation(project(":core"))
}

