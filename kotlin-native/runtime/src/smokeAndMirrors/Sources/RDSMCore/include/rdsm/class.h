// Builds a non-generic Swift class, with its Objective-C methods, properties, and protocols, in one call.

#ifndef RDSM_CLASS_H
#define RDSM_CLASS_H

#if defined(__LP64__)

#include "rdsm/core.h"
#include "rdsm/allocator.h"

RDSM_ASSUME_NONNULL_BEGIN

/// One inherited vtable slot to replace in the fabricated class.
/// A settable property occupies three slots, and replacing only some of them makes its accesses disagree.
typedef struct rdsm_method_override {
    /// The class that introduced the member, which need not be the direct superclass.
    rdsm_metadata_t definingClass;
    /// The introducing class's method descriptor for the slot, from `rdsm_class_vtable_method`.
    /// Slots of async methods and callee-allocated coroutines are rejected.
    const void *methodDescriptor;
    /// It takes `self` in the context register and no trailing arguments, as a Swift class extension method does;
    /// a mismatch corrupts memory. A distant body is reached through a veneer.
    const void *implementation;
} rdsm_method_override_t;

/// One stored property to add to a fabricated class, which also becomes an Objective-C ivar.
typedef struct rdsm_stored_field {
    const char *name;
    rdsm_metadata_t type;
    /// The ivar's `@encode` string. NULL or `""` means no Objective-C representation, and `"?"` a bridged type
    /// such as `String`. Layout always comes from `type`.
    const char *_Nullable objcTypeEncoding;
} rdsm_stored_field_t;

/// One Objective-C method to add to a fabricated class.
/// `typeEncoding` is not checked against `implementation`. `.cxx_construct` and `.cxx_destruct` are rejected.
typedef struct rdsm_objc_method {
    const char *selector;
    /// A function of C convention `(id self, SEL _cmd, ...)`.
    const void *implementation;
    const char *typeEncoding;
    bool isClassMethod;
} rdsm_objc_method_t;

/// One Objective-C property declaration to add to a fabricated class.
/// Add its accessors as methods and its storage as a field. `attributes` is the runtime's attribute string, such as
/// `"T@\"NSString\",C,N,V_title"`.
typedef struct rdsm_objc_property {
    const char *name;
    const char *attributes;
    bool isClassProperty;
} rdsm_objc_property_t;

/// The specification of a fabricated class. An array pointer may be NULL when its count is 0.
typedef struct rdsm_class_spec {
    /// The class's name. A (module, name) pair builds once; building it again fails.
    const char *name;
    /// The module the class belongs to, which may be a loaded one. A pair that already names a type is rejected.
    const char *_Nullable module;
    /// The superclass, fabricated or pure Objective-C, but not a runtime-made subclass such as a KVO one.
    rdsm_metadata_t superclass;
    const rdsm_method_override_t *_Nullable overrides;
    size_t overrideCount;
    const rdsm_stored_field_t *_Nullable fields;
    size_t fieldCount;
    const rdsm_objc_method_t *_Nullable objcMethods;
    size_t objcMethodCount;
    const rdsm_objc_property_t *_Nullable objcProperties;
    size_t objcPropertyCount;
    /// Objective-C `Protocol` objects the class adopts. Nothing checks that it implements them.
    const void *_Nonnull const *_Nullable objcProtocols;
    size_t objcProtocolCount;
    /// The class's Objective-C runtime name, or NULL for its Swift mangled name. An existing name is rejected.
    const char *_Nullable objcName;
    /// A class, struct, or enum to nest the class inside, which supersedes `module`.
    rdsm_metadata_t _Nullable parentType;
} rdsm_class_spec_t;

RDSM_EXTERN bool rdsm_class_validate(const rdsm_class_spec_t *spec, rdsm_error_t *_Nullable error);

/// Fabricates a non-generic Swift class from `spec`.
/// The class is complete before anything can find it, and is found by name from then on. A field that needs more
/// than 16-byte alignment is rejected.
RDSM_EXTERN rdsm_metadata_t _Nullable rdsm_class_build(
    const rdsm_class_spec_t *spec,
    rdsm_allocator_t _Nullable allocator,
    rdsm_error_t *_Nullable error
) RDSM_WARN_UNUSED;

/// Allocates a zero-filled instance of a class, at +1, without running any initializer.
/// Sound only when every inherited stored property is valid as zero. For an Objective-C-rooted class, prefer its
/// inherited designated initializer.
RDSM_EXTERN void *_Nullable rdsm_class_alloc_instance(rdsm_metadata_t metadata, rdsm_error_t *_Nullable error);

RDSM_ASSUME_NONNULL_END

#endif // defined(__LP64__)

#endif // RDSM_CLASS_H
