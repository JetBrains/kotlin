plugins {
    kotlin("multiplatform")
}

kotlin {

    wasmWasi {
        wasmtime {}
    }

    wasmJs {
        nodejs {}
    }
}
