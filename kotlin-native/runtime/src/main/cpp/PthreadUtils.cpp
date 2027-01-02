/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "PthreadUtils.h"

#if KONAN_MSVC
#include <chrono>
#include <cerrno>
#include <algorithm>

int WaitOnCondVar(WorkerCondition* cond, WorkerMutex* mutex, uint64_t timeoutNanoseconds, uint64_t* microsecondsPassed) {
    using namespace std::chrono;
    // Round up to avoid early wakeups. INFINITE is reserved for unbounded waits.
    const auto millis = timeoutNanoseconds / 1000000 + (timeoutNanoseconds % 1000000 != 0);
    const auto timeout = static_cast<DWORD>(std::min<uint64_t>(millis, INFINITE - 1));
    const auto start = steady_clock::now();
    const BOOL signalled = SleepConditionVariableSRW(cond, mutex, timeout, 0);
    const auto error = signalled ? ERROR_SUCCESS : GetLastError();
    if (microsecondsPassed) {
        *microsecondsPassed = duration_cast<microseconds>(steady_clock::now() - start).count();
    }
    return signalled ? 0 : (error == ERROR_TIMEOUT ? ETIMEDOUT : EINVAL);
}
#else
#include <pthread.h>
#include <sys/time.h>

namespace {

constexpr int64_t kNanosecondsInASecond = 1000000000LL;

}  // namespace

int WaitOnCondVar(
    pthread_cond_t* cond,
    pthread_mutex_t* mutex,
    uint64_t timeoutNanoseconds,
    uint64_t* microsecondsPassed) {
  struct timeval tvBefore;
  // TODO: Error reporting?
  gettimeofday(&tvBefore, nullptr);

  struct timespec ts;
  const uint64_t nanoseconds = tvBefore.tv_usec * 1000LL + timeoutNanoseconds;
  ts.tv_sec = tvBefore.tv_sec + nanoseconds / kNanosecondsInASecond;
  ts.tv_nsec = nanoseconds % kNanosecondsInASecond;
  auto result = pthread_cond_timedwait(cond, mutex, &ts);

  if (microsecondsPassed) {
    struct timeval tvAfter;
    // TODO: Error reporting?
    gettimeofday(&tvAfter, nullptr);

    *microsecondsPassed = (tvAfter.tv_sec - tvBefore.tv_sec) * 1000000LL +
        tvAfter.tv_usec - tvBefore.tv_usec;
  }

  return result;
}
#endif
