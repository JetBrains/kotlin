// Fabricates one empty struct through the C core, as a consumer built with CMake would.

#include "rdsm/core.h"
#include "rdsm/struct.h"

#include <stdio.h>
#include <string.h>

int main(void) {
    if (rdsm_abi_version() == 0) {
        fputs("rdsm_abi_version returned 0\n", stderr);
        return 1;
    }

    rdsm_struct_builder_t builder = rdsm_struct_builder_create("Point", "CMakeSmoke");
    rdsm_error_t error = {0};
    rdsm_metadata_t metadata = rdsm_struct_builder_commit(builder, NULL, &error);
    rdsm_release(builder);
    if (!metadata) {
        fprintf(stderr, "commit failed: %s (%d)\n", error.message ? error.message : "no message", (int)error.code);
        return 1;
    }

    const char *name = rdsm_type_descriptor_name(metadata);
    if (!name || strcmp(name, "Point") != 0) {
        fprintf(stderr, "the struct is named %s\n", name ? name : "nothing");
        return 1;
    }
    puts("CMake smoke passed");
    return 0;
}
