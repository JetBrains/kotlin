// encoding_internal.h: engine internals shared by the files in src/.

#ifndef RDSM_ENCODING_INTERNAL_H
#define RDSM_ENCODING_INTERNAL_H

#include <rdsm/encoding.h>
#include <rdsm/encoding_status.h>
#include <rdsm/internal.h>

#include <stdlib.h>
#include <string.h>

enum {
    RDSM_ENCODING_F_TEXT = 1u << 0,  // text payload present (length may be 0)
    RDSM_ENCODING_F_VALUE = 1u << 1, // numeric payload present
    RDSM_ENCODING_F_BODY = 1u << 2,  // aggregate spelled a body ({Foo=…} incl. empty)
    RDSM_ENCODING_F_STATIC = 1u << 3 // interned: .rodata, adoptable everywhere, never freed
};

typedef struct rdsm_encoding_node_s rdsm_encoding_node_s;
struct rdsm_encoding_node_s {
    uint8_t kind;  // rdsm_encoding_kind_t
    uint8_t flags;
    char code;
    uint32_t child_count;
    uint64_t value;
    const char *text; // arena-interior or .rodata; NOT NUL-terminated
    size_t text_length;
    const rdsm_encoding_node_s *const *children; // arena array of borrowed pointers
};

// A bump allocator over malloc'd chunks, freed together with its owner.
typedef struct rdsm_encoding_chunk {
    struct rdsm_encoding_chunk *next;
    size_t used;
    size_t capacity;
    _Alignas(max_align_t) unsigned char data[];
} rdsm_encoding_chunk;

typedef struct rdsm_encoding_arena {
    rdsm_encoding_chunk *head;
} rdsm_encoding_arena;

void *rdsm_encoding_arena_alloc(rdsm_encoding_arena *arena, size_t size);
void rdsm_encoding_arena_deinit(rdsm_encoding_arena *arena);

/// The state of an rdsm_encoding_t object (rdsm/object.h).
typedef struct rdsm_encoding_state {
    rdsm_encoding_arena arena;
    rdsm_encoding_status_t status;
    rdsm_error_t error;
    size_t error_offset;
    const rdsm_encoding_node_s *root;
} rdsm_encoding_state;

/// The state of an rdsm_encoding_builder_t object.
typedef struct rdsm_encoding_builder_state {
    rdsm_encoding_arena arena;
} rdsm_encoding_builder_state;
// The objects behind the public handles (arena.c).
rdsm_encoding_t rdsm_encoding_create(rdsm_encoding_state **state);
rdsm_encoding_state *rdsm_encoding_state_of(rdsm_encoding_t object);
rdsm_encoding_builder_state *rdsm_encoding_builder_state_of(rdsm_encoding_builder_t object);

// The interned instance for (kind, code); NULL when the pair has none.
const rdsm_encoding_node_s *rdsm_encoding_intern_lookup(rdsm_encoding_kind_t kind, char code);

// Copies the payload text and the child pointer array into `arena`; the children must be in that arena or interned.
// Returns NULL only when allocation fails.
const rdsm_encoding_node_s *rdsm_encoding_node_new(
    rdsm_encoding_arena *arena,
    rdsm_encoding_kind_t kind,
    const rdsm_encoding_payload_t *payload,
    const rdsm_encoding_node_s *const *children,
    size_t child_count
);

#endif // RDSM_ENCODING_INTERNAL_H
