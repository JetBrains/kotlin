/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! The same monitors run as bounded regression tests and libFuzzer targets.
//! They accept arbitrary bytes. Only the monitor constructs runtime pointers.

#[cfg(not(fuzzing))]
fn generated(check: fn(&[u8]), limit: usize) {
    // SplitMix64. Restart at each seed so a failing trace is independent
    // of the other test cases and of the order in which the tests ran.
    for seed in 0..256_u64 {
        let mut state = seed;
        let mut next = || {
            state = state.wrapping_add(0x9e3779b97f4a7c15);
            let mut x = state;
            x = (x ^ (x >> 30)).wrapping_mul(0xbf58476d1ce4e5b9);
            x = (x ^ (x >> 27)).wrapping_mul(0x94d049bb133111eb);
            x ^ (x >> 31)
        };
        let len = match seed {
            0..=4 => seed as usize,
            5..=8 => limit,
            _ => next() as usize % (limit + 1),
        };
        let mut input = std::vec![0; len];
        for byte in &mut input {
            *byte = next() as u8;
        }
        // Repeated instructions and short alphabets exercise collisions,
        // aliases and long common prefixes more often than uniform noise.
        match seed % 4 {
            0 => input.fill(next() as u8),
            1 => input.iter_mut().for_each(|x| *x &= 7),
            _ => {}
        }
        if let Err(failure) = std::panic::catch_unwind(|| check(&input)) {
            std::eprintln!("seed {seed}, input {input:02x?}");
            std::panic::resume_unwind(failure);
        }
    }
}

#[test]
fn heap() {
    generated(crate::heap::properties::check, 96);
}

#[test]
fn gc() {
    generated(crate::gc::properties::check, 256);
}

#[test]
fn strings() {
    generated(crate::strings::properties::check, 4096);
}

// libFuzzer owns a readable buffer for the duration of this call. No
// references escape. Build with panic=abort so a violation saves a crash.
#[cfg(fuzzing)]
#[no_mangle]
unsafe extern "C" fn LLVMFuzzerTestOneInput(data: *const u8, size: usize) -> i32 {
    let input = if size == 0 {
        &[]
    } else {
        core::slice::from_raw_parts(data, size.min(4096))
    };
    match core::env!("KONAN_FUZZ_TARGET") {
        "heap" => crate::heap::properties::check(input),
        "gc" => crate::gc::properties::check(input),
        "strings" => crate::strings::properties::check(input),
        _ => unreachable!(),
    }
    0
}
