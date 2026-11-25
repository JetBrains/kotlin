// The types and conventions every rdsm header shares.

#ifndef RDSM_CORE_H
#define RDSM_CORE_H

#if defined(__LP64__)

// Keep in sync with SmokeAndMirrors/Reflection.swift.
#if !defined(__APPLE__)
#error \
    "SmokeAndMirrors requires an Apple platform: it depends on Mach VM, the Objective-C runtime, Mach-O, and Swift's ABI stability, which only Apple platforms provide."
#endif

#include <stdint.h>
#include <stddef.h>
#include <stdbool.h>

#include <rdsm/defines.h>
#include <rdsm/error.h>
#include <rdsm/object.h>

RDSM_ASSUME_NONNULL_BEGIN


/// The generation number of this C surface. Increases when a declaration is removed or a signature changes.
RDSM_EXTERN uint32_t rdsm_abi_version(void);

// A builder's setters never fail. Its validate function returns whether a commit would succeed, without side effects,
// and its commit checks again and writes nothing on failure. A builder is not thread-safe. A NULL or empty module name
// selects the caller's default.


/// An existing type's metadata pointer, at its address point.
typedef const void *rdsm_metadata_t;

typedef const void *rdsm_protocol_t;

typedef const void *rdsm_witness_table_t;

/// Returns `code` without the signature a function pointer has under pointer authentication, as `dladdr` reports
/// symbol addresses.
RDSM_EXTERN const void *_Nullable rdsm_raw_code_address(const void *_Nullable code);


/// The kind of a metadata pointer, numbered as swift::MetadataKind.
/// A newer runtime may define kinds this enumeration does not list.
typedef RDSM_ENUM(uint32_t, rdsm_metadata_kind_t){
    rdsm_metadata_kind_class = 0,
    rdsm_metadata_kind_struct = 0x200,
    rdsm_metadata_kind_enum = 0x201,
    rdsm_metadata_kind_optional = 0x202,
    rdsm_metadata_kind_foreign_class = 0x203,
    rdsm_metadata_kind_foreign_reference_type = 0x204,
    rdsm_metadata_kind_opaque = 0x300,
    rdsm_metadata_kind_tuple = 0x301,
    rdsm_metadata_kind_function = 0x302,
    rdsm_metadata_kind_existential = 0x303,
    rdsm_metadata_kind_metatype = 0x304,
    rdsm_metadata_kind_objc_class_wrapper = 0x305,
    rdsm_metadata_kind_existential_metatype = 0x306,
    rdsm_metadata_kind_extended_existential = 0x307,
    rdsm_metadata_kind_fixed_array = 0x308,
    rdsm_metadata_kind_heap_local_variable = 0x400,
    rdsm_metadata_kind_heap_generic_local_variable = 0x500,
    rdsm_metadata_kind_error_object = 0x501,
    rdsm_metadata_kind_task = 0x502,
    rdsm_metadata_kind_job = 0x503,
};

/// Returns the kind of a metadata pointer, reporting every Objective-C class as a class.
RDSM_EXTERN rdsm_metadata_kind_t rdsm_metadata_kind(rdsm_metadata_t metadata);

/// Returns a nominal type's declared name, owned by its image.
/// NULL for non-nominal metadata and for an artificial class.
RDSM_EXTERN const char *_Nullable rdsm_type_descriptor_name(rdsm_metadata_t metadata);

/// Returns the default module name for the image containing `addressInImage`: its file name, as an identifier.
/// NULL means the caller's image, found from the return address. The result is immortal.
RDSM_EXTERN const char *rdsm_default_module_name(const void *_Nullable addressInImage);

RDSM_ASSUME_NONNULL_END

#endif  // defined(__LP64__)

#endif // RDSM_CORE_H
