plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

layout.buildDirectory.set(layout.projectDirectory.dir("build/ohos"))

kotlin {
    ohosArm64()
    sourceSets {
        val commonMain = getByName("commonMain")
        commonMain.dependencies {
            api(project(":sae-core"))
            api(project(":sae-source"))
            implementation(project(":sae-source-navidrome"))
            implementation(project(":sae-metadata-taglib"))
            implementation(libs.star.music.protocol.ohos)
            implementation(libs.star.ui.compose.ohos)
            api(project(":core:common"))
            api(project(":core:platform"))
            api(project(":core:data"))
            api(project(":core:resources"))
            api(project(":core:ui"))
            api(project(":feature:playlist:impl"))
            api(project(":feature:browse:impl"))
            api(project(":feature:search:impl"))
            api(project(":feature:media-library:impl"))
            api(project(":core:navigation"))
            api(project(":core:model"))
            api(project(":core:domain"))
            implementation(libs.storm.core.ohos)
            api(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.animation)
            api(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor3)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.io)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.client.auth)
            implementation(libs.ktor.client.logging)
            implementation(libs.ktor.serialization.kotlinx.json)
            implementation(libs.ktor.sse)
            implementation(libs.ktor.client.curl.ohos)
            api(libs.cpf.navigation3.runtime)
            implementation(libs.cpf.navigation3.ui)
            implementation(libs.cpf.lifecycle.viewmodel.navigation3)
            implementation(libs.cpf.lifecycle.viewmodel.compose)
            api(libs.cpf.koin.core)
        }
        val ohosMain = create("ohosMain") {
            dependsOn(commonMain)
            dependencies {
                implementation(project(":sae-source-ohos"))
                implementation(project(":sae-decoder-ffmpeg"))
                implementation(project(":sae-playback"))
                implementation(project(":sae-effects"))
                implementation(project(":sae-sink-ohos"))
                api(libs.compose.multiplatform.export)
                implementation(libs.storm.driver.ohos)
                implementation(libs.androidx.sqlite.bundled)
            }
        }
        getByName("ohosArm64Main").dependsOn(ohosMain)
    }
}
