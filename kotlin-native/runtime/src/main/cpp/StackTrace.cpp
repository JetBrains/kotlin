/*
 * Copyright 2010-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "StackTrace.hpp"

#include <cstdarg>
#include <cstring>

#include "Format.h"
#include "Porting.h"
#include "SourceInfo.h"
#include "Types.h"
#include "porting/StackFrame.hpp"
#include "porting/Symbols.hpp"
#include "utf8.h"

using namespace kotlin;

namespace {

THREAD_LOCAL_VARIABLE bool disallowSourceInfo = false;

int getSourceInfo(void* symbol, SourceInfo *result, int result_len) {
    return disallowSourceInfo ? 0 : compiler::getSourceInfo(symbol, result, result_len);
}

__attribute__((format(printf, 5, 6)))
std_support::span<char> snprintf_with_addr(std_support::span<char> buffer, size_t frame, const void* addr, bool is_inline, const char *format, ...) {
    const char* image = porting::ImageName(addr);
    if (!image) image = "???";
    char symbol[512] = "0x0";
    ptrdiff_t symbol_offset = reinterpret_cast<ptrdiff_t>(addr);
    porting::LookupSymbol(addr, symbol, sizeof(symbol), symbol_offset);

    buffer = FormatToSpan(buffer, "%-4zd%-35s %-18p %s + %td ", frame, image, addr, symbol, symbol_offset);
    if (is_inline) {
        buffer = FormatToSpan(buffer, "[inlined] ");
    }
    std::va_list args;
    va_start(args, format);
    buffer = VFormatToSpan(buffer, format, args);
    va_end(args);
    return buffer;
}

void formatSourceInfo(std_support::span<char> buffer, size_t frame, void* address, bool isInline, const SourceInfo& sourceInfo) {
    const char* fileName = sourceInfo.getFileName().c_str();
    if (sourceInfo.lineNumber == -1) {
        snprintf_with_addr(buffer, frame, address, isInline, "(%s:<unknown>)", fileName);
    } else if (sourceInfo.column == -1) {
        snprintf_with_addr(buffer, frame, address, isInline, "(%s:%d)", fileName, sourceInfo.lineNumber);
    } else {
        snprintf_with_addr(buffer, frame, address, isInline, "(%s:%d:%d)", fileName, sourceInfo.lineNumber, sourceInfo.column);
    }
}

}

std::vector<std::string> kotlin::GetStackTraceStrings(std_support::span<void* const> stackTrace) noexcept {
    std::vector<std::string> strings;
    strings.reserve(stackTrace.size());

    // outside the loop to avoid calling constructors and destructors each time
    SourceInfo framesInfoBuffer[10];

    bool errorReported = false;

    for (void* address : stackTrace) {
        if (!address || reinterpret_cast<uintptr_t>(address) == 1) continue;

        bool isSomethingPrinted = false;
        bool isSomethingHidden = false;
        char line[1024];
        std_support::span<char> lineBuffer(line);

        address = porting::SourceInfoAddress(address);
        int framesCount = getSourceInfo(address, framesInfoBuffer, std::size(framesInfoBuffer));
        if (framesCount >= 0) {
            int framesToPrint = std::min<int>(framesCount, std::size(framesInfoBuffer));
            for (int i = 0; i < framesToPrint; ++i) {
                const SourceInfo& sourceInfo = framesInfoBuffer[i];
                if (sourceInfo.nodebug) {
                    isSomethingHidden = true;
                    continue;
                }
                if (sourceInfo.getFileName().empty()) {
                    continue;
                }
                isSomethingPrinted = true;

                bool isLast = (i == framesToPrint - 1);
                if (isLast && framesCount != framesToPrint) {
                    snprintf_with_addr(lineBuffer, strings.size(), address, false, "[some inlined frames skipped]");
                    strings.emplace_back(line);
                }

                formatSourceInfo(lineBuffer, strings.size(), address, !isLast, sourceInfo);
                strings.emplace_back(line);
            }
        }

        if (!isSomethingPrinted && !isSomethingHidden) {
            bool errorOccurred = framesCount == -1;
            auto message = "";
            if (errorOccurred && !errorReported) {
                message = "<NOTE: unable to find file names and line numbers, "
                          "see https://youtrack.jetbrains.com/issue/KT-85559>";
                errorReported = true;
            }
            snprintf_with_addr(lineBuffer, strings.size(), address, false, "%s", message);
            strings.emplace_back(line);
        }
    }

    return strings;
}

void kotlin::DisallowSourceInfo() {
    disallowSourceInfo = true;
}

NO_INLINE void kotlin::PrintStackTraceStderr() {
    // NOTE: This might be called from both runnable and native states (including in uninitialized runtime)
    // TODO: This is intended for runtime use. Try to avoid memory allocations and signal unsafe functions.

    // Skip this function.
    constexpr int kSkipFrames = 1;
    StackTrace trace = StackTrace<>::current(kSkipFrames);
    auto stackTraceStrings = GetStackTraceStrings(trace.data());
    for (auto& frame : stackTraceStrings) {
        konan::consoleErrorUtf8(frame.c_str(), frame.size());
        konan::consoleErrorf("\n");
    }
}
