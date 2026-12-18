/*
 * Copyright 2010-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "Logging.hpp"

#include <array>
#include <cinttypes>
#include <map>
#include <optional>
#include <string>

#include "CallsChecker.hpp"
#include "Format.h"
#include "KAssert.h"
#include "Porting.h"

using namespace kotlin;

namespace {

class StderrLogger : public logging::internal::Logger {
public:
    void Log(logging::Level level, std_support::span<const logging::Tag> tags, std::string_view message) const noexcept override {
        konan::consoleErrorUtf8(message.data(), message.size());
    }
};

#ifdef KONAN_RUST_RUNTIME
// C++ owns va_list and its ABI-specific formatting. Rust supplies the same
// tag names, timestamp origin and line framing to both runtime languages.
static_assert(static_cast<int>(logging::Tag::kGC) == 2 && static_cast<int>(logging::Tag::kPause) == 5 &&
              static_cast<int>(logging::Tag::kGCScheduler) == 10 && static_cast<int>(logging::Tag::kEnumSize) == 12);
static_assert(static_cast<int>(logging::Level::kWarning) == 2 && static_cast<int>(logging::Level::kInfo) == 3 &&
              static_cast<int>(logging::Level::kDebug) == 4);

extern "C" void Kotlin_RustLog_init() noexcept;
extern "C" void Kotlin_RustLog_message(
        logging::Level level, const logging::Tag* tags, size_t count, const char* message, size_t size) noexcept;
extern "C" size_t Kotlin_RustLog_prefix(
        char* buffer, size_t capacity, logging::Level level, const logging::Tag* tags, size_t count, int threadId, int64_t nanos) noexcept;
#else
std_support::span<char> FormatLevel(std_support::span<char> buffer, logging::Level level) noexcept {
    return FormatToSpan(buffer, "[%s]", logging::internal::name(level));
}

std_support::span<char> FormatTags(std_support::span<char> buffer, std_support::span<const logging::Tag> tags) noexcept {
    // `tags` cannot be empty.
    auto firstTag = tags.front();
    buffer = FormatToSpan(buffer, "[%s", logging::internal::name(firstTag));
    for (auto tag : tags.subspan(1)) {
        buffer = FormatToSpan(buffer, ",%s", logging::internal::name(tag));
    }
    return FormatToSpan(buffer, "]");
}

std_support::span<char> FormatTimestamp(std_support::span<char> buffer, kotlin::nanoseconds timestamp) noexcept {
    auto s = static_cast<double>(timestamp.count().value) / 1'000'000'000;
    return FormatToSpan(buffer, "[%.3fs]", s);
}

std_support::span<char> FormatThread(std_support::span<char> buffer, int threadId) noexcept {
    return FormatToSpan(buffer, "[tid#%d]", threadId);
}

struct DefaultLogContext {
    StderrLogger logger;
    kotlin::steady_clock::time_point initialTimestamp = kotlin::steady_clock::now();
};
#endif

} // namespace

std::unique_ptr<logging::internal::Logger> logging::internal::CreateStderrLogger() noexcept {
    return std::make_unique<StderrLogger>();
}

std_support::span<char> logging::internal::FormatLogEntry(
        std_support::span<char> buffer,
        logging::Level level,
        std_support::span<const logging::Tag> tags,
        int threadId,
        kotlin::nanoseconds timestamp,
        const char* format,
        std::va_list args) noexcept {
#ifdef KONAN_RUST_RUNTIME
    if (buffer.size() < 2) {
        if (!buffer.empty()) buffer.front() = '\0';
        return buffer;
    }
    auto prefix = Kotlin_RustLog_prefix(
            buffer.data(), buffer.size() - 2, level, tags.data(), tags.size(), threadId, timestamp.count().value);
    auto subbuffer = buffer.subspan(prefix, buffer.size() - 1 - prefix);
#else
    auto subbuffer = buffer.subspan(0, buffer.size() - 1);
    subbuffer = FormatLevel(subbuffer, level);
    subbuffer = FormatTags(subbuffer, tags);
    subbuffer = FormatThread(subbuffer, threadId);
    subbuffer = FormatTimestamp(subbuffer, timestamp);
    subbuffer = FormatToSpan(subbuffer, " ");
#endif
    subbuffer = VFormatToSpan(subbuffer, format, args);
    buffer = buffer.subspan(subbuffer.data() - buffer.data());
    buffer = FormatToSpan(buffer, "\n");
    return buffer;
}

void logging::internal::Log(
        const Logger& logger,
        Level level,
        std_support::span<const logging::Tag> tags,
        int threadId,
        kotlin::nanoseconds timestamp,
        const char* format,
        std::va_list args) noexcept {
    RuntimeAssert(enabled(level, tags, compiler::runtimeLogs()), "Caller must ensure that the logging requested is enabled");
    // TODO: This might be suboptimal.
    std::array<char, 1024> logEntry;
    auto rest = FormatLogEntry(logEntry, level, tags, threadId, timestamp, format, args);
    logger.Log(level, tags, std::string_view(logEntry.data(), rest.data() - logEntry.data()));
}

void logging::OnRuntimeInit() noexcept {
#ifdef KONAN_RUST_RUNTIME
    Kotlin_RustLog_init();
#else
    if (internal::enabled(Level::kInfo, {Tag::kLogging})) {
        std::array<char, 1024> buf;
        std_support::span<char> span = buf;
        bool printedFirstTag = false;
        for (size_t tagOrd = 0; tagOrd < static_cast<std::size_t>(Tag::kEnumSize); ++tagOrd) {
            auto tag = static_cast<Tag>(tagOrd);
            auto maxLevel = internal::maxLevel(tag, compiler::runtimeLogs());
            if (maxLevel > Level::kNone) {
                if (printedFirstTag) {
                    span = FormatToSpan(span, ", ");
                }
                printedFirstTag = true;
                span = FormatToSpan(span, "%s = %s", internal::name(tag), internal::name(maxLevel));
            }
        }
        RuntimeAssert(printedFirstTag, "At least logging=info must be enabled and printed");
        Log(Level::kInfo, {logging::Tag::kLogging}, "Logging enabled for: %s", buf.data());
    }
#endif
}

void logging::Log(Level level, std::initializer_list<logging::Tag> tags, const char* format, ...) noexcept {
    std::va_list args;
    va_start(args, format);
    VLog(level, tags, format, args);
    va_end(args);
}

void logging::VLog(Level level, std::initializer_list<logging::Tag> tags, const char* format, std::va_list args) noexcept {
    CallsCheckerIgnoreGuard guard;
    RuntimeAssert(tags.size() > 0, "Cannot Log without tags");
    std_support::span<const logging::Tag> tagsSpan(std::data(tags), std::size(tags));
#ifdef KONAN_RUST_RUNTIME
    RuntimeAssert(internal::enabled(level, tagsSpan, compiler::runtimeLogs()), "Caller must ensure that the logging requested is enabled");
    std::array<char, 1024> message;
    auto rest = VFormatToSpan(message, format, args);
    Kotlin_RustLog_message(level, tagsSpan.data(), tagsSpan.size(), message.data(), message.size() - rest.size());
#else
    [[clang::no_destroy]] static DefaultLogContext ctx;
    auto threadId = konan::currentThreadId();
    auto timestamp = kotlin::steady_clock::now();
    internal::Log(ctx.logger, level, tagsSpan, threadId, timestamp - ctx.initialTimestamp, format, args);
#endif
}
