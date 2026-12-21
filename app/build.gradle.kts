plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 43
        versionName = "0.43"
    }
}

dependencies {
    implementation(project(":core"))
}

