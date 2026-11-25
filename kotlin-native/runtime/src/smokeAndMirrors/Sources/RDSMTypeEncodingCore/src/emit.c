// emit.c: re-emits a tree exactly as it has offsets, annotations, qualifiers, names, and bodies.

#include "encoding_internal.h"

typedef struct {
    char *buf;
    size_t cap;
    size_t length;
    bool failed;
    rdsm_error_t error;
} rdsm_encoding_writer;

// The first failure stands.
static void rdsm_encoding__reject(rdsm_encoding_writer *w, const char *message, int32_t code) {
    if (!w->failed) {
        w->failed = true;
        w->error = (rdsm_error_t){message, code};
    }
}

static void rdsm_encoding__put(rdsm_encoding_writer *w, char ch) {
    if (w->buf != NULL && w->length < w->cap)
        w->buf[w->length] = ch;
    w->length++;
}

static void rdsm_encoding__put_bytes(rdsm_encoding_writer *w, const char *bytes, size_t count) {
    for (size_t i = 0; i < count; i++)
        rdsm_encoding__put(w, bytes[i]);
}

static void rdsm_encoding__put_u64(rdsm_encoding_writer *w, uint64_t value) {
    char digits[20];
    size_t count = 0;
    do {
        digits[count++] = (char)('0' + value % 10);
        value /= 10;
    } while (value > 0);
    while (count > 0)
        rdsm_encoding__put(w, digits[--count]);
}

// `depth` counts as parse.c does. Raw composition can build a deeper tree than any parse, and the same limit rejects
// it here.
static void rdsm_encoding__emit(rdsm_encoding_writer *w, const rdsm_encoding_node_s *node, int depth);

static void rdsm_encoding__emit_quoted(rdsm_encoding_writer *w, const rdsm_encoding_node_s *node) {
    rdsm_encoding__put(w, '"');
    if (node->text != NULL)
        rdsm_encoding__put_bytes(w, node->text, node->text_length);
    rdsm_encoding__put(w, '"');
}

// One signature slot: the type, then its offset when carried.
static void rdsm_encoding__emit_argument(rdsm_encoding_writer *w, const rdsm_encoding_node_s *node, int depth) {
    if (node->kind != rdsm_encoding_kind_argument || node->child_count != 1) {
        rdsm_encoding__reject(w, "a signature slot must be an argument node with one child", RDSM_ERRORS_ENCODING + 22);
        return;
    }
    rdsm_encoding__emit(w, node->children[0], depth + 1);
    if (node->flags & RDSM_ENCODING_F_VALUE)
        rdsm_encoding__put_u64(w, node->value);
}

static void rdsm_encoding__emit_aggregate(
    rdsm_encoding_writer *w,
    const rdsm_encoding_node_s *node,
    char open,
    char close,
    int depth
) {
    rdsm_encoding__put(w, open);
    if (node->flags & RDSM_ENCODING_F_TEXT && node->text != NULL)
        rdsm_encoding__put_bytes(w, node->text, node->text_length);
    if (node->flags & RDSM_ENCODING_F_BODY) {
        rdsm_encoding__put(w, '=');
        for (uint32_t i = 0; i < node->child_count && !w->failed; i++) {
            const rdsm_encoding_node_s *field = node->children[i];
            if (field->kind != rdsm_encoding_kind_field || field->child_count != 1) {
                rdsm_encoding__reject(
                    w,
                    "an aggregate's body must hold field nodes with one child each",
                    RDSM_ERRORS_ENCODING + 23
                );
                return;
            }
            if (field->flags & RDSM_ENCODING_F_TEXT)
                rdsm_encoding__emit_quoted(w, field);
            rdsm_encoding__emit(w, field->children[0], depth + 1);
        }
    } else if (node->child_count != 0) {
        rdsm_encoding__reject(w, "an aggregate with children must have a body", RDSM_ERRORS_ENCODING + 24);
        return;
    }
    rdsm_encoding__put(w, close);
}

static void rdsm_encoding__emit(rdsm_encoding_writer *w, const rdsm_encoding_node_s *node, int depth) {
    if (w->failed)
        return;
    if (depth >= RDSM_ENCODING_MAX_DEPTH) {
        rdsm_encoding__reject(w, "nesting exceeds RDSM_ENCODING_MAX_DEPTH", RDSM_ERRORS_ENCODING + 25);
        return;
    }
    switch ((rdsm_encoding_kind_t)node->kind) {
    case rdsm_encoding_kind_primitive: rdsm_encoding__put(w, node->code); return;
    case rdsm_encoding_kind_object:
        rdsm_encoding__put(w, '@');
        if (node->flags & RDSM_ENCODING_F_TEXT)
            rdsm_encoding__emit_quoted(w, node);
        return;
    case rdsm_encoding_kind_block:
        rdsm_encoding__put_bytes(w, "@?", 2);
        if (node->child_count == 1) {
            rdsm_encoding__put(w, '<');
            rdsm_encoding__emit(w, node->children[0], depth + 1);
            rdsm_encoding__put(w, '>');
        } else if (node->child_count != 0) {
            rdsm_encoding__reject(w, "a block node must have at most one child", RDSM_ERRORS_ENCODING + 26);
        }
        return;
    case rdsm_encoding_kind_functionPointer: rdsm_encoding__put_bytes(w, "^?", 2); return;
    case rdsm_encoding_kind_pointer:
        if (node->child_count != 1) {
            rdsm_encoding__reject(w, "a pointer node must have one child", RDSM_ERRORS_ENCODING + 27);
            return;
        }
        rdsm_encoding__put(w, '^');
        rdsm_encoding__emit(w, node->children[0], depth + 1);
        return;
    case rdsm_encoding_kind_array:
        if (node->child_count != 1 || !(node->flags & RDSM_ENCODING_F_VALUE)) {
            rdsm_encoding__reject(w, "an array node must have one child and a count", RDSM_ERRORS_ENCODING + 28);
            return;
        }
        rdsm_encoding__put(w, '[');
        rdsm_encoding__put_u64(w, node->value);
        rdsm_encoding__emit(w, node->children[0], depth + 1);
        rdsm_encoding__put(w, ']');
        return;
    case rdsm_encoding_kind_struct: rdsm_encoding__emit_aggregate(w, node, '{', '}', depth); return;
    case rdsm_encoding_kind_union: rdsm_encoding__emit_aggregate(w, node, '(', ')', depth); return;
    case rdsm_encoding_kind_field:
        rdsm_encoding__reject(w, "a field spells only inside an aggregate body", RDSM_ERRORS_ENCODING + 29);
        return;
    case rdsm_encoding_kind_bitfield:
        if (!(node->flags & RDSM_ENCODING_F_VALUE)) {
            rdsm_encoding__reject(w, "a bitfield node must have a width", RDSM_ERRORS_ENCODING + 30);
            return;
        }
        rdsm_encoding__put(w, 'b');
        rdsm_encoding__put_u64(w, node->value);
        return;
    case rdsm_encoding_kind_qualified:
        if (node->child_count != 1 || node->code == 0) {
            rdsm_encoding__reject(w, "a qualified node must have one child and a qualifier", RDSM_ERRORS_ENCODING + 31);
            return;
        }
        rdsm_encoding__put(w, node->code);
        rdsm_encoding__emit(w, node->children[0], depth + 1);
        return;
    case rdsm_encoding_kind_atomic:
    case rdsm_encoding_kind_complex:
        if (node->child_count != 1) {
            rdsm_encoding__reject(w, "an atomic or complex node must have one child", RDSM_ERRORS_ENCODING + 32);
            return;
        }
        rdsm_encoding__put(w, node->kind == rdsm_encoding_kind_atomic ? 'A' : 'j');
        rdsm_encoding__emit(w, node->children[0], depth + 1);
        return;
    case rdsm_encoding_kind_unencoded:
        // ' ' emits its byte and an inferred dropped slot emits nothing, as clang wrote them.
        if (node->code == ' ')
            rdsm_encoding__put(w, ' ');
        return;
    case rdsm_encoding_kind_method:
        if (node->child_count < 1) {
            rdsm_encoding__reject(w, "a method node must have a return slot", RDSM_ERRORS_ENCODING + 33);
            return;
        }
        // Return slot first, then the frame size, then the arguments.
        rdsm_encoding__emit_argument(w, node->children[0], depth);
        if (node->flags & RDSM_ENCODING_F_VALUE)
            rdsm_encoding__put_u64(w, node->value);
        for (uint32_t i = 1; i < node->child_count && !w->failed; i++)
            rdsm_encoding__emit_argument(w, node->children[i], depth);
        return;
    case rdsm_encoding_kind_argument: rdsm_encoding__emit_argument(w, node, depth); return;
    case rdsm_encoding_kind_property:
        for (uint32_t i = 0; i < node->child_count && !w->failed; i++) {
            if (i > 0)
                rdsm_encoding__put(w, ',');
            rdsm_encoding__emit(w, node->children[i], depth + 1);
        }
        return;
    case rdsm_encoding_kind_attribute:
        if (node->code == 0) {
            rdsm_encoding__reject(w, "an attribute node must have an attribute byte", RDSM_ERRORS_ENCODING + 34);
            return;
        }
        rdsm_encoding__put(w, node->code);
        if (node->child_count == 1)
            rdsm_encoding__emit(w, node->children[0], depth + 1);
        else if (node->child_count != 0)
            rdsm_encoding__reject(w, "an attribute node must have at most one child", RDSM_ERRORS_ENCODING + 35);
        if (node->flags & RDSM_ENCODING_F_TEXT && node->text != NULL)
            rdsm_encoding__put_bytes(w, node->text, node->text_length);
        return;
    }
    rdsm_encoding__reject(w, "unknown node kind", RDSM_ERRORS_ENCODING + 36);
}

size_t rdsm_encoding_encode(rdsm_encoding_node_t node, char *buf, size_t cap, rdsm_error_t *error) {
    rdsm_encoding_writer writer = {.buf = buf, .cap = cap};
    rdsm_encoding__emit(&writer, node, 0);
    if (error)
        *error = writer.error;
    if (writer.failed)
        return 0;
    return writer.length;
}

bool rdsm_encoding_encodable(rdsm_encoding_node_t node, rdsm_error_t *error) {
    // The same walk with nowhere to write, so validation and emission cannot disagree.
    rdsm_encoding_writer writer = {0};
    rdsm_encoding__emit(&writer, node, 0);
    if (error)
        *error = writer.error;
    return !writer.failed;
}
