#if defined(__LP64__)

#include "Fabricating/FabricatedModule.h"
#include "rdsm/error.h"
#include "rdsm/internal.h"

#include "Reflecting/AbiReaders.h" // contextDescribe: the chain walk (nesting)
#include "Util/VendoredABI.h"

#include <dlfcn.h>
#include <mutex>
#include <tuple>
#include <vector>

using namespace swift;

namespace rdsm {

namespace swiftrt {
// MetadataLookup.cpp. Only global, non-generic names are probed, so the context and arguments are null.
extern "C" SWIFT_CC(swift) const Metadata *swift_getTypeByMangledNameInContext(
    const char *typeNameStart,
    size_t typeNameLength,
    const void *context,
    const void *const *genericArgs
);
} // namespace swiftrt

namespace {

// TargetModuleContextDescriptor: Flags, Parent, Name.
struct RawModuleDescriptor {
    uint32_t flags;
    int32_t parent; // RI, direct-mode null (top-level: no parent)
    int32_t name;   // RD -> allocator C string
};
static_assert(sizeof(RawModuleDescriptor) == 12, "module descriptor is 12 bytes");

// From rdsm/mangling.h, declared here because a non-modular C++ compile cannot import that module.
extern "C" size_t rdsm_mangling_compose_nominal(
    const char *module,
    size_t module_len,
    const char *name,
    size_t name_len,
    char kind,
    char *buf,
    size_t cap,
    rdsm_error_t *error
);
extern "C" size_t rdsm_mangling_compose_nominal_objc(
    const char *module,
    size_t module_len,
    const char *name,
    size_t name_len,
    char *buf,
    size_t cap,
    rdsm_error_t *error
);
extern "C" size_t rdsm_mangling_compose_nominal_nested(
    const char *module,
    size_t module_len,
    const char *const *names,
    const char *kinds,
    size_t depth,
    char *buf,
    size_t cap,
    rdsm_error_t *error
);
extern "C" size_t rdsm_mangling_compose_nominal_nested_objc(
    const char *module,
    size_t module_len,
    const char *const *names,
    const char *kinds,
    size_t depth,
    char *buf,
    size_t cap,
    rdsm_error_t *error
);

template <typename Fill> std::string spelled(Fill fill) {
    std::string result;
    if (size_t needed = fill(nullptr, size_t{0})) {
        result.resize(needed);
        fill(result.data(), needed);
    }
    return result;
}

} // namespace

const void *fabricatedModuleDescriptor(Allocator& allocator, std::string_view name) {
    static std::mutex cacheMutex;
    static std::vector<std::tuple<Allocator *, std::string, const void *>> cache;
    std::lock_guard<std::mutex> lock(cacheMutex);
    for (const auto& entry : cache)
        if (std::get<0>(entry) == &allocator && std::get<1>(entry) == name)
            return std::get<2>(entry);

    auto *mod = allocator.emit<RawModuleDescriptor>();

    ContextDescriptorFlags flags(
        ContextDescriptorKind::Module,
        /*isGeneric*/ false,
        /*isUnique*/ false,
        /*hasInvertibleProtocols*/ false,
        /*kindSpecificFlags*/ 0
    );
    mod->flags = flags.getIntValue();
    mod->parent = 0;

    const char *nameCStr = allocator.emitCString(name);
    mod->name = Allocator::relativeDirect(&mod->name, nameCStr);

    cache.emplace_back(&allocator, std::string(name), mod);
    return mod;
}

const char *moduleOrCaller(const char *module, const void *callerAddress) {
    return (module && module[0] != '\0') ? module : defaultModuleName(callerAddress);
}

const char *defaultModuleName(const void *addressInImage) {
    if (!addressInImage)
        return kFallbackModuleName;

    static std::mutex cacheMutex;
    static std::vector<std::pair<const void *, const char *>> cache;

    Dl_info info{};
    if (dladdr(addressInImage, &info) == 0 || !info.dli_fname || !info.dli_fbase)
        return kFallbackModuleName;

    std::lock_guard<std::mutex> lock(cacheMutex);
    for (const auto& entry : cache)
        if (entry.first == info.dli_fbase)
            return entry.second;

    // The basename without its extension, sanitized to an identifier. A heuristic: callers who care pass a module.
    std::string_view path = info.dli_fname;
    if (auto slash = path.find_last_of('/'); slash != std::string_view::npos)
        path = path.substr(slash + 1);
    if (auto dot = path.find_last_of('.'); dot != std::string_view::npos && dot > 0)
        path = path.substr(0, dot);

    std::string derived;
    derived.reserve(path.size());
    for (char c : path) {
        bool identifierish = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_';
        derived.push_back(identifierish ? c : '_');
    }
    if (derived.empty())
        return kFallbackModuleName;

    char *immortal = new char[derived.size() + 1];
    __builtin_memcpy(immortal, derived.c_str(), derived.size() + 1);
    cache.emplace_back(info.dli_fbase, immortal);
    return immortal;
}

std::string objcClassName(std::string_view module, std::string_view name) {
    return spelled([&](char *buf, size_t cap) {
        return rdsm_mangling_compose_nominal_objc(
            module.data(),
            module.size(),
            name.data(),
            name.size(),
            buf,
            cap,
            nullptr
        );
    });
}

std::string mangledTypeName(std::string_view module, std::string_view name, char kind) {
    return spelled([&](char *buf, size_t cap) {
        return rdsm_mangling_compose_nominal(
            module.data(),
            module.size(),
            name.data(),
            name.size(),
            kind,
            buf,
            cap,
            nullptr
        );
    });
}

Status deriveParentChain(const void *parentContext, ParentChain& out) {
    if (!parentContext)
        return Status{"parent context descriptor must not be null", RDSM_ERRORS_CONTEXT + 1};

    // Walk the Parent links innermost first, then reverse. Every link is checked, since the chain feeds manglings,
    // Parent fields, and lookup identity.
    std::vector<std::pair<std::string, char>> reversed;
    const void *cursor = parentContext;
    while (cursor) {
        abi::ContextInfo info = abi::contextDescribe(cursor);
        if (info.kind == 'M') {
            if (!info.name)
                return Status{"parent context chain reaches a module descriptor with no name", RDSM_ERRORS_CONTEXT + 2};
            out.module = info.name;
            break;
        }
        if (info.kind == 'P') {
            return Status{"a protocol cannot be a fabrication parent", RDSM_ERRORS_CONTEXT + 3};
        }
        if (info.kind != 'C' && info.kind != 'V' && info.kind != 'O') {
            return Status{
                "the parent chain passes through an extension, anonymous, or opaque context",
                RDSM_ERRORS_CONTEXT + 4
            };
        }
        if (reinterpret_cast<const ContextDescriptor *>(cursor)->isGeneric()) {
            return Status{"a generic context cannot be a fabrication parent", RDSM_ERRORS_CONTEXT + 5};
        }
        if (!info.name)
            return Status{
                "parent context chain passes through a nominal descriptor "
                "with no name",
                RDSM_ERRORS_CONTEXT + 6
            };
        if (Status s = validateIdentifier(info.name, "parent context name must not be empty", RDSM_ERRORS_CONTEXT + 7);
            !s.ok())
            return s;
        reversed.emplace_back(info.name, info.kind);
        cursor = info.parent;
    }
    if (!cursor)
        return Status{"parent context chain never reaches a module descriptor", RDSM_ERRORS_CONTEXT + 8};

    out.nominals.assign(reversed.rbegin(), reversed.rend());
    out.parentTypeDescriptor = out.nominals.empty() ? nullptr : parentContext;
    return Status{};
}

Status deriveParentChainFromType(const void *parentTypeMetadata, ParentChain& out) {
    if (!parentTypeMetadata)
        return Status{"parent type metadata must not be null", RDSM_ERRORS_CONTEXT + 9};
    auto *md = reinterpret_cast<const Metadata *>(parentTypeMetadata);
    const void *descriptor = nullptr;
    switch (md->getKind()) {
    case MetadataKind::Class: descriptor = abi::classDescriptor(parentTypeMetadata); break;
    case MetadataKind::Struct: descriptor = abi::structDescriptor(parentTypeMetadata); break;
    case MetadataKind::Enum:
    case MetadataKind::Optional: descriptor = abi::enumDescriptor(parentTypeMetadata); break;
    default: break;
    }
    if (!descriptor) {
        return Status{
            "the parent type is not a class, struct, or enum with a context descriptor",
            RDSM_ERRORS_CONTEXT + 10
        };
    }
    return deriveParentChain(descriptor, out);
}

// The chain and leaf as the C arrays the Mangling composers take; the pointer array borrows the strings.
namespace {
struct NestedSpelling {
    std::string leaf;
    std::vector<const char *> names;
    std::string kinds;
};
} // namespace

static NestedSpelling nestedSpelling(const ParentChain& chain, std::string_view name, char leafKind) {
    NestedSpelling s;
    s.leaf = std::string(name);
    s.names.reserve(chain.nominals.size() + 1);
    s.kinds.reserve(chain.nominals.size() + 1);
    for (const auto& nominal : chain.nominals) {
        s.names.push_back(nominal.first.c_str());
        s.kinds.push_back(nominal.second);
    }
    s.names.push_back(s.leaf.c_str());
    s.kinds.push_back(leafKind);
    return s;
}

Status resolveParentChain(const void *parentTypeMetadata, std::string_view module, ParentChain& out) {
    if (parentTypeMetadata)
        return deriveParentChainFromType(parentTypeMetadata, out);
    out.module = module;
    return Status{};
}

std::string mangledNestedTypeName(const ParentChain& chain, std::string_view name, char kind) {
    if (chain.nominals.empty())
        return mangledTypeName(chain.module, name, kind);
    NestedSpelling s = nestedSpelling(chain, name, kind);
    return spelled([&](char *buf, size_t cap) {
        return rdsm_mangling_compose_nominal_nested(
            chain.module.data(),
            chain.module.size(),
            s.names.data(),
            s.kinds.data(),
            s.names.size(),
            buf,
            cap,
            nullptr
        );
    });
}

std::string objcNestedClassName(const ParentChain& chain, std::string_view name) {
    if (chain.nominals.empty())
        return objcClassName(chain.module, name);
    NestedSpelling s = nestedSpelling(chain, name, 'C');
    return spelled([&](char *buf, size_t cap) {
        return rdsm_mangling_compose_nominal_nested_objc(
            chain.module.data(),
            chain.module.size(),
            s.names.data(),
            s.kinds.data(),
            s.names.size(),
            buf,
            cap,
            nullptr
        );
    });
}

bool typeNameAlreadyResolves(std::string_view mangledName) {
    return swiftrt::swift_getTypeByMangledNameInContext(mangledName.data(), mangledName.size(), nullptr, nullptr) !=
        nullptr;
}

Status validateIdentifier(std::string_view identifier, const char *emptyMessage, int32_t emptyCode) {
    if (identifier.empty())
        return Status{emptyMessage, emptyCode};
    for (char c : identifier) {
        if (c >= '\x01' && c <= '\x1F')
            return Status{"names and module names must not contain control characters", RDSM_ERRORS_CONTEXT + 11};
    }
    return Status{};
}

} // namespace rdsm

#endif  // defined(__LP64__)
