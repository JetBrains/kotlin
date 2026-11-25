// nodes.c: accessors, the shared constructor, and cloning.

#include "encoding_internal.h"

rdsm_encoding_kind_t rdsm_encoding_node_kind(rdsm_encoding_node_t node) {
    return (rdsm_encoding_kind_t)((const rdsm_encoding_node_s *)node)->kind;
}

size_t rdsm_encoding_child_count(rdsm_encoding_node_t node) {
    return ((const rdsm_encoding_node_s *)node)->child_count;
}

rdsm_encoding_node_t rdsm_encoding_child_at(rdsm_encoding_node_t node, size_t index) {
    const rdsm_encoding_node_s *n = node;
    if (index >= n->child_count)
        return NULL;
    return n->children[index];
}

char rdsm_encoding_node_code(rdsm_encoding_node_t node) {
    return ((const rdsm_encoding_node_s *)node)->code;
}

const char *rdsm_encoding_node_text(rdsm_encoding_node_t node, size_t *out_length) {
    const rdsm_encoding_node_s *n = node;
    if (!(n->flags & RDSM_ENCODING_F_TEXT)) {
        if (out_length != NULL)
            *out_length = 0;
        return NULL;
    }
    if (out_length != NULL)
        *out_length = n->text_length;
    // An empty payload, such as clang's `""` field name, is not an absent one.
    return n->text != NULL ? n->text : "";
}

bool rdsm_encoding_node_value(rdsm_encoding_node_t node, uint64_t *out_value) {
    const rdsm_encoding_node_s *n = node;
    if (!(n->flags & RDSM_ENCODING_F_VALUE))
        return false;
    if (out_value != NULL)
        *out_value = n->value;
    return true;
}

bool rdsm_encoding_node_has_body(rdsm_encoding_node_t node) {
    return (((const rdsm_encoding_node_s *)node)->flags & RDSM_ENCODING_F_BODY) != 0;
}

const rdsm_encoding_node_s *rdsm_encoding_node_new(
    rdsm_encoding_arena *arena,
    rdsm_encoding_kind_t kind,
    const rdsm_encoding_payload_t *payload,
    const rdsm_encoding_node_s *const *children,
    size_t child_count
) {
    rdsm_encoding_node_s *node = rdsm_encoding_arena_alloc(arena, sizeof(*node));
    if (node == NULL)
        return NULL;
    *node = (rdsm_encoding_node_s){.kind = (uint8_t)kind};

    if (payload != NULL) {
        node->code = payload->code;
        if (payload->text != NULL) {
            char *copy = NULL;
            if (payload->text_length > 0) {
                copy = rdsm_encoding_arena_alloc(arena, payload->text_length);
                if (copy == NULL)
                    return NULL;
                memcpy(copy, payload->text, payload->text_length);
            }
            node->flags |= RDSM_ENCODING_F_TEXT;
            node->text = copy;
            node->text_length = payload->text_length;
        }
        if (payload->value != NULL) {
            node->flags |= RDSM_ENCODING_F_VALUE;
            node->value = *payload->value;
        }
        if (payload->has_body)
            node->flags |= RDSM_ENCODING_F_BODY;
    }

    if (child_count > 0) {
        const rdsm_encoding_node_s **slots = rdsm_encoding_arena_alloc(arena, child_count * sizeof(*slots));
        if (slots == NULL)
            return NULL;
        memcpy(slots, children, child_count * sizeof(*slots));
        node->children = slots;
        node->child_count = (uint32_t)child_count;
    }
    return node;
}

rdsm_encoding_node_t rdsm_encoding_make(
    rdsm_encoding_builder_t object,
    rdsm_encoding_kind_t kind,
    const rdsm_encoding_payload_t *payload,
    const rdsm_encoding_node_t *children,
    size_t child_count
) {
    rdsm_encoding_builder_state *builder = rdsm_encoding_builder_state_of(object);
    // A payload-free node is the interned one, so it never touches an arena.
    if (child_count == 0 &&
        (payload == NULL || (payload->text == NULL && payload->value == NULL && !payload->has_body))) {
        const rdsm_encoding_node_s *interned = rdsm_encoding_intern_lookup(kind, payload != NULL ? payload->code : 0);
        if (interned != NULL)
            return interned;
    }
    return rdsm_encoding_node_new(
        &builder->arena,
        kind,
        payload,
        (const rdsm_encoding_node_s *const *)children,
        child_count
    );
}

// One node being copied: its children fill `kids`, and the result goes in `slot`.
typedef struct {
    const rdsm_encoding_node_s *source;
    const rdsm_encoding_node_s **kids;
    const rdsm_encoding_node_s **slot;
    uint32_t next;
} rdsm_encoding_clone_frame;

// A heap worklist, so a deep tree can't overflow the stack. Real encodings stay within the inline frames.
typedef struct {
    rdsm_encoding_clone_frame *items;
    size_t count;
    size_t capacity;
    rdsm_encoding_clone_frame inline_items[32];
} rdsm_encoding_clone_stack;

static bool rdsm_encoding__clone_push(
    rdsm_encoding_clone_stack *stack,
    const rdsm_encoding_node_s *source,
    const rdsm_encoding_node_s **kids,
    const rdsm_encoding_node_s **slot
) {
    if (stack->count == stack->capacity) {
        size_t capacity = stack->capacity * 2;
        rdsm_encoding_clone_frame *grown = malloc(capacity * sizeof(*grown));
        if (grown == NULL)
            return false;
        memcpy(grown, stack->items, stack->count * sizeof(*grown));
        if (stack->items != stack->inline_items)
            free(stack->items);
        stack->items = grown;
        stack->capacity = capacity;
    }
    stack->items[stack->count++] = (rdsm_encoding_clone_frame){.source = source, .kids = kids, .slot = slot};
    return true;
}

static const rdsm_encoding_node_s **rdsm_encoding__clone_kids(
    rdsm_encoding_arena *arena,
    const rdsm_encoding_node_s *source
) {
    if (source->child_count == 0)
        return NULL;
    return rdsm_encoding_arena_alloc(arena, source->child_count * sizeof(*source->children));
}

rdsm_encoding_node_t rdsm_encoding_clone(rdsm_encoding_builder_t object, rdsm_encoding_node_t node) {
    rdsm_encoding_builder_state *builder = rdsm_encoding_builder_state_of(object);
    const rdsm_encoding_node_s *n = node;
    if (n->flags & RDSM_ENCODING_F_STATIC)
        return n; // static nodes are shared; every builder adopts them without copying

    rdsm_encoding_clone_stack stack;
    stack.items = stack.inline_items;
    stack.count = 0;
    stack.capacity = sizeof(stack.inline_items) / sizeof(*stack.inline_items);

    const rdsm_encoding_node_s *result = NULL;
    const rdsm_encoding_node_s **kids = rdsm_encoding__clone_kids(&builder->arena, n);
    bool ok = (kids != NULL || n->child_count == 0) && rdsm_encoding__clone_push(&stack, n, kids, &result);

    while (ok && stack.count > 0) {
        rdsm_encoding_clone_frame *frame = &stack.items[stack.count - 1];
        if (frame->next < frame->source->child_count) {
            const rdsm_encoding_node_s *child = frame->source->children[frame->next];
            const rdsm_encoding_node_s **child_slot = &frame->kids[frame->next++];
            if (child->flags & RDSM_ENCODING_F_STATIC) {
                *child_slot = child; // adopted, not copied
                continue;
            }
            // The frame pointer dies with the push; the arena's does not.
            const rdsm_encoding_node_s **child_kids = rdsm_encoding__clone_kids(&builder->arena, child);
            ok = (child_kids != NULL || child->child_count == 0) &&
                rdsm_encoding__clone_push(&stack, child, child_kids, child_slot);
            continue;
        }

        const rdsm_encoding_node_s *source = frame->source;
        uint64_t value = source->value;
        rdsm_encoding_payload_t payload = {
            .code = source->code,
            .text = (source->flags & RDSM_ENCODING_F_TEXT) ? (source->text != NULL ? source->text : "") : NULL,
            .text_length = source->text_length,
            .value = (source->flags & RDSM_ENCODING_F_VALUE) ? &value : NULL,
            .has_body = (source->flags & RDSM_ENCODING_F_BODY) != 0,
        };
        const rdsm_encoding_node_s *copy = rdsm_encoding_node_new(
            &builder->arena,
            (rdsm_encoding_kind_t)source->kind,
            &payload,
            frame->kids,
            source->child_count
        );
        if (copy == NULL) {
            ok = false;
            break;
        }
        *frame->slot = copy;
        stack.count--;
    }

    if (stack.items != stack.inline_items)
        free(stack.items);
    return ok ? result : NULL;
}
