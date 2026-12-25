plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 46
        versionName = "0.46"
    }
}

dependencies {
    implementation(project(":core"))
}

