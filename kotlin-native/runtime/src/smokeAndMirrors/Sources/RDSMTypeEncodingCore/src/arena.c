// arena.c: chunked bump allocation and owner lifecycles.

#include "encoding_internal.h"

#include <rdsm/internal.h>

#define RDSM_ENCODING_CHUNK_DEFAULT (4096 - sizeof(rdsm_encoding_chunk))

void *rdsm_encoding_arena_alloc(rdsm_encoding_arena *arena, size_t size) {
    // Every allocation is max-aligned, so nodes, pointer arrays, and text share one chunk.
    const size_t align = _Alignof(max_align_t);
    size = (size + align - 1) & ~(align - 1);

    rdsm_encoding_chunk *chunk = arena->head;
    if (chunk == NULL || chunk->capacity - chunk->used < size) {
        size_t capacity = size > RDSM_ENCODING_CHUNK_DEFAULT ? size : RDSM_ENCODING_CHUNK_DEFAULT;
        rdsm_encoding_chunk *fresh = malloc(sizeof(rdsm_encoding_chunk) + capacity);
        if (fresh == NULL)
            return NULL;
        fresh->next = arena->head;
        fresh->used = 0;
        fresh->capacity = capacity;
        arena->head = fresh;
        chunk = fresh;
    }
    void *out = chunk->data + chunk->used;
    chunk->used += size;
    return out;
}

void rdsm_encoding_arena_deinit(rdsm_encoding_arena *arena) {
    rdsm_encoding_chunk *chunk = arena->head;
    while (chunk != NULL) {
        rdsm_encoding_chunk *next = chunk->next;
        free(chunk);
        chunk = next;
    }
    arena->head = NULL;
}

// Each object owns one arena, freed on its last release.
static void rdsm_encoding__destroy_state(void *state) {
    rdsm_encoding_arena_deinit(state);  // the arena is the first member of both
}

rdsm_encoding_t rdsm_encoding_create(rdsm_encoding_state **state) {
    void *object = rdsm_object_create(sizeof(rdsm_encoding_state), rdsm_encoding__destroy_state);
    *state = object ? rdsm_object_state(object) : NULL;
    return object;
}

rdsm_encoding_state *rdsm_encoding_state_of(rdsm_encoding_t object) {
    return rdsm_object_state(object);
}

rdsm_encoding_builder_state *rdsm_encoding_builder_state_of(rdsm_encoding_builder_t object) {
    return rdsm_object_state(object);
}

rdsm_encoding_status_t rdsm_encoding_get_status(rdsm_encoding_t ctx) {
    return rdsm_encoding_state_of(ctx)->status;
}

rdsm_error_t rdsm_encoding_get_error(rdsm_encoding_t ctx) {
    return rdsm_encoding_state_of(ctx)->error;
}

size_t rdsm_encoding_get_error_offset(rdsm_encoding_t ctx) {
    return rdsm_encoding_state_of(ctx)->error_offset;
}

rdsm_encoding_node_t rdsm_encoding_root(rdsm_encoding_t ctx) {
    return rdsm_encoding_state_of(ctx)->root;
}

rdsm_encoding_builder_t rdsm_encoding_builder_create(void) {
    return rdsm_object_create(sizeof(rdsm_encoding_builder_state), rdsm_encoding__destroy_state);
}

// The Swift layer's composition scope. Thread-local, never task-local: unstructured tasks inherit task-locals, which
// would let two threads append to one open arena.
static _Thread_local void *rdsm_encoding__scope;

void *rdsm_encoding_scope_get(void) {
    return rdsm_encoding__scope;
}

void rdsm_encoding_scope_set(void *arena) {
    rdsm_encoding__scope = arena;
}
