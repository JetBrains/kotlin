plugins {
    kotlin("multiplatform")
}

kotlin {

    wasmWasi {
        wasmtime {}
    }
}
