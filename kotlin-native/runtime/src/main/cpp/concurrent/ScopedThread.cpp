/*
 * Copyright 2010-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "ScopedThread.hpp"

#include <cstring>
#if KONAN_MSVC
#include <windows.h>
#include <memory>
#include <new>
#else
#include <pthread.h>
#endif
#include <type_traits>

#include "Logging.hpp"

using namespace kotlin;

void internal::setCurrentThreadName(std::string_view name) noexcept {
#if KONAN_MSVC
    using SetThreadDescriptionFn = HRESULT(WINAPI*)(HANDLE, PCWSTR);
    static const auto setThreadDescription = []() -> SetThreadDescriptionFn {
        HMODULE kernel32 = GetModuleHandleW(L"kernel32.dll");
        return kernel32 ? reinterpret_cast<SetThreadDescriptionFn>(GetProcAddress(kernel32, "SetThreadDescription")) : nullptr;
    }();
    if (setThreadDescription == nullptr) return;
    if (name.empty()) {
        if (FAILED(setThreadDescription(GetCurrentThread(), L""))) {
            RuntimeLogWarning({logging::Tag::kRT}, "Failed to set thread name");
        }
        return;
    }
    const int length = MultiByteToWideChar(CP_UTF8, 0, name.data(), static_cast<int>(name.size()), nullptr, 0);
    if (length <= 0) return;
    wchar_t stackBuffer[256];
    std::unique_ptr<wchar_t[]> heapBuffer;
    wchar_t* wideName = stackBuffer;
    if (static_cast<size_t>(length) >= std::size(stackBuffer)) {
        heapBuffer.reset(new (std::nothrow) wchar_t[static_cast<size_t>(length) + 1]);
        if (!heapBuffer) return;
        wideName = heapBuffer.get();
    }
    MultiByteToWideChar(CP_UTF8, 0, name.data(), static_cast<int>(name.size()), wideName, length);
    wideName[length] = L'\0';
    if (FAILED(setThreadDescription(GetCurrentThread(), wideName))) {
        RuntimeLogWarning({logging::Tag::kRT}, "Failed to set thread name");
    }
#elif KONAN_MACOSX || KONAN_IOS || KONAN_WATCHOS || KONAN_TVOS
    static_assert(std::is_invocable_r_v<void, decltype(pthread_setname_np), const char*>, "Invalid pthread_setname_np signature");
    pthread_setname_np(name.data());
#else
    static_assert(std::is_invocable_r_v<int, decltype(pthread_setname_np), pthread_t, const char*>, "Invalid pthread_setname_np signature");
    // TODO: On Linux the maximum thread name is 16 characters. Handle automatically?
    int result = pthread_setname_np(pthread_self(), name.data());
    if (result != 0) {
        RuntimeLogWarning({logging::Tag::kRT}, "Failed to set thread name: %s", std::strerror(result));
    }
#endif
}
