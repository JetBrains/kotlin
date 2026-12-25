/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

#include "porting/MemoryUsage.hpp"

#if KONAN_WINDOWS

#include <windows.h>
#include <psapi.h>

size_t kotlin::porting::PeakResidentSetSizeBytes() noexcept {
    ::PROCESS_MEMORY_COUNTERS memoryCounters;
    auto succeeded = ::GetProcessMemoryInfo(::GetCurrentProcess(), &memoryCounters, sizeof(memoryCounters));
    if (!succeeded) {
        return 0;
    }
    return memoryCounters.PeakWorkingSetSize;
}

#elif KONAN_APPLE

#include <sys/resource.h>
#include <unistd.h>

#if KONAN_MACOSX
#include <libproc.h>
#else
// libproc.h is not shipped on non-macOS, but the function is still defined there.
extern "C" int proc_pid_rusage(int pid, int flavor, rusage_info_t* buffer) __OSX_AVAILABLE_STARTING(__MAC_10_9, __IPHONE_7_0);
#endif

size_t kotlin::porting::PeakResidentSetSizeBytes() noexcept {
    ::rusage_info_current info;
    auto failed = proc_pid_rusage(getpid(), RUSAGE_INFO_CURRENT, reinterpret_cast<rusage_info_t*>(&info));
    if (failed) {
        return 0;
    }
    // Max footprint can't be more than size_t.
    return static_cast<size_t>(info.ri_lifetime_max_phys_footprint);
}

#else

#include <sys/time.h>
#include <sys/resource.h>

size_t kotlin::porting::PeakResidentSetSizeBytes() noexcept {
    ::rusage usage;
    auto failed = ::getrusage(RUSAGE_SELF, &usage);
    if (failed) {
        return 0;
    }
    // ru_maxrss is in KiB on Linux.
    size_t maxrss = static_cast<size_t>(usage.ru_maxrss * 1024);
    return maxrss;
}

#endif
