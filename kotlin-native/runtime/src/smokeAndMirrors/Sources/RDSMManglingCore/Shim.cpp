// Shim.cpp: the only file that touches the vendored demangler's C++ API.

#include "rdsm/mangling.h"

// The vendored headers' warnings are silenced, as in compile/; this file's stay on.
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Weverything"
#include "swift/Demangling/Demangle.h"
#include "swift/Demangling/Demangler.h"
#pragma clang diagnostic pop

#include <cstring>
#include <string>

#include <rdsm/internal.h>
#include <rdsm/object.hpp>

using namespace swift::Demangle;

/// The state of an rdsm_mangling_t object (rdsm/object.hpp).
struct Mangling {
    // Owned copy of the input; the demangler's nodes hold StringRefs into it.
    std::string text;
    // Context owns the Demangler and, transitively, every node it produced.
    Context context;
    // Only the resolving type parse owns this, since Context offers no way to pass a resolver.
    Demangler *resolvingDemangler = nullptr;
    NodePointer root = nullptr;

    ~Mangling() { delete resolvingDemangler; }
};

static Mangling *mangling(rdsm_mangling_t object) {
    return rdsm::stateOf<Mangling>(object);
}

/// Turns the remanglers' shape asserts into errors. A release build compiles those asserts out, and this member too.
static void disableAssertions([[maybe_unused]] NodeFactory& factory) {
#ifndef NDEBUG
    factory.disableAssertionsForUnitTest = true;
#endif
}

static NodePointer node(rdsm_mangling_node_t n);
static NodePointer cloneNode(Demangler& dem, NodePointer p);

static void report(rdsm_error_t *error, const char *message, int32_t code) {
    if (error)
        *error = {message, code};
}

static rdsm_mangling_t parse(const char *text, size_t length, bool asType, rdsm_error_t *error) {
    report(error, nullptr, 0);
    if (!text) {
        report(error, "the text must not be null", RDSM_ERRORS_MANGLING + 1);
        return nullptr;
    }
    auto object = static_cast<rdsm_mangling_t>(rdsm::newObject<Mangling>());
    Mangling *ctx = mangling(object);
    ctx->text.assign(text, length);
    llvm::StringRef ref(ctx->text.data(), ctx->text.size());
    ctx->root = asType ? ctx->context.demangleTypeAsNode(ref) : ctx->context.demangleSymbolAsNode(ref);
    if (!ctx->root) {
        if (asType)
            report(error, "the text is not a valid type mangling", RDSM_ERRORS_MANGLING + 2);
        else
            report(error, "the text is not a valid symbol mangling", RDSM_ERRORS_MANGLING + 3);
        rdsm_release(object);
        return nullptr;
    }
    return object;
}

rdsm_mangling_t rdsm_mangling_parse_symbol(const char *text, size_t length, rdsm_error_t *error) {
    return parse(text, length, /*asType=*/false, error);
}

rdsm_mangling_t rdsm_mangling_parse_type(const char *text, size_t length, rdsm_error_t *error) {
    return parse(text, length, /*asType=*/true, error);
}

rdsm_mangling_t rdsm_mangling_parse_type_resolving(
    const char *text,
    size_t length,
    rdsm_mangling_resolver_t resolver,
    void *context,
    rdsm_error_t *error
) {
    report(error, nullptr, 0);
    if (!text || !resolver) {
        report(error, "the text and the resolver must not be null", RDSM_ERRORS_MANGLING + 4);
        return nullptr;
    }
    auto object = static_cast<rdsm_mangling_t>(rdsm::newObject<Mangling>());
    Mangling *ctx = mangling(object);
    // Parse in place: a symbolic reference's offset is relative to its bytes' real address. The caller keeps them
    // alive.
    ctx->resolvingDemangler = new Demangler;
    Demangler& dem = *ctx->resolvingDemangler;
    llvm::StringRef ref(text, length);

    // The resolver's subtree is cloned into this arena, and a bare root gets the Type wrapper a demangled type
    // has, since the engine registers the splice as a substitution and pops it in type position.
    auto trampoline =
        [&](SymbolicReferenceKind kind, Directness directness, int32_t offset, const void *base) -> NodePointer {
        rdsm_mangling_node_t resolved = resolver(
            context,
            static_cast<rdsm_mangling_symbolic_kind_t>(kind),
            directness == Directness::Indirect,
            offset,
            base
        );
        if (!resolved)
            return nullptr;
        NodePointer spliced = cloneNode(dem, node(resolved));
        if (spliced->getKind() != Node::Kind::Type) {
            NodePointer wrapped = dem.createNode(Node::Kind::Type);
            wrapped->addChild(spliced, dem);
            spliced = wrapped;
        }
        return spliced;
    };

    ctx->root = dem.demangleType(ref, trampoline);
    if (!ctx->root) {
        report(
            error,
            "the text is not a valid type mangling, or the resolver rejected a symbolic reference",
            RDSM_ERRORS_MANGLING + 5
        );
        rdsm_release(object);
        return nullptr;
    }
    return object;
}

rdsm_mangling_node_t rdsm_mangling_root(rdsm_mangling_t object) {
    Mangling *ctx = mangling(object);
    return ctx ? ctx->root : nullptr;
}

static NodePointer node(rdsm_mangling_node_t n) {
    return static_cast<NodePointer>(const_cast<void *>(n));
}

// Fails the build, naming the kind, if rdsm/mangling_kinds.h stops mirroring the vendored def case for case.
#define NODE(ID)                                                                       \
    static_assert(                                                                     \
        static_cast<int>(Node::Kind::ID) == static_cast<int>(rdsm_mangling_kind_##ID), \
        "rdsm/mangling_kinds.h out of sync with DemangleNodes.def: " #ID               \
    );
#include "swift/Demangling/DemangleNodes.def"

// The same guard for SymbolicReferenceKind.
#define SYMBOLIC(ID, C_ID)                                                     \
    static_assert(                                                             \
        static_cast<int>(SymbolicReferenceKind::ID) == static_cast<int>(C_ID), \
        "rdsm_mangling_symbolic_kind_t out of sync with Demangler.h: " #ID     \
    );
SYMBOLIC(Context, rdsm_mangling_symbolic_kind_context)
SYMBOLIC(AccessorFunctionReference, rdsm_mangling_symbolic_kind_accessor_function)
SYMBOLIC(UniqueExtendedExistentialTypeShape, rdsm_mangling_symbolic_kind_unique_extended_existential_shape)
SYMBOLIC(NonUniqueExtendedExistentialTypeShape, rdsm_mangling_symbolic_kind_nonunique_extended_existential_shape)
SYMBOLIC(ObjectiveCProtocol, rdsm_mangling_symbolic_kind_objc_protocol)
#undef SYMBOLIC

rdsm_mangling_kind_t rdsm_mangling_node_kind(rdsm_mangling_node_t n) {
    return static_cast<rdsm_mangling_kind_t>(node(n)->getKind());
}

size_t rdsm_mangling_num_children(rdsm_mangling_node_t n) {
    return node(n)->getNumChildren();
}

rdsm_mangling_node_t rdsm_mangling_child(rdsm_mangling_node_t n, size_t index) {
    NodePointer p = node(n);
    return index < p->getNumChildren() ? p->getChild(index) : nullptr;
}

bool rdsm_mangling_has_text(rdsm_mangling_node_t n) {
    return node(n)->hasText();
}

const char *rdsm_mangling_node_text(rdsm_mangling_node_t n, size_t *out_length) {
    NodePointer p = node(n);
    if (!p->hasText()) {
        if (out_length)
            *out_length = 0;
        return nullptr;
    }
    llvm::StringRef text = p->getText();
    if (out_length)
        *out_length = text.size();
    // An empty StringRef may hold a null pointer, which would read as no text at all.
    return text.data() ? text.data() : "";
}

bool rdsm_mangling_has_index(rdsm_mangling_node_t n) {
    return node(n)->hasIndex();
}

uint64_t rdsm_mangling_node_index(rdsm_mangling_node_t n) {
    return node(n)->getIndex();
}

static size_t copyOut(const std::string& s, char *buf, size_t cap) {
    if (s.empty())
        return 0;
    if (buf && cap)
        std::memcpy(buf, s.data(), s.size() < cap ? s.size() : cap);
    return s.size();
}

size_t rdsm_mangling_remangle(rdsm_mangling_node_t n, char *buf, size_t cap, rdsm_error_t *error) {
    report(error, nullptr, 0);
    // Raw composition reaches shapes the grammar cannot spell, so asserts become errors and such a tree returns 0.
    // A symbolic placeholder resolves to an AssociatedType sentinel, whose mangler errors without touching it.
    NodeFactory factory;
    disableAssertions(factory);
    auto result = mangleNode(
        node(n),
        [&factory](SymbolicReferenceKind, const void *) -> NodePointer {
            return factory.createNode(Node::Kind::AssociatedType);
        },
        factory
    );
    if (!result.isSuccess()) {
        report(error, "the grammar cannot spell this tree", RDSM_ERRORS_MANGLING + 6);
        return 0;
    }
    return copyOut(result.result().str(), buf, cap);
}

size_t rdsm_mangling_remangle_old(rdsm_mangling_node_t n, char *buf, size_t cap, rdsm_error_t *error) {
    report(error, nullptr, 0);
    NodeFactory factory;
    disableAssertions(factory);
    auto result = mangleNodeOld(node(n), factory);
    if (!result.isSuccess()) {
        report(error, "the old grammar cannot spell this tree", RDSM_ERRORS_MANGLING + 7);
        return 0;
    }
    return copyOut(result.result().str(), buf, cap);
}

size_t rdsm_mangling_print(rdsm_mangling_node_t n, uint32_t options, char *buf, size_t cap) {
    DemangleOptions opts =
        (options & RDSM_MANGLING_PRINT_SIMPLIFIED) ? DemangleOptions::SimplifiedUIDemangleOptions() : DemangleOptions();
    if (options & RDSM_MANGLING_PRINT_SYNTHESIZE_SUGAR)
        opts.SynthesizeSugarOnTypes = true;
    return copyOut(nodeToString(node(n), opts), buf, cap);
}

static const char *const kindNames[] = {
#define NODE(ID) #ID,
#include "swift/Demangling/DemangleNodes.def"
};

// Also catches a header case the def no longer has.
static_assert(
    sizeof(kindNames) / sizeof(kindNames[0]) == RDSM_MANGLING_KIND_COUNT,
    "RDSM_MANGLING_KIND_COUNT out of sync with DemangleNodes.def"
);

const char *rdsm_mangling_kind_name(rdsm_mangling_kind_t kind) {
    unsigned index = static_cast<unsigned>(kind);
    return index < RDSM_MANGLING_KIND_COUNT ? kindNames[index] : nullptr;
}

size_t rdsm_mangling_remangle_objc(rdsm_mangling_node_t n, char *buf, size_t cap, rdsm_error_t *error) {
    report(error, nullptr, 0);
    // Not mangleNodeAsObjcCString, which always appends the protocol `_` (MetadataLookup.cpp createProtocolDecl).
    // The compiler's rule, ASTMangler::mangleObjCRuntimeName, appends it for protocols only.
    NodePointer p = node(n);
    while (p && p->getKind() == Node::Kind::Type && p->getNumChildren() == 1)
        p = p->getFirstChild();
    if (!p) {
        report(error, "the tree has no node to name", RDSM_ERRORS_MANGLING + 8);
        return 0;
    }
    bool isProtocol = p->getKind() == Node::Kind::Protocol;
    if (!isProtocol && p->getKind() != Node::Kind::Class) {
        report(error, "only a class or a protocol has an Objective-C runtime name", RDSM_ERRORS_MANGLING + 9);
        return 0;
    }

    NodeFactory factory;
    disableAssertions(factory);
    auto result = mangleNodeOld(p, factory);
    if (!result.isSuccess()) {
        report(error, "the old grammar cannot spell this class or protocol", RDSM_ERRORS_MANGLING + 10);
        return 0;
    }
    std::string name = "_Tt" + result.result().str();
    if (isProtocol)
        name += '_';
    return copyOut(name, buf, cap);
}

// The one-shot nominal composers use no type from this module, so a C++ file that cannot import it can declare them
// locally. `kind` is the mangling letter: 'C', 'V', 'O', or 'P'.
static NodePointer composedNominal(
    Demangler& dem,
    const char *module,
    size_t moduleLen,
    const char *name,
    size_t nameLen,
    char kind
) {
    Node::Kind nominalKind;
    switch (kind) {
    case 'C': nominalKind = Node::Kind::Class; break;
    case 'V': nominalKind = Node::Kind::Structure; break;
    case 'O': nominalKind = Node::Kind::Enum; break;
    case 'P': nominalKind = Node::Kind::Protocol; break;
    default: return nullptr;
    }
    if (!module || !name)
        return nullptr;
    NodePointer nominal = dem.createNode(nominalKind);
    nominal->addChild(dem.createNode(Node::Kind::Module, llvm::StringRef(module, moduleLen)), dem);
    nominal->addChild(dem.createNode(Node::Kind::Identifier, llvm::StringRef(name, nameLen)), dem);
    return nominal;
}

size_t rdsm_mangling_compose_nominal(
    const char *module,
    size_t module_len,
    const char *name,
    size_t name_len,
    char kind,
    char *buf,
    size_t cap,
    rdsm_error_t *error
) {
    Demangler dem;
    NodePointer nominal = composedNominal(dem, module, module_len, name, name_len, kind);
    if (!nominal) {
        report(
            error,
            "the module and the name must not be null, and the kind must be C, V, O, or P",
            RDSM_ERRORS_MANGLING + 11
        );
        return 0;
    }
    return rdsm_mangling_remangle(nominal, buf, cap, error);
}

size_t rdsm_mangling_compose_nominal_objc(
    const char *module,
    size_t module_len,
    const char *name,
    size_t name_len,
    char *buf,
    size_t cap,
    rdsm_error_t *error
) {
    Demangler dem;
    NodePointer nominal = composedNominal(dem, module, module_len, name, name_len, 'C');
    if (!nominal) {
        report(error, "the module and the name must not be null", RDSM_ERRORS_MANGLING + 12);
        return 0;
    }
    return rdsm_mangling_remangle_objc(nominal, buf, cap, error);
}

// A nested nominal, shaped as compiled: each nominal's first child is its parent context, its second the name.
static NodePointer composedNominalChain(
    Demangler& dem,
    const char *module,
    size_t moduleLen,
    const char *const *names,
    const char *kinds,
    size_t depth
) {
    if (!module || !names || !kinds || depth == 0)
        return nullptr;
    NodePointer context = dem.createNode(Node::Kind::Module, llvm::StringRef(module, moduleLen));
    for (size_t i = 0; i < depth; ++i) {
        Node::Kind nominalKind;
        switch (kinds[i]) {
        case 'C': nominalKind = Node::Kind::Class; break;
        case 'V': nominalKind = Node::Kind::Structure; break;
        case 'O': nominalKind = Node::Kind::Enum; break;
        case 'P': nominalKind = Node::Kind::Protocol; break;
        default: return nullptr;
        }
        if (!names[i])
            return nullptr;
        NodePointer nominal = dem.createNode(nominalKind);
        nominal->addChild(context, dem);
        nominal->addChild(dem.createNode(Node::Kind::Identifier, llvm::StringRef(names[i])), dem);
        context = nominal;
    }
    return context;
}

size_t rdsm_mangling_compose_nominal_nested(
    const char *module,
    size_t module_len,
    const char *const *names,
    const char *kinds,
    size_t depth,
    char *buf,
    size_t cap,
    rdsm_error_t *error
) {
    Demangler dem;
    NodePointer nominal = composedNominalChain(dem, module, module_len, names, kinds, depth);
    if (!nominal) {
        report(
            error,
            "the module and every name must not be null, and each kind must be C, V, O, or P",
            RDSM_ERRORS_MANGLING + 13
        );
        return 0;
    }
    return rdsm_mangling_remangle(nominal, buf, cap, error);
}

size_t rdsm_mangling_compose_nominal_nested_objc(
    const char *module,
    size_t module_len,
    const char *const *names,
    const char *kinds,
    size_t depth,
    char *buf,
    size_t cap,
    rdsm_error_t *error
) {
    Demangler dem;
    NodePointer nominal = composedNominalChain(dem, module, module_len, names, kinds, depth);
    if (!nominal) {
        report(
            error,
            "the module and every name must not be null, and each kind must be C, V, O, or P",
            RDSM_ERRORS_MANGLING + 14
        );
        return 0;
    }
    return rdsm_mangling_remangle_objc(nominal, buf, cap, error);
}

/// The state of an rdsm_mangling_builder_t object (rdsm/object.hpp).
struct ManglingBuilder {
    // Both the node arena and the graft parser: demangleType restores parse state without clearing the arena.
    Demangler dem;
};

static Demangler& arena(rdsm_mangling_builder_t builder) {
    return rdsm::stateOf<ManglingBuilder>(builder)->dem;
}

rdsm_mangling_builder_t rdsm_mangling_builder_create(void) {
    return static_cast<rdsm_mangling_builder_t>(rdsm::newObject<ManglingBuilder>());
}

rdsm_mangling_node_t rdsm_mangling_builder_make(rdsm_mangling_builder_t builder, rdsm_mangling_kind_t kind) {
    return arena(builder).createNode(static_cast<Node::Kind>(kind));
}

rdsm_mangling_node_t rdsm_mangling_builder_make_text(
    rdsm_mangling_builder_t builder,
    rdsm_mangling_kind_t kind,
    const char *text,
    size_t length
) {
    return arena(builder).createNode(static_cast<Node::Kind>(kind), llvm::StringRef(text, length));
}

rdsm_mangling_node_t rdsm_mangling_builder_make_index(
    rdsm_mangling_builder_t builder,
    rdsm_mangling_kind_t kind,
    uint64_t index
) {
    return arena(builder).createNode(static_cast<Node::Kind>(kind), static_cast<Node::IndexType>(index));
}

void rdsm_mangling_builder_add_child(
    rdsm_mangling_builder_t builder,
    rdsm_mangling_node_t parent,
    rdsm_mangling_node_t child
) {
    node(parent)->addChild(node(child), arena(builder));
}

rdsm_mangling_node_t rdsm_mangling_builder_graft_type(
    rdsm_mangling_builder_t builder,
    const char *text,
    size_t length,
    rdsm_error_t *error
) {
    report(error, nullptr, 0);
    NodePointer grafted = arena(builder).demangleType(llvm::StringRef(text, length));
    if (!grafted)
        report(error, "the text is not a valid type mangling", RDSM_ERRORS_MANGLING + 15);
    return grafted;
}

// createNode(K, StringRef) copies the text, so a clone never borrows the source tree's storage.
static NodePointer cloneNode(Demangler& dem, NodePointer p) {
    NodePointer copy;
    if (p->hasText())
        copy = dem.createNode(p->getKind(), p->getText());
    else if (p->hasIndex())
        copy = dem.createNode(p->getKind(), static_cast<Node::IndexType>(p->getIndex()));
    else
        copy = dem.createNode(p->getKind());
    for (size_t i = 0, n = p->getNumChildren(); i < n; ++i)
        copy->addChild(cloneNode(dem, p->getChild(i)), dem);
    return copy;
}

rdsm_mangling_node_t rdsm_mangling_builder_clone(rdsm_mangling_builder_t builder, rdsm_mangling_node_t n) {
    return cloneNode(arena(builder), node(n));
}

// The Swift layer's per-thread composition scope, uninterpreted here.
static thread_local void *scopedArena = nullptr;

void *rdsm_mangling_scope_get(void) {
    return scopedArena;
}

void rdsm_mangling_scope_set(void *arena) {
    scopedArena = arena;
}

bool rdsm_mangling_is_swift_symbol(const char *text, size_t length) {
    return isSwiftSymbol(llvm::StringRef(text, length));
}

size_t rdsm_mangling_prefix_length(const char *text, size_t length) {
    int n = getManglingPrefixLength(llvm::StringRef(text, length));
    return n < 0 ? 0 : static_cast<size_t>(n);
}
