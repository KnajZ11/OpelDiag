plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 44
        versionName = "0.44"
    }
}

dependencies {
    implementation(project(":core"))
}

