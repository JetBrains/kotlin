// rdsm/mangling.h: a C surface over the vendored Swift demangler.
//
// Every node is borrowed from the mangling or builder that owns it, and lives as long as that object. A function that
// writes a string uses two-call sizing: it returns the byte count required, writes no NUL, copies at most `cap` bytes
// when `buf` is non-NULL, and returns 0 on failure.

#ifndef RDSM_MANGLING_H
#define RDSM_MANGLING_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "rdsm/mangling_kinds.h"

#include <rdsm/defines.h>
#include <rdsm/error.h>
#include <rdsm/object.h>

RDSM_ASSUME_NONNULL_BEGIN

#ifdef __cplusplus
extern "C" {
#endif

/// After `rdsm_mangling_parse_type_resolving`, a node's text may point into the parsed buffer, which must outlive the
/// mangling. `rdsm_mangling_child` returns NULL for an index out of range; every other accessor needs a non-NULL node.
RDSM_OBJECT(rdsm_mangling);
typedef const void *rdsm_mangling_node_t;

/// Parses a full symbol, recognizing any of the mangling prefixes: `$s`, `_$s`, `$S`, `_T0`, `_Tt...`,
/// `$e`, and `@__swiftmacro_`. Returns NULL on parse failure.
RDSM_EXTERN rdsm_mangling_t _Nullable rdsm_mangling_parse_symbol(
    const char *text,
    size_t length,
    rdsm_error_t *_Nullable error
) RDSM_RETURNS_RETAINED;

/// Parses a bare type mangling, as in a field descriptor or a `_typeByName` string. Returns NULL on failure.
/// A symbolic reference fails the parse, so this is safe for untrusted input.
RDSM_EXTERN rdsm_mangling_t _Nullable rdsm_mangling_parse_type(
    const char *text,
    size_t length,
    rdsm_error_t *_Nullable error
) RDSM_RETURNS_RETAINED;

/// A kind of symbolic reference, mirroring `swift::Demangle::SymbolicReferenceKind`.
typedef RDSM_CLOSED_ENUM(uint32_t, rdsm_mangling_symbolic_kind_t){
    rdsm_mangling_symbolic_kind_context,
    rdsm_mangling_symbolic_kind_accessor_function,
    rdsm_mangling_symbolic_kind_unique_extended_existential_shape,
    rdsm_mangling_symbolic_kind_nonunique_extended_existential_shape,
    rdsm_mangling_symbolic_kind_objc_protocol,
};

/// Resolves one symbolic reference.
/// The target is `base + offset`, through one more indirection when `is_indirect`. Return its node from any live tree
/// or builder, which is cloned at once, or NULL to fail the parse.
typedef rdsm_mangling_node_t _Nullable (*rdsm_mangling_resolver_t)(
    void *_Nullable context,
    rdsm_mangling_symbolic_kind_t kind,
    bool is_indirect,
    int32_t offset,
    const void *base
);

/// Parses a bare type mangling, resolving its symbolic references through `resolver`.
/// For in-memory metadata only, never untrusted input. Returns NULL on failure.
RDSM_EXTERN rdsm_mangling_t _Nullable rdsm_mangling_parse_type_resolving(
    const char *text,
    size_t length,
    rdsm_mangling_resolver_t resolver,
    void *_Nullable context,
    rdsm_error_t *_Nullable error
) RDSM_RETURNS_RETAINED;


RDSM_EXTERN rdsm_mangling_node_t rdsm_mangling_root(rdsm_mangling_t ctx);

/// Returns the node's kind. Raw values change between builds, so compare kinds by case.
RDSM_EXTERN rdsm_mangling_kind_t rdsm_mangling_node_kind(rdsm_mangling_node_t node);

RDSM_EXTERN size_t rdsm_mangling_num_children(rdsm_mangling_node_t node);

RDSM_EXTERN rdsm_mangling_node_t _Nullable rdsm_mangling_child(rdsm_mangling_node_t node, size_t index);

RDSM_EXTERN bool rdsm_mangling_has_text(rdsm_mangling_node_t node);

RDSM_EXTERN const char *_Nullable rdsm_mangling_node_text(rdsm_mangling_node_t node, size_t *_Nullable out_length);

RDSM_EXTERN bool rdsm_mangling_has_index(rdsm_mangling_node_t node);
/// Returns the node's index payload; check `rdsm_mangling_has_index` first.
uint64_t rdsm_mangling_node_index(rdsm_mangling_node_t node);

/// Remangles `node` in the current grammar: a full `$s` symbol for a symbol root, a bare type mangling for a type.
RDSM_EXTERN size_t rdsm_mangling_remangle(
    rdsm_mangling_node_t node,
    char *_Nullable buf,
    size_t cap,
    rdsm_error_t *_Nullable error
);

/// Remangles `node` in the old, pre-Swift 4 grammar, or returns 0 for a tree that grammar cannot spell.
RDSM_EXTERN size_t rdsm_mangling_remangle_old(
    rdsm_mangling_node_t node,
    char *_Nullable buf,
    size_t cap,
    rdsm_error_t *_Nullable error
);

/// Returns the Objective-C runtime name of a class or protocol node, `_TtC...` or `_TtP..._`, or 0 for any other
/// node.
RDSM_EXTERN size_t rdsm_mangling_remangle_objc(
    rdsm_mangling_node_t node,
    char *_Nullable buf,
    size_t cap,
    rdsm_error_t *_Nullable error
);

/// Returns the bare type mangling of `module.name` declared as `kind`: 'C' class, 'V' struct, 'O' enum, or 'P'
/// protocol.
/// It uses no type from this header, so you can declare it locally where this header is unavailable.
RDSM_EXTERN size_t rdsm_mangling_compose_nominal(
    const char *module,
    size_t module_len,
    const char *name,
    size_t name_len,
    char kind,
    char *_Nullable buf,
    size_t cap,
    rdsm_error_t *_Nullable error
);

/// Returns the `_TtC...` Objective-C runtime name of class `module.name`.
RDSM_EXTERN size_t rdsm_mangling_compose_nominal_objc(
    const char *module,
    size_t module_len,
    const char *name,
    size_t name_len,
    char *_Nullable buf,
    size_t cap,
    rdsm_error_t *_Nullable error
);

/// Returns the bare type mangling of a nested nominal, `module.names[0]. ... .names[depth-1]`, with each level
/// declared as `kinds[i]`.
RDSM_EXTERN size_t rdsm_mangling_compose_nominal_nested(
    const char *module,
    size_t module_len,
    const char *_Nonnull const *_Nonnull names,
    const char *kinds,
    size_t depth,
    char *_Nullable buf,
    size_t cap,
    rdsm_error_t *_Nullable error
);

/// Returns the Objective-C runtime name of a nested class, such as `_TtCC4main5Outer5Inner`.
/// `kinds[depth-1]` must be 'C'; an enclosing level may be any nominal kind.
RDSM_EXTERN size_t rdsm_mangling_compose_nominal_nested_objc(
    const char *module,
    size_t module_len,
    const char *_Nonnull const *_Nonnull names,
    const char *kinds,
    size_t depth,
    char *_Nullable buf,
    size_t cap,
    rdsm_error_t *_Nullable error
);

/// A node arena for composition.
/// To finish a composition, remangle its root and parse the result into a new mangling.
RDSM_OBJECT(rdsm_mangling_builder);

RDSM_EXTERN rdsm_mangling_builder_t rdsm_mangling_builder_create(void) RDSM_RETURNS_RETAINED;

RDSM_EXTERN rdsm_mangling_node_t rdsm_mangling_builder_make(rdsm_mangling_builder_t builder, rdsm_mangling_kind_t kind);
RDSM_EXTERN rdsm_mangling_node_t rdsm_mangling_builder_make_text(
    rdsm_mangling_builder_t builder,
    rdsm_mangling_kind_t kind,
    const char *text,
    size_t length
);
RDSM_EXTERN rdsm_mangling_node_t rdsm_mangling_builder_make_index(
    rdsm_mangling_builder_t builder,
    rdsm_mangling_kind_t kind,
    uint64_t index
);
/// Appends `child` to `parent`'s children. Both nodes must belong to `builder`'s arena.
RDSM_EXTERN void rdsm_mangling_builder_add_child(
    rdsm_mangling_builder_t builder,
    rdsm_mangling_node_t parent,
    rdsm_mangling_node_t child
);

/// Parses a bare type mangling into `builder`'s arena, so the resulting subtree can be attached to a
/// node under composition. Returns NULL on parse failure; check before attaching.
RDSM_EXTERN rdsm_mangling_node_t _Nullable rdsm_mangling_builder_graft_type(
    rdsm_mangling_builder_t builder,
    const char *text,
    size_t length,
    rdsm_error_t *_Nullable error
);

/// Deep-copies `node` into `builder`'s arena, for a subtree the type parser cannot graft, such as a context.
RDSM_EXTERN rdsm_mangling_node_t rdsm_mangling_builder_clone(
    rdsm_mangling_builder_t builder,
    rdsm_mangling_node_t node
);

/// A per-thread slot the Swift layer uses to scope a composition arena. NULL when no scope is open.
RDSM_EXTERN void *_Nullable rdsm_mangling_scope_get(void);
RDSM_EXTERN void rdsm_mangling_scope_set(void *_Nullable arena);

/// Renders `node` as text, as the vendored node printer does.
/// RDSM_MANGLING_PRINT_SYNTHESIZE_SUGAR renders `[T]`, `T?`, and `[K: V]`, as `swift-demangle` does by default.
enum {
    RDSM_MANGLING_PRINT_DEFAULT = 0,
    RDSM_MANGLING_PRINT_SIMPLIFIED = 1 << 0,
    RDSM_MANGLING_PRINT_SYNTHESIZE_SUGAR = 1 << 1,
};
RDSM_EXTERN size_t rdsm_mangling_print(rdsm_mangling_node_t node, uint32_t options, char *_Nullable buf, size_t cap);

/// Returns the upstream identifier of `kind`, such as `"BoundGenericClass"`, in static storage, or NULL when `kind` is
/// out of range.
RDSM_EXTERN const char *_Nullable rdsm_mangling_kind_name(rdsm_mangling_kind_t kind);

/// Returns whether `text` starts with a recognized Swift mangling prefix.
RDSM_EXTERN bool rdsm_mangling_is_swift_symbol(const char *text, size_t length);

/// Returns the length of the mangling prefix, or 0 when none is recognized.
RDSM_EXTERN size_t rdsm_mangling_prefix_length(const char *text, size_t length);

#ifdef __cplusplus
}
#endif

RDSM_ASSUME_NONNULL_END

#endif // RDSM_MANGLING_H
