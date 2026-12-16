// Iterators over loaded images and the records they hold, one begin/next pair per kind of record.
//
// begin() may return NULL for an empty iteration, and copies what it needs from the context. Images stay loaded until
// the iterator is released; one that cannot be pinned is left out. next() accepts NULL, returns false when exhausted,
// realizes nothing, and runs the predicate on the calling thread. A record outlives the iterator for as long as its
// image stays loaded. A new enumeration context keeps everything until configured. Setting a predicate copies the
// block, and NULL clears it.

#ifndef RDSM_SWEEP_H
#define RDSM_SWEEP_H

#if defined(__LP64__)

#include "rdsm/core.h"
#include "rdsm/object.h"
#include "rdsm/reflect.h"

RDSM_ASSUME_NONNULL_BEGIN

// MARK: - Decisions

/// A predicate's decision for one record.
///
/// `stop` ends the iteration; combined with `accept`, it yields the record first.
typedef RDSM_OPTIONS(uint32_t, rdsm_enumeration_action_t){
    rdsm_enumeration_action_reject = 0,
    rdsm_enumeration_action_accept = 1u << 0,
    rdsm_enumeration_action_stop = 1u << 1,
};

// Without blocks, everything but the predicates is still declared.
#if __BLOCKS__
#define RDSM_HAS_PREDICATES 1
#else
#define RDSM_HAS_PREDICATES 0
#endif

// MARK: - Image selection

/// Which loaded images a scope reads.
typedef RDSM_CLOSED_ENUM(uint8_t, rdsm_image_selector_kind_t){
    rdsm_image_selector_kind_none = 0,
    /// Every loaded image outside the dyld shared cache. The default.
    rdsm_image_selector_kind_default = 1,
    /// Every loaded image, including the shared cache.
    rdsm_image_selector_kind_all_loaded = 2,
    rdsm_image_selector_kind_main_executable = 3,
    rdsm_image_selector_kind_shared_cache = 4,
    /// The one image whose mach header is `header`.
    rdsm_image_selector_kind_header = 5,
};

typedef struct rdsm_image_selector {
    rdsm_image_selector_kind_t kind;
    /// The image's mach header, for `rdsm_image_selector_kind_header`; ignored otherwise.
    const void *_Nullable header;
} rdsm_image_selector_t;

typedef struct rdsm_image_info {
    const void *_Nullable header;
    /// dyld's path string, valid while the image is loaded, or NULL.
    const char *_Nullable path;
    bool isInSharedCache;
    bool hasUUID;
    uint8_t uuid[16];
} rdsm_image_info_t;

RDSM_OBJECT(rdsm_image_iter);
/// Begins iterating the images a selector resolves to, in dyld load order.
RDSM_EXTERN rdsm_image_iter_t _Nullable rdsm_image_iter_begin(const rdsm_image_selector_t *_Nullable images)
    RDSM_RETURNS_RETAINED;
RDSM_EXTERN bool rdsm_image_iter_next(rdsm_image_iter_t it, rdsm_image_info_t *imageOut);

// MARK: - Scopes

/// An iterator over a mechanism its kind of record does not live in is empty.
typedef RDSM_CLOSED_ENUM(uint8_t, rdsm_scope_mechanism_t){
    /// The `__swift5_*` and `__objc_*` sections of loaded images.
    rdsm_scope_mechanism_compiled_metadata = 1,
    /// `__swift5_types2`, where noncopyable types are listed.
    rdsm_scope_mechanism_compiled_metadata_extra = 2,
    /// What this library has fabricated.
    rdsm_scope_mechanism_fabricated = 3,
    /// The Objective-C runtime's class and protocol tables.
    rdsm_scope_mechanism_objc_runtime = 4,
    /// The Swift runtime's lookup functions, which look up only by name, so every enumeration is empty.
    rdsm_scope_mechanism_swift_runtime = 5,
    /// Symbol tables, read through nlist.
    rdsm_scope_mechanism_symbol_tables = 6,
};

/// A mechanism and, for an image-backed one, the images it reads.
typedef struct rdsm_scope {
    rdsm_scope_mechanism_t mechanism;
    rdsm_image_selector_t images;
} rdsm_scope_t;

// MARK: - Declarations: nominal types, protocols, and opaque types

/// The declaration kinds a context keeps, as a bitwise OR.
typedef RDSM_OPTIONS(uint32_t, rdsm_declaration_kind_mask_t){
    rdsm_declaration_kind_mask_class = 1u << 0,
    rdsm_declaration_kind_mask_struct = 1u << 1,
    rdsm_declaration_kind_mask_enum = 1u << 2,
    rdsm_declaration_kind_mask_opaque_type = 1u << 3,
    rdsm_declaration_kind_mask_protocol = 1u << 4,
    /// Anything else a newer toolchain routes into these sections.
    rdsm_declaration_kind_mask_other = 1u << 5,
};

RDSM_OBJECT(rdsm_declaration_enumeration_context);
RDSM_EXTERN rdsm_declaration_enumeration_context_t rdsm_declaration_enumeration_context_create(void)
    RDSM_RETURNS_RETAINED;
/// Sets which declaration kinds a context keeps. 0, the default, keeps all of them.
RDSM_EXTERN void rdsm_declaration_enumeration_context_set_kinds(
    rdsm_declaration_enumeration_context_t context,
    rdsm_declaration_kind_mask_t kinds
);
#if RDSM_HAS_PREDICATES
/// Judges one context descriptor, as a plain pointer with its tag bits already masked off.
typedef rdsm_enumeration_action_t (^rdsm_declaration_predicate_t)(const void *contextDescriptor);
RDSM_EXTERN void rdsm_declaration_enumeration_context_set_predicate(
    rdsm_declaration_enumeration_context_t context,
    rdsm_declaration_predicate_t _Nullable predicate
);
#endif

RDSM_OBJECT(rdsm_declaration_iter);
RDSM_EXTERN rdsm_declaration_iter_t _Nullable rdsm_declaration_iter_begin(
    rdsm_scope_t scope,
    rdsm_declaration_enumeration_context_t _Nullable context
) RDSM_RETURNS_RETAINED;
RDSM_EXTERN bool rdsm_declaration_iter_next(rdsm_declaration_iter_t it, const void *_Nullable *_Nonnull descriptorOut);

/// Instantiates a declaration's metadata through its access function, permanently.
/// NULL for a generic or non-type declaration.
RDSM_EXTERN rdsm_metadata_t _Nullable rdsm_declaration_realize(const void *contextDescriptor);

// MARK: - Conformances

RDSM_OBJECT(rdsm_conformance_enumeration_context);
RDSM_EXTERN rdsm_conformance_enumeration_context_t rdsm_conformance_enumeration_context_create(void)
    RDSM_RETURNS_RETAINED;
#if RDSM_HAS_PREDICATES
/// Judges one protocol conformance descriptor; `rdsm_conformance_info` decodes it.
typedef rdsm_enumeration_action_t (^rdsm_conformance_predicate_t)(const void *conformanceDescriptor);
RDSM_EXTERN void rdsm_conformance_enumeration_context_set_predicate(
    rdsm_conformance_enumeration_context_t context,
    rdsm_conformance_predicate_t _Nullable predicate
);
#endif

RDSM_OBJECT(rdsm_conformance_iter);
RDSM_EXTERN rdsm_conformance_iter_t _Nullable rdsm_conformance_iter_begin(
    rdsm_scope_t scope,
    rdsm_conformance_enumeration_context_t _Nullable context
) RDSM_RETURNS_RETAINED;
RDSM_EXTERN bool rdsm_conformance_iter_next(
    rdsm_conformance_iter_t it,
    const void *_Nullable *_Nonnull conformanceDescriptorOut
);

// MARK: - Accessible functions

/// One accessible-function record: a function, such as a distributed actor target, that the runtime finds by name.
typedef struct rdsm_accessible_function_record {
    bool present;
    const void *_Nullable record;
    /// The name the runtime looks the function up by.
    const char *_Nullable name;
    rdsm_mangled_name_t typeName;
    /// Non-NULL when the function is generic.
    const void *_Nullable genericEnvironment;
    /// The entry point at maximum abstraction, or an async function pointer record.
    const void *_Nullable entryPoint;
    /// Bit 0 set means the function is a distributed-actor target.
    uint32_t flags;
} rdsm_accessible_function_record_t;

RDSM_OBJECT(rdsm_acfunc_iter);
/// Begins iterating a scope's accessible functions. Only compiled metadata holds them.
RDSM_EXTERN rdsm_acfunc_iter_t _Nullable rdsm_acfunc_iter_begin(rdsm_scope_t scope) RDSM_RETURNS_RETAINED;
RDSM_EXTERN bool rdsm_acfunc_iter_next(rdsm_acfunc_iter_t it, rdsm_accessible_function_record_t *recordOut);

/// Decodes an accessible-function record from its address, which must come from an iterator.
RDSM_EXTERN void rdsm_acfunc_decode(const void *record, rdsm_accessible_function_record_t *recordOut);

// MARK: - Objective-C

RDSM_OBJECT(rdsm_objc_class_enumeration_context);
RDSM_EXTERN rdsm_objc_class_enumeration_context_t rdsm_objc_class_enumeration_context_create(void)
    RDSM_RETURNS_RETAINED;
/// Restricts a class context to classes conforming to `protocol`, a `Protocol *`, or clears the restriction.
/// This filter and the subclass filter apply to the Objective-C runtime and fabricated scopes only.
RDSM_EXTERN void rdsm_objc_class_enumeration_context_set_conforming_to(
    rdsm_objc_class_enumeration_context_t context,
    const void *_Nullable protocol
);
/// Restricts a class context to subclasses of `classObject`, a `Class`, or clears the restriction.
RDSM_EXTERN void rdsm_objc_class_enumeration_context_set_subclassing(
    rdsm_objc_class_enumeration_context_t context,
    const void *_Nullable classObject
);
#if RDSM_HAS_PREDICATES
/// Judges one class object, which may be unrealized; `rdsm_objc_class_object_name` does not realize it.
typedef rdsm_enumeration_action_t (^rdsm_objc_class_predicate_t)(const void *classObject);
RDSM_EXTERN void rdsm_objc_class_enumeration_context_set_predicate(
    rdsm_objc_class_enumeration_context_t context,
    rdsm_objc_class_predicate_t _Nullable predicate
);
#endif

RDSM_OBJECT(rdsm_objc_class_iter);
/// Compiled metadata yields unrealized classes too. The fabricated scope lists classes the Objective-C runtime
/// registered dynamically, which does not include this library's.
RDSM_EXTERN rdsm_objc_class_iter_t _Nullable rdsm_objc_class_iter_begin(
    rdsm_scope_t scope,
    rdsm_objc_class_enumeration_context_t _Nullable context
) RDSM_RETURNS_RETAINED;
RDSM_EXTERN bool rdsm_objc_class_iter_next(rdsm_objc_class_iter_t it, const void *_Nullable *_Nonnull classObjectOut);

/// Returns a swept class object's name, without realizing or otherwise materializing the class.
RDSM_EXTERN const char *rdsm_objc_class_object_name(const void *classObject);

/// A Boolean value that indicates whether a class object is a metaclass, read without realizing it.
RDSM_EXTERN bool rdsm_objc_class_object_is_metaclass(const void *classObject);

/// Returns an object's class, or a class object's metaclass, without realizing it. Handles tagged pointers.
RDSM_EXTERN const void *_Nullable rdsm_objc_object_class(const void *object);

/// Returns the registered class named `name` as a bare pointer, which Swift does not realize, or NULL.
RDSM_EXTERN const void *_Nullable rdsm_objc_class_object_named(const char *name);

/// One `__objc_protolist` entry.
/// `protocol` may be a duplicate the runtime did not install; look `mangledName` up for the canonical one.
typedef struct rdsm_objc_protocol_record {
    const void *_Nullable protocol;
    const char *_Nullable mangledName;
} rdsm_objc_protocol_record_t;

RDSM_OBJECT(rdsm_objc_protocol_enumeration_context);
RDSM_EXTERN rdsm_objc_protocol_enumeration_context_t rdsm_objc_protocol_enumeration_context_create(void)
    RDSM_RETURNS_RETAINED;
#if RDSM_HAS_PREDICATES
typedef rdsm_enumeration_action_t (^rdsm_objc_protocol_predicate_t)(const rdsm_objc_protocol_record_t *record);
RDSM_EXTERN void rdsm_objc_protocol_enumeration_context_set_predicate(
    rdsm_objc_protocol_enumeration_context_t context,
    rdsm_objc_protocol_predicate_t _Nullable predicate
);
#endif

RDSM_OBJECT(rdsm_objc_protocol_iter);
/// Begins iterating a scope's `__objc_protolist` entries. Only compiled metadata holds them.
RDSM_EXTERN rdsm_objc_protocol_iter_t _Nullable rdsm_objc_protocol_iter_begin(
    rdsm_scope_t scope,
    rdsm_objc_protocol_enumeration_context_t _Nullable context
) RDSM_RETURNS_RETAINED;
RDSM_EXTERN bool rdsm_objc_protocol_iter_next(rdsm_objc_protocol_iter_t it, rdsm_objc_protocol_record_t *recordOut);

/// One `__objc_catlist` or `__objc_catlist2` entry.
typedef struct rdsm_objc_category_record {
    bool present;
    const void *_Nullable category;
    const char *_Nullable name;
    /// The extended class, or NULL when it was weak-linked and is absent.
    const void *_Nullable classObject;
} rdsm_objc_category_record_t;

RDSM_OBJECT(rdsm_objc_category_enumeration_context);
RDSM_EXTERN rdsm_objc_category_enumeration_context_t rdsm_objc_category_enumeration_context_create(void)
    RDSM_RETURNS_RETAINED;
#if RDSM_HAS_PREDICATES
typedef rdsm_enumeration_action_t (^rdsm_objc_category_predicate_t)(const rdsm_objc_category_record_t *record);
RDSM_EXTERN void rdsm_objc_category_enumeration_context_set_predicate(
    rdsm_objc_category_enumeration_context_t context,
    rdsm_objc_category_predicate_t _Nullable predicate
);
#endif

RDSM_OBJECT(rdsm_objc_category_iter);
/// Begins iterating a scope's categories. Only compiled metadata holds them; the runtime keeps no registry.
RDSM_EXTERN rdsm_objc_category_iter_t _Nullable rdsm_objc_category_iter_begin(
    rdsm_scope_t scope,
    rdsm_objc_category_enumeration_context_t _Nullable context
) RDSM_RETURNS_RETAINED;
RDSM_EXTERN bool rdsm_objc_category_iter_next(rdsm_objc_category_iter_t it, rdsm_objc_category_record_t *recordOut);

/// Decodes a category record from its address, which must come from an iterator.
RDSM_EXTERN void rdsm_objc_category_decode(const void *category, rdsm_objc_category_record_t *recordOut);

// MARK: - Symbol tables
// A stripped image lists fewer symbols, and a shared-cache image only its exported ones.

typedef struct rdsm_symbol_record {
    /// The name with its leading underscore, valid while the image is loaded.
    const char *_Nullable name;
    /// Slid to this process.
    const void *_Nullable address;
    /// The symbol table entry's type, section, and description fields, verbatim.
    uint8_t type;
    uint8_t section;
    uint16_t desc;
} rdsm_symbol_record_t;

RDSM_OBJECT(rdsm_symbol_enumeration_context);
RDSM_EXTERN rdsm_symbol_enumeration_context_t rdsm_symbol_enumeration_context_create(void) RDSM_RETURNS_RETAINED;
#if RDSM_HAS_PREDICATES
/// Judges one defined symbol. The record pointer is valid for the call only; its `name` is valid for the
/// image's lifetime.
typedef rdsm_enumeration_action_t (^rdsm_symbol_predicate_t)(const rdsm_symbol_record_t *record);
RDSM_EXTERN void rdsm_symbol_enumeration_context_set_predicate(
    rdsm_symbol_enumeration_context_t context,
    rdsm_symbol_predicate_t _Nullable predicate
);
#endif

RDSM_OBJECT(rdsm_symbol_iter);
/// Begins iterating a scope's defined symbols. Only the symbol-table mechanism holds them.
RDSM_EXTERN rdsm_symbol_iter_t _Nullable rdsm_symbol_iter_begin(
    rdsm_scope_t scope,
    rdsm_symbol_enumeration_context_t _Nullable context
) RDSM_RETURNS_RETAINED;
RDSM_EXTERN bool rdsm_symbol_iter_next(rdsm_symbol_iter_t it, rdsm_symbol_record_t *recordOut);

/// Returns the address of the first defined symbol named `name` in the selected images, exported or not, or NULL.
/// `name` may omit its leading underscore. NULL `images` selects the default images.
RDSM_EXTERN const void
    *_Nullable rdsm_symbol_table_lookup(const rdsm_image_selector_t *_Nullable images, const char *name);

RDSM_ASSUME_NONNULL_END

#endif  // defined(__LP64__)

#endif // RDSM_SWEEP_H
