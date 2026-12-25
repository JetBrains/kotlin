/*
 * Copyright 2010-2017 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

#include "Porting.h"

#include <cstdio>

#include "porting/Clock.hpp"
#include "porting/Console.hpp"
#include "porting/ThreadExit.hpp"
#include "porting/ThreadId.hpp"

using namespace kotlin;

void konan::consoleInit() {
    porting::InitConsole();
}

void konan::consoleWriteUtf8(const char* utf8, uint32_t sizeBytes) {
    porting::WriteConsoleUtf8(utf8, sizeBytes, false);
}

void konan::consoleErrorUtf8(const char* utf8, uint32_t sizeBytes) {
    porting::WriteConsoleUtf8(utf8, sizeBytes, true);
}

int32_t konan::consoleReadUtf8(void* utf8, uint32_t maxSizeBytes) {
    if (maxSizeBytes == 0) return -1;
    auto length = porting::ReadConsoleUtf8(utf8, maxSizeBytes - 1);
    if (length <= 0 || static_cast<uint32_t>(length) >= maxSizeBytes) return -1;
    auto* bytes = static_cast<char*>(utf8);
    while (length > 0 && (bytes[length - 1] == '\r' || bytes[length - 1] == '\n')) {
        --length;
    }
    bytes[length] = 0;
    return length;
}

namespace {

NO_EXTERNAL_CALLS_CHECK void printFormatted(bool error, const char* format, va_list args) {
    char buffer[1024];
    int length = std::vsnprintf(buffer, sizeof(buffer), format, args);
    if (length < 0) return;
    if (static_cast<size_t>(length) >= sizeof(buffer)) length = sizeof(buffer) - 1;
    porting::WriteConsoleUtf8(buffer, length, error);
}

} // namespace

NO_EXTERNAL_CALLS_CHECK void konan::consolePrintf(const char* format, ...) {
    va_list args;
    va_start(args, format);
    printFormatted(false, format, args);
    va_end(args);
}

NO_EXTERNAL_CALLS_CHECK void konan::consoleErrorf(const char* format, ...) {
    va_list args;
    va_start(args, format);
    printFormatted(true, format, args);
    va_end(args);
}

void konan::consoleFlush() {
    porting::FlushConsole();
}

NO_EXTERNAL_CALLS_CHECK bool konan::isOnThreadExitNotSetOrAlreadyStarted() {
    return porting::IsThreadExitKeyCleared();
}

void konan::onThreadExit(void (*destructor)(void*), void* destructorParameter) {
    porting::OnThreadExit(destructor, destructorParameter);
}

NO_EXTERNAL_CALLS_CHECK uintptr_t konan::currentThreadId() {
    return porting::CurrentThreadId();
}

uint64_t konan::getTimeMillis() {
    return porting::MonotonicTimeNanos() / 1'000'000;
}

uint64_t konan::getTimeMicros() {
    return porting::MonotonicTimeNanos() / 1'000;
}

uint64_t konan::getTimeNanos() {
    return porting::MonotonicTimeNanos();
}

uint64_t konan::getSystemTimeNanos() {
    return porting::SystemTimeNanos();
}

bool konan::isLittleEndian() {
    return __BYTE_ORDER__ == __ORDER_LITTLE_ENDIAN__;
}
