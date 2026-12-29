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

#include <cstdint>
#ifdef KONAN_ANDROID
#include <android/log.h>
#endif
#include <cstdio>
#include <cstdlib>
#include <stdarg.h>
#include <stdint.h>
#include <string.h>
#if KONAN_MSVC
#include <io.h>
#else
#include <pthread.h>
#include <unistd.h>
#endif
#if KONAN_WINDOWS
#include <windows.h>
#endif

#include <atomic>
#include <chrono>
#include <vector>

#include "CallsChecker.hpp"
#include "Common.h"
#include "CompilerConstants.hpp"
#include "Porting.h"
#include "KAssert.h"

using namespace kotlin;

namespace konan {

// Console operations.
void consoleInit() {
#if KONAN_WINDOWS
  // Note that this code enforces UTF-8 console output, so we may want to rethink
  // how we perform console IO, if it turns out, that UTF-16 is better output format.
  ::SetConsoleCP(CP_UTF8);
  ::SetConsoleOutputCP(CP_UTF8);
  // FIXME: should set original CP back during the deinit of the program.
  //  Otherwise, this codepage remains in the console.
#endif
}

void consoleWriteUtf8(const char* utf8, uint32_t sizeBytes) {
#ifdef KONAN_ANDROID
  if (kotlin::compiler::printToAndroidLogcat()) {
    // TODO: use sizeBytes!
    __android_log_print(ANDROID_LOG_INFO, "Konan_main", "%s", utf8);
  } else {
    ::write(STDOUT_FILENO, utf8, sizeBytes);
  }
#elif KONAN_MSVC
  ::_write(::_fileno(stdout), utf8, sizeBytes);
#else
  ::write(STDOUT_FILENO, utf8, sizeBytes);
#endif
}

void consoleErrorUtf8(const char* utf8, uint32_t sizeBytes) {
#ifdef KONAN_ANDROID
  if (kotlin::compiler::printToAndroidLogcat()) {
    // TODO: use sizeBytes!
    __android_log_print(ANDROID_LOG_ERROR, "Konan_main", "%s", utf8);
  } else {
    ::write(STDERR_FILENO, utf8, sizeBytes);
  }
#elif KONAN_MSVC
  ::_write(::_fileno(stderr), utf8, sizeBytes);
#else
  ::write(STDERR_FILENO, utf8, sizeBytes);
#endif
}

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

int32_t consoleReadUtf8(void* utf8, uint32_t maxSizeBytes) {
#if KONAN_WINDOWS
  auto length = 0;
  void *stdInHandle = ::GetStdHandle(STD_INPUT_HANDLE);
  if (::GetFileType(stdInHandle) == FILE_TYPE_CHAR) {
    unsigned long bufferRead;
    // In UTF-16 there are surrogate pairs that a 2 * 16-bit long (4 bytes).
    auto bufferLength = maxSizeBytes / 4 - 1;
    std::vector<wchar_t> buffer(bufferLength);
    if (::ReadConsoleW(stdInHandle, buffer.data(), bufferLength, &bufferRead, NULL)) {
      length = ::WideCharToMultiByte(CP_UTF8, 0, buffer.data(), bufferRead, (char*) utf8,
                                     maxSizeBytes - 1, NULL, NULL);
      if (!length && kotlin::compiler::shouldContainDebugInfo()) {
        char msg[512];
        auto errCode = getLastErrorMessage(msg, sizeof(msg));
        consoleErrorf("UTF-16 to UTF-8 conversion error %d: %s", errCode, msg);
      }
      ((char*) utf8)[length] = 0;
    } else if (kotlin::compiler::shouldContainDebugInfo()) {
      char msg[512];
      auto errCode = getLastErrorMessage(msg, sizeof(msg));
      consoleErrorf("Console read failure: %d %s", errCode, msg);
    }
  } else {
#if KONAN_MSVC
    length = ::_read(::_fileno(stdin), utf8, maxSizeBytes - 1);
#else
    length = ::read(STDIN_FILENO, utf8, maxSizeBytes - 1);
#endif
  }
#else
  auto length = ::read(STDIN_FILENO, utf8, maxSizeBytes - 1);
#endif
  if (length <= 0) return -1;
  char* start = reinterpret_cast<char*>(utf8);
  start[length] = 0;
  char* current = start + length - 1;
  bool isTrimming = true;
  while (current >= start && isTrimming) {
    switch (*current) {
      case '\n':
      case '\r':
        *current = 0;
        length--;
        break;
      default:
        isTrimming = false;
    }
    current--;
  }
  return length;
}

NO_EXTERNAL_CALLS_CHECK void consolePrintf(const char* format, ...) {
  char buffer[1024];
  va_list args;
  va_start(args, format);
  int rv = std::vsnprintf(buffer, sizeof(buffer), format, args);
  if (rv < 0) return; // TODO: this may be too much exotic, but should i try to print itoa(error) and terminate?
  if (static_cast<size_t>(rv) >= sizeof(buffer)) rv = sizeof(buffer) - 1;  // TODO: Consider realloc or report truncating.
  va_end(args);
  consoleWriteUtf8(buffer, rv);
}

// TODO: Avoid code duplication.
NO_EXTERNAL_CALLS_CHECK void consoleErrorf(const char* format, ...) {
  char buffer[1024];
  va_list args;
  va_start(args, format);
  int rv = std::vsnprintf(buffer, sizeof(buffer), format, args);
  if (rv < 0) return; // TODO: this may be too much exotic, but should i try to print itoa(error) and terminate?
  if (static_cast<size_t>(rv) >= sizeof(buffer)) rv = sizeof(buffer) - 1;  // TODO: Consider realloc or report truncating.
  va_end(args);
  consoleErrorUtf8(buffer, rv);
}

void consoleFlush() {
  ::fflush(stdout);
  ::fflush(stderr);
}

#if KONAN_MSVC
static void NTAPI onThreadExitCallback(void* value);
static INIT_ONCE terminationKeyOnceControl = INIT_ONCE_STATIC_INIT;
static std::atomic<DWORD> terminationKey = FLS_OUT_OF_INDEXES;

static BOOL CALLBACK onThreadExitInit(PINIT_ONCE, PVOID, PVOID*) {
  DWORD key = FlsAlloc(onThreadExitCallback);
  RuntimeCheck(key != FLS_OUT_OF_INDEXES, "Cannot allocate the thread exit key");
  terminationKey.store(key, std::memory_order_release);
  return TRUE;
}
#else
pthread_key_t terminationKey;
pthread_once_t terminationKeyOnceControl = PTHREAD_ONCE_INIT;
#endif

typedef void (*destructor_t)(void*);

struct DestructorRecord {
  struct DestructorRecord* next;
  destructor_t destructor;
  void* destructorParameter;
};

#if KONAN_MSVC
static void NTAPI onThreadExitCallback(void* value) {
  constexpr int kMaxIterations = 4;
  const DWORD key = terminationKey.load(std::memory_order_acquire);
  DestructorRecord* record = reinterpret_cast<DestructorRecord*>(value);
  for (int iteration = 0; record != nullptr && iteration < kMaxIterations; ++iteration) {
    FlsSetValue(key, nullptr);
    while (record != nullptr) {
      record->destructor(record->destructorParameter);
      auto next = record->next;
      std::free(record);
      record = next;
    }
    record = static_cast<DestructorRecord*>(FlsGetValue(key));
  }
}
#else
static void onThreadExitCallback(void* value) {
  pthread_setspecific(terminationKey, nullptr);
  DestructorRecord* record = reinterpret_cast<DestructorRecord*>(value);
  while (record != nullptr) {
    record->destructor(record->destructorParameter);
    auto next = record->next;
    std::free(record);
    record = next;
  }
}
#endif

NO_EXTERNAL_CALLS_CHECK bool isOnThreadExitNotSetOrAlreadyStarted() {
#if KONAN_MSVC
    const DWORD key = terminationKey.load(std::memory_order_acquire);
    return key != FLS_OUT_OF_INDEXES && FlsGetValue(key) == nullptr;
#else
    return terminationKey != 0 && pthread_getspecific(terminationKey) == nullptr;
#endif
}

#if !KONAN_MSVC
#if KONAN_LINUX
static pthread_key_t dummyKey;
#endif
static void onThreadExitInit() {
#if KONAN_LINUX
  // Due to glibc bug we have to create first key as dummy, to avoid
  // conflicts with potentially uninitialized dlfcn error key.
  // https://code.woboq.org/userspace/glibc/dlfcn/dlerror.c.html#237
  // As one may see, glibc checks value of the key even if it was not inited (and == 0),
  // and so data associated with our legit key (== 0 as being the first one) is used.
  // Other libc are not affected, as usually == 0 pthread key is impossible.
  pthread_key_create(&dummyKey, nullptr);
#endif
  pthread_key_create(&terminationKey, onThreadExitCallback);
}
#endif

void onThreadExit(void (*destructor)(void*), void* destructorParameter) {
#if KONAN_MSVC
  RuntimeCheck(InitOnceExecuteOnce(&terminationKeyOnceControl, onThreadExitInit, nullptr, nullptr),
               "Cannot initialize the thread exit key");
  const DWORD key = terminationKey.load(std::memory_order_acquire);
#else
  // We cannot use pthread_cleanup_push() as it is lexical scope bound.
  pthread_once(&terminationKeyOnceControl, onThreadExitInit);
#endif
  DestructorRecord* destructorRecord = (DestructorRecord*)std::calloc(1, sizeof(DestructorRecord));
  destructorRecord->destructor = destructor;
  destructorRecord->destructorParameter = destructorParameter;
#if KONAN_MSVC
  destructorRecord->next = static_cast<DestructorRecord*>(FlsGetValue(key));
  RuntimeCheck(FlsSetValue(key, destructorRecord), "Cannot register the thread exit callback");
#else
  destructorRecord->next =
      reinterpret_cast<DestructorRecord*>(pthread_getspecific(terminationKey));
  pthread_setspecific(terminationKey, destructorRecord);
#endif
}

#if KONAN_LINUX
#include <unistd.h>
#include <sys/types.h>
#include <sys/syscall.h>

/**
 * We can't use gettid from glibc 2.30 because it is too new for us.
 */
NO_EXTERNAL_CALLS_CHECK NO_INLINE int gettid() {
    return static_cast<int>(syscall(__NR_gettid));
}
#endif

NO_EXTERNAL_CALLS_CHECK uintptr_t currentThreadId() {
#if defined(KONAN_OSX) or defined(KONAN_IOS) or defined(KONAN_TVOS) or defined(KONAN_WATCHOS)
    uint64_t tid;
    pthread_t self = pthread_self();
    RuntimeCheck(!pthread_threadid_np(self, &tid), "Error getting thread id");
    if constexpr (sizeof(uintptr_t) < sizeof(uint64_t)) {
        RuntimeCheck(*(reinterpret_cast<int32_t*>(&tid) + 1) == 0, "Thread id does not fit in a pointer");
    }
    return tid;
#elif KONAN_ANDROID
    return gettid();
#elif KONAN_LINUX
    return gettid();
#elif KONAN_WINDOWS
  return GetCurrentThreadId();
#else
#error "How to find currentThreadId()?"
#endif
}

// Time operations.
using namespace std::chrono;

// Get steady clock as a source of time
using steady_time_clock = std::conditional<high_resolution_clock::is_steady, high_resolution_clock, steady_clock>::type;

uint64_t getTimeMillis() {
  return duration_cast<milliseconds>(steady_time_clock::now().time_since_epoch()).count();
}

uint64_t getTimeNanos() {
  return duration_cast<nanoseconds>(steady_time_clock::now().time_since_epoch()).count();
}

uint64_t getTimeMicros() {
  return duration_cast<microseconds>(steady_time_clock::now().time_since_epoch()).count();
}

uint64_t getSystemTimeNanos() {
  return duration_cast<nanoseconds>(system_clock::now().time_since_epoch()).count();
}

bool isLittleEndian() {
  return __BYTE_ORDER__ == __ORDER_LITTLE_ENDIAN__;
}

}  // namespace konan
