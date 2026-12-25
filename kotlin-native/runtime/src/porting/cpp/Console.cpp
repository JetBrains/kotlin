/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/Console.hpp"

#include <cstdio>
#include <unistd.h>
#if KONAN_WINDOWS
#include <windows.h>
#include <vector>
#include "Porting.h"
#elif KONAN_ANDROID
#include <android/log.h>
#endif

#include "CompilerConstants.hpp"

void kotlin::porting::InitConsole() noexcept {
#if KONAN_WINDOWS
    ::SetConsoleCP(CP_UTF8);
    ::SetConsoleOutputCP(CP_UTF8);
#endif
}

bool kotlin::porting::ConsoleAddsNewline() noexcept {
#if KONAN_ANDROID
    return compiler::printToAndroidLogcat();
#else
    return false;
#endif
}

void kotlin::porting::WriteConsoleUtf8(const char* bytes, uint32_t size, bool error) noexcept {
#if KONAN_ANDROID
    if (compiler::printToAndroidLogcat()) {
        __android_log_print(error ? ANDROID_LOG_ERROR : ANDROID_LOG_INFO, "Konan_main", "%.*s", static_cast<int>(size), bytes);
        return;
    }
#endif
    ::write(error ? STDERR_FILENO : STDOUT_FILENO, bytes, size);
}

void kotlin::porting::FlushConsole() noexcept {
    ::fflush(stdout);
    ::fflush(stderr);
}

int kotlin::porting::ReadConsoleByte() noexcept {
    int result = ::fgetc(stdin);
    if (result != EOF) return result;
    return ::ferror(stdin) ? -2 : -1;
}

namespace {

#if KONAN_WINDOWS
int getLastErrorMessage(char* message, uint32_t size) {
    auto errCode = ::GetLastError();
    if (errCode) {
        auto flags = FORMAT_MESSAGE_FROM_SYSTEM;
        auto errMsgBufSize = size / 4;
        std::vector<wchar_t> errMsgBuffer(errMsgBufSize);
        ::FormatMessageW(flags, NULL, errCode, 0, errMsgBuffer.data(), errMsgBufSize, NULL);
        ::WideCharToMultiByte(CP_UTF8, 0, errMsgBuffer.data(), -1, message, size, NULL, NULL);
    }
    return errCode;
}
#endif

} // namespace

int32_t kotlin::porting::ReadConsoleUtf8(void* utf8, uint32_t capacity) noexcept {
#if KONAN_WINDOWS
    int32_t length = 0;
    void* stdInHandle = ::GetStdHandle(STD_INPUT_HANDLE);
    if (::GetFileType(stdInHandle) == FILE_TYPE_CHAR) {
        unsigned long bufferRead;
        // In UTF-16 there are surrogate pairs that a 2 * 16-bit long (4 bytes).
        auto bufferLength = capacity / 4;
        std::vector<wchar_t> buffer(bufferLength);
        if (::ReadConsoleW(stdInHandle, buffer.data(), bufferLength, &bufferRead, NULL)) {
            length = ::WideCharToMultiByte(CP_UTF8, 0, buffer.data(), bufferRead, (char*)utf8, capacity, NULL, NULL);
            if (!length && kotlin::compiler::shouldContainDebugInfo()) {
                char msg[512];
                auto errCode = getLastErrorMessage(msg, sizeof(msg));
                konan::consoleErrorf("UTF-16 to UTF-8 conversion error %d: %s", errCode, msg);
            }
        } else if (kotlin::compiler::shouldContainDebugInfo()) {
            char msg[512];
            auto errCode = getLastErrorMessage(msg, sizeof(msg));
            konan::consoleErrorf("Console read failure: %d %s", errCode, msg);
        }
    } else {
        length = ::read(STDIN_FILENO, utf8, capacity);
    }
#else
    auto length = ::read(STDIN_FILENO, utf8, capacity);
#endif
    return length;
}
