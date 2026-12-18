/*
 * Copyright 2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include <cstddef>
#include <string>

#include "CallsChecker.hpp"
#include "CompilerConstants.hpp"
#include "KAssert.h"
#include "KString.h"
#include "polyhash/PolyHash.h"

// The layout used by arrays.rs and strings.rs is part of the compiler ABI.
static_assert(sizeof(ArrayHeader) == 16 && offsetof(ArrayHeader, count_) == 8);
static_assert(offsetof(StringHeader, hashCode_) == 12 && offsetof(StringHeader, flags_) == 16 && offsetof(StringHeader, data_) == 18);
static_assert(StringHeader::HASHCODE_IS_ZERO == 1 && StringHeader::IGNORE_LAST_BYTE == 2 && StringHeader::ENCODING_OFFSET == 12);
static_assert(static_cast<uint8_t>(StringEncoding::kUTF16) == 0 && static_cast<uint8_t>(StringEncoding::kLatin1) == 1);
static_assert(OBJECT_TAG_PERMANENT == 1);

extern "C" bool Kotlin_Rust_latin1Strings() noexcept {
    return kotlin::compiler::latin1Strings();
}

extern "C" int32_t Kotlin_Rust_polyHash(const uint8_t* data, int32_t length, bool latin) noexcept {
    return latin ? polyHash(length, data) : polyHash(length, reinterpret_cast<const KChar*>(data));
}

extern "C" size_t Kotlin_Rust_encodeUtf8(KConstRef string, size_t start, size_t length, bool checked, char* destination);

template <KStringConversionMode mode>
std::string kotlin::to_string(KConstRef string, size_t start, size_t size) noexcept(mode != KStringConversionMode::CHECKED) {
    CallsCheckerIgnoreGuard ignoreCallChecks;
    RuntimeAssert(string->type_info() == theStringTypeInfo, "A Kotlin String expected");
    constexpr bool checked = mode == KStringConversionMode::CHECKED;
    auto length = Kotlin_Rust_encodeUtf8(string, start, size, checked, nullptr);
    std::string result(length, '\0');
    Kotlin_Rust_encodeUtf8(string, start, size, checked, result.data());
    return result;
}

template std::string kotlin::to_string<KStringConversionMode::CHECKED>(KConstRef, size_t, size_t);
template std::string kotlin::to_string<KStringConversionMode::UNCHECKED>(KConstRef, size_t, size_t) noexcept;
template std::string kotlin::to_string<KStringConversionMode::REPLACE_INVALID>(KConstRef, size_t, size_t) noexcept;
