// rdsm/encoding.h: a C surface over the Objective-C type-encoding engine, which needs no runtime: strings in, node
// trees out.

#ifndef RDSM_ENCODING_H
#define RDSM_ENCODING_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include <rdsm/defines.h>
#include <rdsm/error.h>
#include <rdsm/object.h>

RDSM_ASSUME_NONNULL_BEGIN

#ifdef __cplusplus
extern "C" {
#endif

/// A parsed encoding: the node tree and the arena that holds it.
RDSM_OBJECT(rdsm_encoding);
/// A node arena for composition. Nodes it makes stay valid until its last release.
RDSM_OBJECT(rdsm_encoding_builder);
/// A node lives as long as the encoding or builder that made it; an interned node lives forever, on any thread.
/// `rdsm_encoding_child_at` returns NULL for an index out of range; every other accessor needs a non-NULL node.
typedef const void *rdsm_encoding_node_t;

// MARK: - Vocabulary

/// You declare it, since a string such as `"v"` parses under more than one.
typedef RDSM_CLOSED_ENUM(uint8_t, rdsm_encoding_envelope_t){
    /// One bare type, such as `@encode(...)` output or an ivar encoding.
    rdsm_encoding_envelope_type,
    /// A return type followed by argument types, with stack offsets optional: a method, protocol, or
    /// block type string, such as `v24@0:8@16`, `v@:@`, or `v32@?0@8`.
    rdsm_encoding_envelope_method,
    /// A `property_getAttributes` string, such as `T@"NSString",?,R,C,V_name`.
    rdsm_encoding_envelope_property,
};

/// A node's kind: which production of the encoding grammar it came from.
typedef RDSM_CLOSED_ENUM(uint8_t, rdsm_encoding_kind_t){
    /// A payload-complete leaf. `rdsm_encoding_node_code` returns the encoding byte, such as `i`, `v`,
    /// or `:`.
    rdsm_encoding_kind_primitive,
    /// `@`. `rdsm_encoding_node_text` returns the verbatim annotation when the encoding is extended,
    /// such as `@"NSString"`, `@"<NSCopying>"`, or `@"NSArray<NSString *>"`, and is absent when the
    /// encoding is plain.
    rdsm_encoding_kind_object,
    /// `@?`. Has one child, an embedded method-signature node, when the string carried `@?<...>`, and
    /// none otherwise.
    rdsm_encoding_kind_block,
    /// `^?`: a function pointer. The encoding never has its signature.
    rdsm_encoding_kind_functionPointer,
    /// `^` plus one child, the pointee.
    rdsm_encoding_kind_pointer,
    /// `[N T]`. `rdsm_encoding_node_value` returns the count; one child is the element type.
    rdsm_encoding_kind_array,
    /// `{name=fields}`. `rdsm_encoding_node_text` returns the name, `?` for an anonymous struct;
    /// `rdsm_encoding_node_has_body` distinguishes `{Foo=}` from the unexpanded `{Foo}`; the children
    /// are field nodes.
    rdsm_encoding_kind_struct,
    /// `(name=fields)`, with the same shape as a struct.
    rdsm_encoding_kind_union,
    /// One aggregate member, with the field's type as its child. Its text is the quoted name, which may be present
    /// and empty.
    rdsm_encoding_kind_field,
    /// `bN`. `rdsm_encoding_node_value` returns the width in bits.
    rdsm_encoding_kind_bitfield,
    /// One qualifier prefix (`r n N o O R V`). `rdsm_encoding_node_code` returns the qualifier byte, and
    /// one child is the qualified type. A chain of qualifiers nests one node per qualifier, preserving
    /// their source order and any duplicates.
    rdsm_encoding_kind_qualified,
    /// `A` plus one child: `_Atomic T`.
    rdsm_encoding_kind_atomic,
    /// `j` plus one child: `_Complex T`.
    rdsm_encoding_kind_complex,
    /// A type no production can spell faithfully: code `' '` for the literal space clang emits for a
    /// builtin it cannot encode, or code 0 for an empty slot inferred where a dropped component left an
    /// orphan offset in a signature. No layout claim survives this node.
    rdsm_encoding_kind_unencoded,
    /// The envelope root for a method signature. `rdsm_encoding_node_value` returns the frame size when
    /// the string carried one; the children are argument nodes, return type first.
    rdsm_encoding_kind_method,
    /// One signature slot, with its type as its child. Its value is the stack offset, when present, which names no
    /// real layout.
    rdsm_encoding_kind_argument,
    /// The envelope root for a property. The children are attribute nodes in source order.
    rdsm_encoding_kind_property,
    /// One property attribute. `rdsm_encoding_node_code` returns the attribute byte. `T` has the
    /// type as one child; every other code, including `t`, has text through
    /// `rdsm_encoding_node_text`, absent for the valueless codes (`R C & W N D P ?`), which spell
    /// nothing after their byte.
    rdsm_encoding_kind_attribute,
};

/// The deepest nesting a parse accepts and an emission spells.
#define RDSM_ENCODING_MAX_DEPTH 128

// MARK: - Parsing

/// Returns NULL only when allocation fails; a parse failure still returns an encoding, with an error and an offset.
/// The encoding copies what it needs from `text`.
RDSM_WARN_UNUSED rdsm_encoding_t _Nullable rdsm_encoding_parse(
    const char *text,
    size_t length,
    rdsm_encoding_envelope_t envelope
) RDSM_RETURNS_RETAINED;


/// Returns the failure of the parse that produced `ctx`, whose message is NULL when the parse succeeded.
rdsm_error_t rdsm_encoding_get_error(rdsm_encoding_t ctx);

/// Returns the byte offset of the failure in the parsed text, or 0 when the parse succeeded.
size_t rdsm_encoding_get_error_offset(rdsm_encoding_t ctx);

/// Returns the parsed tree's root: a type node for the type envelope, or a `rdsm_encoding_kind_method`
/// or `rdsm_encoding_kind_property` node for the others. NULL when the parse failed.
rdsm_encoding_node_t _Nullable rdsm_encoding_root(rdsm_encoding_t ctx);

// MARK: - Nodes

rdsm_encoding_kind_t rdsm_encoding_node_kind(rdsm_encoding_node_t node);

size_t rdsm_encoding_child_count(rdsm_encoding_node_t node);

rdsm_encoding_node_t _Nullable rdsm_encoding_child_at(rdsm_encoding_node_t node, size_t index);

/// Returns the node's code byte, for the primitive, qualifier, attribute, and unencoded kinds. Returns
/// 0 for a kind that has none.
char rdsm_encoding_node_code(rdsm_encoding_node_t node);

/// Returns the node's text through `out_length`, or NULL when it has none. Text may be present and empty.
const char *_Nullable rdsm_encoding_node_text(rdsm_encoding_node_t node, size_t *out_length);

/// Returns, through `out_value`, the node's array count, bitfield width, argument offset, or frame size, and whether
/// it has one.
bool rdsm_encoding_node_value(rdsm_encoding_node_t node, uint64_t *out_value);

/// Returns whether a struct or union node's source spelled a body, such as `{Foo=...}`, including the
/// empty `{Foo=}`, as opposed to the unexpanded `{Foo}`.
bool rdsm_encoding_node_has_body(rdsm_encoding_node_t node);

/// Returns the static, human-readable identifier of `kind`, such as `"pointer"` or `"method"`, for
/// diagnostics. Returns NULL when `kind` is out of range.
const char *_Nullable rdsm_encoding_kind_name(rdsm_encoding_kind_t kind);

// MARK: - Interned leaves
// Every payload-free leaf exists once, in static storage; parsing or composing one allocates nothing.

/// Returns the interned node for `(kind, code)`, or NULL when that pair has no interned instance: a
/// kind that has a payload, or a code outside the alphabet.
/// Pass 0 as `code` for the codeless kinds: object, block, and function pointer.
rdsm_encoding_node_t _Nullable rdsm_encoding_interned(rdsm_encoding_kind_t kind, char code);

// MARK: - Composition

/// The optional payload of a node made with `rdsm_encoding_make`.
/// Zero-initialize and set only what the kind has: `code` for a primitive, qualified, attribute, or
/// unencoded node; `text` and `text_length` for an object annotation, an aggregate name, a field name,
/// or an attribute value, where text may be length 0, a present but empty value; `value`, non-NULL, for
/// an array count, a bitfield width, an argument offset, or a frame size; and `has_body` for an
/// aggregate.
typedef struct rdsm_encoding_payload {
    char code;
    const char *_Nullable text;
    size_t text_length;
    const uint64_t *_Nullable value;
    bool has_body;
} rdsm_encoding_payload_t;

/// Creates a builder with an empty arena. Returns NULL only when the allocator is exhausted.
rdsm_encoding_builder_t _Nullable rdsm_encoding_builder_create(void) RDSM_RETURNS_RETAINED;

/// Makes a node in `builder`'s arena, copying its text. Returns NULL only when allocation fails.
/// Each child must be interned or belong to this builder; the node keeps the pointers.
rdsm_encoding_node_t _Nullable rdsm_encoding_make(
    rdsm_encoding_builder_t builder,
    rdsm_encoding_kind_t kind,
    const rdsm_encoding_payload_t *_Nullable payload,
    const rdsm_encoding_node_t _Nonnull *_Nullable children,
    size_t child_count
);

/// Deep-copies `node` into `builder`'s arena; the copy owns its text. An interned node returns as is.
rdsm_encoding_node_t _Nullable rdsm_encoding_clone(rdsm_encoding_builder_t builder, rdsm_encoding_node_t node);

/// A per-thread slot the Swift layer uses to scope a composition arena. NULL when no scope is open.
void *_Nullable rdsm_encoding_scope_get(void);
void rdsm_encoding_scope_set(void *_Nullable arena);

// MARK: - Emission

/// Emits `node` as encoding text, exactly as the tree has it.
/// Two-call sizing: returns the byte count required, writes no NUL, and copies at most `cap` bytes when `buf` is
/// non-NULL. Returns 0 both for an unencodable tree, which sets `error`, and for one that spells nothing, such as a
/// lone unencoded node.
RDSM_WARN_UNUSED size_t
rdsm_encoding_encode(rdsm_encoding_node_t node, char *_Nullable buf, size_t cap, rdsm_error_t *_Nullable error);

/// Returns whether `node`'s tree can be spelled, possibly as zero bytes.
RDSM_WARN_UNUSED bool rdsm_encoding_encodable(rdsm_encoding_node_t node, rdsm_error_t *_Nullable error);

#ifdef __cplusplus
}
#endif

RDSM_ASSUME_NONNULL_END

#endif // RDSM_ENCODING_H
