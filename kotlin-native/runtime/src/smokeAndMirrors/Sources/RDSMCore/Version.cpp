#if defined(__LP64__)

#include "rdsm/core.h"

extern "C" uint32_t rdsm_abi_version(void) {
    return 20;
}

#endif  // defined(__LP64__)
