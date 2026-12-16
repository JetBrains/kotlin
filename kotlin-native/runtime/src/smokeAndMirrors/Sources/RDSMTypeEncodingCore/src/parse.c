// parse.c: recursive descent over the producer grammar. The tree records exactly what the string
// said, and the first error wins.

#include "encoding_internal.h"

typedef struct {
    const char *begin;
    const char *p;
    const char *end;
    rdsm_encoding_state *ctx;
    int depth;
    // Digits end a type only in method strings, where offsets follow types: `^24` is a dropped pointee, then an
    // offset.
    bool digit_boundary;
} rdsm_encoding_cursor;

static const char *rdsm_encoding__failure_message(rdsm_encoding_status_t status) {
    switch (status) {
    case rdsm_encoding_status_ok: break;
    case rdsm_encoding_status_errorEmpty: return "empty input under the method or property envelope";
    case rdsm_encoding_status_errorUnexpectedByte: return "a byte no production accepts here";
    case rdsm_encoding_status_errorUnterminated: return "input ended before a closing delimiter";
    case rdsm_encoding_status_errorOverflow: return "a count, width, or offset exceeds INT64_MAX";
    case rdsm_encoding_status_errorDepth: return "nesting exceeds RDSM_ENCODING_MAX_DEPTH";
    case rdsm_encoding_status_errorTrailing: return "input continues after the envelope ends";
    }
    return NULL;
}

// The first failure stands.
static const rdsm_encoding_node_s *rdsm_encoding__fail(
    rdsm_encoding_cursor *c,
    rdsm_encoding_status_t status,
    int32_t code
) {
    if (c->ctx->status == rdsm_encoding_status_ok) {
        c->ctx->status = status;
        c->ctx->error = (rdsm_error_t){rdsm_encoding__failure_message(status), code};
        c->ctx->error_offset = (size_t)(c->p - c->begin);
    }
    return NULL;
}

static char rdsm_encoding__peek(const rdsm_encoding_cursor *c) {
    return c->p < c->end ? *c->p : '\0';
}

static bool rdsm_encoding__is_digit(char ch) {
    return ch >= '0' && ch <= '9';
}

// The ceiling is INT64_MAX, since the Swift layer narrows every number to Int.
static bool rdsm_encoding__parse_number(rdsm_encoding_cursor *c, uint64_t *out) {
    uint64_t value = 0;
    if (!rdsm_encoding__is_digit(rdsm_encoding__peek(c)))
        return false;
    while (rdsm_encoding__is_digit(rdsm_encoding__peek(c))) {
        uint64_t digit = (uint64_t)(*c->p - '0');
        if (value > ((uint64_t)INT64_MAX - digit) / 10) {
            rdsm_encoding__fail(c, rdsm_encoding_status_errorOverflow, RDSM_ERRORS_ENCODING + 1);
            return false;
        }
        value = value * 10 + digit;
        c->p++;
    }
    *out = value;
    return true;
}

static bool rdsm_encoding__is_qualifier(char ch) {
    return ch == 'r' || ch == 'n' || ch == 'N' || ch == 'o' || ch == 'O' || ch == 'R' || ch == 'V';
}

// Scratch list for children, copied into the arena by rdsm_encoding_node_new.
typedef struct {
    const rdsm_encoding_node_s **items;
    size_t count;
    size_t capacity;
    const rdsm_encoding_node_s *inline_items[8];
    bool failed;
} rdsm_encoding_list;

static void rdsm_encoding__list_init(rdsm_encoding_list *list) {
    list->items = list->inline_items;
    list->count = 0;
    list->capacity = sizeof(list->inline_items) / sizeof(*list->inline_items);
    list->failed = false;
}

static void rdsm_encoding__list_append(rdsm_encoding_list *list, const rdsm_encoding_node_s *node) {
    if (list->failed)
        return;
    if (list->count == list->capacity) {
        size_t capacity = list->capacity * 2;
        const rdsm_encoding_node_s **grown = malloc(capacity * sizeof(*grown));
        if (grown == NULL) {
            list->failed = true;
            return;
        }
        memcpy(grown, list->items, list->count * sizeof(*grown));
        if (list->items != list->inline_items)
            free(list->items);
        list->items = grown;
        list->capacity = capacity;
    }
    list->items[list->count++] = node;
}

static void rdsm_encoding__list_deinit(rdsm_encoding_list *list) {
    if (list->items != list->inline_items)
        free(list->items);
}

static const rdsm_encoding_node_s *rdsm_encoding__parse_type(rdsm_encoding_cursor *c, bool in_named_body);
static const rdsm_encoding_node_s *rdsm_encoding__parse_method(rdsm_encoding_cursor *c, char terminator);

// In a names-mode body, a quote after `@` is a class annotation only if its closing quote is followed by another
// quoted name or the body's close; otherwise it starts the next field's name. Producer bodies name every field or
// none, so the body's first byte decides.
static bool rdsm_encoding__quote_is_annotation(const rdsm_encoding_cursor *c, bool in_named_body) {
    if (!in_named_body)
        return true;
    const char *scan = c->p + 1; // past the opening quote
    while (scan < c->end && *scan != '"')
        scan++;
    if (scan == c->end)
        return false; // unterminated, let the field loop report it
    scan++;
    if (scan == c->end)
        return true;
    return *scan == '"' || *scan == '}' || *scan == ')';
}

static const rdsm_encoding_node_s *rdsm_encoding__parse_aggregate(
    rdsm_encoding_cursor *c,
    char close,
    rdsm_encoding_kind_t kind
) {
    // A name runs to '=' or, unexpanded, to the closing delimiter. Braces and parens inside it nest, since C++20
    // template arguments can put aggregate literals in a record name, such as `{IoConnect<Methods{&f, &g}>=...}`.
    const char *name = c->p;
    size_t nesting = 0;
    while (c->p < c->end) {
        char ch = *c->p;
        if (ch == '{' || ch == '(') {
            nesting++;
        } else if (ch == '}' || ch == ')') {
            if (nesting > 0)
                nesting--;
            else if (ch == close)
                break;
        } else if (ch == '=' && nesting == 0) {
            break;
        }
        c->p++;
    }
    if (c->p == c->end)
        return rdsm_encoding__fail(c, rdsm_encoding_status_errorUnterminated, RDSM_ERRORS_ENCODING + 2);
    size_t name_length = (size_t)(c->p - name);

    rdsm_encoding_payload_t payload = {.text = name, .text_length = name_length};
    if (*c->p == close) {
        c->p++;
        return rdsm_encoding_node_new(&c->ctx->arena, kind, &payload, NULL, 0);
    }

    c->p++; // '='
    payload.has_body = true;
    bool names_mode = rdsm_encoding__peek(c) == '"';

    rdsm_encoding_list fields;
    rdsm_encoding__list_init(&fields);
    while (rdsm_encoding__peek(c) != close) {
        if (c->p == c->end) {
            rdsm_encoding__list_deinit(&fields);
            return rdsm_encoding__fail(c, rdsm_encoding_status_errorUnterminated, RDSM_ERRORS_ENCODING + 3);
        }
        const char *iteration_start = c->p;
        const char *field_name = NULL;
        size_t field_name_length = 0;
        bool has_name = false;
        if (rdsm_encoding__peek(c) == '"') {
            c->p++;
            field_name = c->p;
            while (c->p < c->end && *c->p != '"')
                c->p++;
            if (c->p == c->end) {
                rdsm_encoding__list_deinit(&fields);
                return rdsm_encoding__fail(c, rdsm_encoding_status_errorUnterminated, RDSM_ERRORS_ENCODING + 4);
            }
            field_name_length = (size_t)(c->p - field_name);
            c->p++;
            has_name = true; // "" is a real producer spelling: present and empty
        }
        const rdsm_encoding_node_s *type = rdsm_encoding__parse_type(c, names_mode);
        if (type == NULL) {
            rdsm_encoding__list_deinit(&fields);
            return NULL;
        }
        rdsm_encoding_payload_t field_payload = {
            .text = has_name ? (field_name_length > 0 ? field_name : "") : NULL,
            .text_length = field_name_length,
        };
        const rdsm_encoding_node_s *field =
            rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_field, &field_payload, &type, 1);
        rdsm_encoding__list_append(&fields, field);
        if (fields.failed || field == NULL) {
            rdsm_encoding__list_deinit(&fields);
            return NULL;
        }
        // A dropped-type field without a name consumes nothing; stop rather than loop.
        if (c->p == iteration_start) {
            rdsm_encoding__list_deinit(&fields);
            return rdsm_encoding__fail(c, rdsm_encoding_status_errorUnexpectedByte, RDSM_ERRORS_ENCODING + 5);
        }
    }
    c->p++; // close

    const rdsm_encoding_node_s *node =
        rdsm_encoding_node_new(&c->ctx->arena, kind, &payload, fields.items, fields.count);
    rdsm_encoding__list_deinit(&fields);
    return node;
}

// clang emits nothing for vectors, _BitInt types, and matrices, so a boundary byte in type position marks a dropped
// component: `^` before a delimiter, `[3]`, or `"scale""offset"`. It parses to the unencoded(0) leaf, which emits
// nothing back.
static bool rdsm_encoding__at_dropped_component(const rdsm_encoding_cursor *c) {
    if (c->p == c->end)
        return true;
    char ch = *c->p;
    return ch == ']' || ch == '}' || ch == ')' || ch == '"' || ch == ',' || ch == '>' ||
        (c->digit_boundary && rdsm_encoding__is_digit(ch));
}

static const rdsm_encoding_node_s *rdsm_encoding__parse_type(rdsm_encoding_cursor *c, bool in_named_body) {
    if (rdsm_encoding__at_dropped_component(c))
        return rdsm_encoding_intern_lookup(rdsm_encoding_kind_unencoded, 0);
    if (c->depth >= RDSM_ENCODING_MAX_DEPTH)
        return rdsm_encoding__fail(c, rdsm_encoding_status_errorDepth, RDSM_ERRORS_ENCODING + 6);
    c->depth++;

    const rdsm_encoding_node_s *result = NULL;
    char ch = rdsm_encoding__peek(c);

    if (rdsm_encoding__is_qualifier(ch)) {
        c->p++;
        const rdsm_encoding_node_s *inner = rdsm_encoding__parse_type(c, in_named_body);
        if (inner != NULL) {
            rdsm_encoding_payload_t payload = {.code = ch};
            result = rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_qualified, &payload, &inner, 1);
        }
    } else if (ch == '@') {
        c->p++;
        if (rdsm_encoding__peek(c) == '?') {
            c->p++;
            if (rdsm_encoding__peek(c) == '<') {
                c->p++;
                const rdsm_encoding_node_s *signature = rdsm_encoding__parse_method(c, '>');
                if (signature != NULL)
                    result = rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_block, NULL, &signature, 1);
            } else {
                result = rdsm_encoding_intern_lookup(rdsm_encoding_kind_block, 0);
            }
        } else if (rdsm_encoding__peek(c) == '"' && rdsm_encoding__quote_is_annotation(c, in_named_body)) {
            c->p++;
            const char *annotation = c->p;
            while (c->p < c->end && *c->p != '"')
                c->p++;
            if (c->p == c->end) {
                result = rdsm_encoding__fail(c, rdsm_encoding_status_errorUnterminated, RDSM_ERRORS_ENCODING + 7);
            } else {
                rdsm_encoding_payload_t payload = {
                    .text = annotation,
                    .text_length = (size_t)(c->p - annotation),
                };
                c->p++;
                result = rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_object, &payload, NULL, 0);
            }
        } else {
            result = rdsm_encoding_intern_lookup(rdsm_encoding_kind_object, 0);
        }
    } else if (ch == '^') {
        c->p++;
        if (rdsm_encoding__peek(c) == '?') {
            // clang spells every function pointer this way; the signature is never carried.
            c->p++;
            result = rdsm_encoding_intern_lookup(rdsm_encoding_kind_functionPointer, 0);
        } else {
            const rdsm_encoding_node_s *pointee = rdsm_encoding__parse_type(c, false);
            if (pointee != NULL)
                result = rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_pointer, NULL, &pointee, 1);
        }
    } else if (ch == '[') {
        c->p++;
        uint64_t count = 0;
        if (!rdsm_encoding__parse_number(c, &count)) {
            result = rdsm_encoding__fail(c, rdsm_encoding_status_errorUnexpectedByte, RDSM_ERRORS_ENCODING + 8);
        } else {
            const rdsm_encoding_node_s *element = rdsm_encoding__parse_type(c, false);
            if (element != NULL) {
                if (rdsm_encoding__peek(c) != ']') {
                    result = rdsm_encoding__fail(c, rdsm_encoding_status_errorUnterminated, RDSM_ERRORS_ENCODING + 9);
                } else {
                    c->p++;
                    rdsm_encoding_payload_t payload = {.value = &count};
                    result = rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_array, &payload, &element, 1);
                }
            }
        }
    } else if (ch == '{') {
        c->p++;
        result = rdsm_encoding__parse_aggregate(c, '}', rdsm_encoding_kind_struct);
    } else if (ch == '(') {
        c->p++;
        result = rdsm_encoding__parse_aggregate(c, ')', rdsm_encoding_kind_union);
    } else if (ch == 'b') {
        c->p++;
        uint64_t width = 0;
        if (!rdsm_encoding__parse_number(c, &width)) {
            result = rdsm_encoding__fail(c, rdsm_encoding_status_errorUnexpectedByte, RDSM_ERRORS_ENCODING + 10);
        } else {
            rdsm_encoding_payload_t payload = {.value = &width};
            result = rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_bitfield, &payload, NULL, 0);
        }
    } else if (ch == 'A') {
        c->p++;
        const rdsm_encoding_node_s *inner = rdsm_encoding__parse_type(c, in_named_body);
        if (inner != NULL)
            result = rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_atomic, NULL, &inner, 1);
    } else if (ch == 'j') {
        c->p++;
        const rdsm_encoding_node_s *inner = rdsm_encoding__parse_type(c, in_named_body);
        if (inner != NULL)
            result = rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_complex, NULL, &inner, 1);
    } else if (ch == ' ') {
        // clang's literal spelling for a builtin it cannot encode, such as _Float16.
        c->p++;
        result = rdsm_encoding_intern_lookup(rdsm_encoding_kind_unencoded, ' ');
    } else {
        const rdsm_encoding_node_s *interned = rdsm_encoding_intern_lookup(rdsm_encoding_kind_primitive, ch);
        if (interned != NULL) {
            c->p++;
            result = interned;
        } else {
            result = c->p == c->end
                ? rdsm_encoding__fail(c, rdsm_encoding_status_errorUnterminated, RDSM_ERRORS_ENCODING + 11)
                : rdsm_encoding__fail(c, rdsm_encoding_status_errorUnexpectedByte, RDSM_ERRORS_ENCODING + 12);
        }
    }

    c->depth--;
    return result;
}

// A slot: a qualified type, then an optional offset. A digit in type position is a dropped component; digits merged
// into a preceding offset stay as the string said.
static const rdsm_encoding_node_s *rdsm_encoding__parse_argument(rdsm_encoding_cursor *c) {
    const char *start = c->p;
    const rdsm_encoding_node_s *type = NULL;
    if (rdsm_encoding__is_digit(rdsm_encoding__peek(c)))
        type = rdsm_encoding_intern_lookup(rdsm_encoding_kind_unencoded, 0);
    else
        type = rdsm_encoding__parse_type(c, false);
    if (type == NULL)
        return NULL;

    uint64_t offset = 0;
    bool has_offset = false;
    if (rdsm_encoding__is_digit(rdsm_encoding__peek(c))) {
        if (!rdsm_encoding__parse_number(c, &offset))
            return NULL;
        has_offset = true;
    } else if (c->ctx->status != rdsm_encoding_status_ok) {
        return NULL;
    }

    // An argument that consumed nothing is malformed; stop rather than loop.
    if (c->p == start)
        return rdsm_encoding__fail(c, rdsm_encoding_status_errorUnexpectedByte, RDSM_ERRORS_ENCODING + 13);

    rdsm_encoding_payload_t payload = {.value = has_offset ? &offset : NULL};
    return rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_argument, &payload, &type, 1);
}

static const rdsm_encoding_node_s *rdsm_encoding__parse_method(rdsm_encoding_cursor *c, char terminator) {
    if (c->depth >= RDSM_ENCODING_MAX_DEPTH)
        return rdsm_encoding__fail(c, rdsm_encoding_status_errorDepth, RDSM_ERRORS_ENCODING + 14);
    c->depth++;
    bool saved_digit_boundary = c->digit_boundary;
    c->digit_boundary = true; // offsets follow types in this grammar

    const rdsm_encoding_node_s *result = NULL;
    rdsm_encoding_list arguments;
    rdsm_encoding__list_init(&arguments);

    // The return slot's number is the frame size, not an offset.
    const rdsm_encoding_node_s *return_type = NULL;
    if (rdsm_encoding__is_digit(rdsm_encoding__peek(c)))
        return_type = rdsm_encoding_intern_lookup(rdsm_encoding_kind_unencoded, 0);
    else
        return_type = rdsm_encoding__parse_type(c, false);

    if (return_type != NULL) {
        const rdsm_encoding_node_s *return_argument =
            rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_argument, NULL, &return_type, 1);
        rdsm_encoding__list_append(&arguments, return_argument);

        uint64_t frame = 0;
        bool has_frame = false;
        if (rdsm_encoding__is_digit(rdsm_encoding__peek(c)))
            has_frame = rdsm_encoding__parse_number(c, &frame);

        bool ok = !arguments.failed && return_argument != NULL && c->ctx->status == rdsm_encoding_status_ok;
        while (ok && c->p < c->end && rdsm_encoding__peek(c) != terminator) {
            const rdsm_encoding_node_s *argument = rdsm_encoding__parse_argument(c);
            if (argument == NULL) {
                ok = false;
                break;
            }
            rdsm_encoding__list_append(&arguments, argument);
            ok = !arguments.failed;
        }

        if (ok && terminator != '\0') {
            if (rdsm_encoding__peek(c) == terminator)
                c->p++;
            else {
                rdsm_encoding__fail(c, rdsm_encoding_status_errorUnterminated, RDSM_ERRORS_ENCODING + 15);
                ok = false;
            }
        }

        if (ok) {
            rdsm_encoding_payload_t payload = {.value = has_frame ? &frame : NULL};
            result = rdsm_encoding_node_new(
                &c->ctx->arena,
                rdsm_encoding_kind_method,
                &payload,
                arguments.items,
                arguments.count
            );
        }
    }

    rdsm_encoding__list_deinit(&arguments);
    c->digit_boundary = saved_digit_boundary;
    c->depth--;
    return result;
}

// Comma-separated attributes, each with a leading code byte. Only `T` has a type; any other code, known or not,
// has text, since the runtime keeps adding attributes.
static const rdsm_encoding_node_s *rdsm_encoding__parse_property(rdsm_encoding_cursor *c) {
    rdsm_encoding_list attributes;
    rdsm_encoding__list_init(&attributes);

    bool ok = true;
    while (ok) {
        if (c->p == c->end) {
            rdsm_encoding__fail(c, rdsm_encoding_status_errorUnexpectedByte, RDSM_ERRORS_ENCODING + 16);
            ok = false;
            break;
        }
        char code = *c->p++;
        if (code == ',') {
            c->p--;
            rdsm_encoding__fail(c, rdsm_encoding_status_errorUnexpectedByte, RDSM_ERRORS_ENCODING + 17);
            ok = false;
            break;
        }
        const rdsm_encoding_node_s *attribute = NULL;
        // `t`, the old-style encoding, is documented but emitted by no shipped clang; it stays opaque text.
        if (code == 'T') {
            const rdsm_encoding_node_s *type = rdsm_encoding__parse_type(c, false);
            if (type == NULL) {
                ok = false;
            } else {
                rdsm_encoding_payload_t payload = {.code = code};
                attribute = rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_attribute, &payload, &type, 1);
            }
        } else {
            const char *value = c->p;
            while (c->p < c->end && *c->p != ',')
                c->p++;
            size_t value_length = (size_t)(c->p - value);
            rdsm_encoding_payload_t payload = {
                .code = code,
                .text = value_length > 0 ? value : NULL,
                .text_length = value_length,
            };
            attribute = rdsm_encoding_node_new(&c->ctx->arena, rdsm_encoding_kind_attribute, &payload, NULL, 0);
        }
        if (!ok)
            break;
        rdsm_encoding__list_append(&attributes, attribute);
        if (attributes.failed || attribute == NULL) {
            ok = false;
            break;
        }
        if (c->p == c->end)
            break;
        if (rdsm_encoding__peek(c) == ',') {
            c->p++;
            continue;
        }
        // A T-type ended before the next comma: leftover bytes.
        rdsm_encoding__fail(c, rdsm_encoding_status_errorTrailing, RDSM_ERRORS_ENCODING + 18);
        ok = false;
    }

    const rdsm_encoding_node_s *result = NULL;
    if (ok)
        result = rdsm_encoding_node_new(
            &c->ctx->arena,
            rdsm_encoding_kind_property,
            NULL,
            attributes.items,
            attributes.count
        );
    rdsm_encoding__list_deinit(&attributes);
    return result;
}

rdsm_encoding_t rdsm_encoding_parse(const char *text, size_t length, rdsm_encoding_envelope_t envelope) {
    rdsm_encoding_state *ctx = NULL;
    rdsm_encoding_t object = rdsm_encoding_create(&ctx);
    if (object == NULL)
        return NULL;

    rdsm_encoding_cursor cursor = {.begin = text, .p = text, .end = text + length, .ctx = ctx};

    // clang writes "" for a type it cannot encode, so under the type envelope it is the unencoded root. The other
    // envelopes have no empty production.
    if (length == 0 && envelope != rdsm_encoding_envelope_type) {
        rdsm_encoding__fail(&cursor, rdsm_encoding_status_errorEmpty, RDSM_ERRORS_ENCODING + 19);
        return object;
    }

    const rdsm_encoding_node_s *root = NULL;
    switch (envelope) {
    case rdsm_encoding_envelope_type: root = rdsm_encoding__parse_type(&cursor, false); break;
    case rdsm_encoding_envelope_method: root = rdsm_encoding__parse_method(&cursor, '\0'); break;
    case rdsm_encoding_envelope_property: root = rdsm_encoding__parse_property(&cursor); break;
    }

    if (root == NULL) {
        if (ctx->status == rdsm_encoding_status_ok) {
            ctx->status = rdsm_encoding_status_errorUnexpectedByte;
            ctx->error = (rdsm_error_t){"the parser ran out of memory", RDSM_ERRORS_ENCODING + 21};
        }
        return object;
    }
    if (cursor.p != cursor.end) {
        rdsm_encoding__fail(&cursor, rdsm_encoding_status_errorTrailing, RDSM_ERRORS_ENCODING + 20);
        return object;
    }
    ctx->root = root;
    return object;
}
