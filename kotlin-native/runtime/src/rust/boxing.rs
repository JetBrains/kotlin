/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

//! Primitive box caches are constant arrays emitted by the Kotlin compiler.
use crate::{memory::UpdateReturnRef, KRef};

#[repr(C)]
struct Boxed<T> {
    header: KRef,
    value: T,
}

macro_rules! cache {
    ($ty:ty, $contains:ident, $get:ident, $from:ident, $to:ident, $cache:ident) => {
        extern "C" {
            static $from: $ty;
            static $to: $ty;
            static $cache: [Boxed<$ty>; 0];
        }

        #[no_mangle]
        unsafe extern "C" fn $contains(value: $ty) -> bool {
            value >= $from && value <= $to
        }

        // The compiler checks the range first. Widen before subtracting,
        // since a byte cache may have all 256 entries.
        #[no_mangle]
        unsafe extern "C" fn $get(value: $ty, slot: *mut KRef) -> KRef {
            let index = (value as usize).wrapping_sub($from as usize);
            let obj = (&raw const $cache).cast::<Boxed<$ty>>().wrapping_add(index);
            let obj = obj.cast_mut().cast::<u8>();
            UpdateReturnRef(slot, obj);
            obj
        }
    };
}

cache!(
    bool,
    inBooleanBoxCache,
    getCachedBooleanBox,
    BOOLEAN_RANGE_FROM,
    BOOLEAN_RANGE_TO,
    BOOLEAN_CACHE
);
cache!(
    i8,
    inByteBoxCache,
    getCachedByteBox,
    BYTE_RANGE_FROM,
    BYTE_RANGE_TO,
    BYTE_CACHE
);
cache!(
    u16,
    inCharBoxCache,
    getCachedCharBox,
    CHAR_RANGE_FROM,
    CHAR_RANGE_TO,
    CHAR_CACHE
);
cache!(
    i16,
    inShortBoxCache,
    getCachedShortBox,
    SHORT_RANGE_FROM,
    SHORT_RANGE_TO,
    SHORT_CACHE
);
cache!(
    i32,
    inIntBoxCache,
    getCachedIntBox,
    INT_RANGE_FROM,
    INT_RANGE_TO,
    INT_CACHE
);
cache!(
    i64,
    inLongBoxCache,
    getCachedLongBox,
    LONG_RANGE_FROM,
    LONG_RANGE_TO,
    LONG_CACHE
);
