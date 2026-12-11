// The runtime matches module descriptors by name, so a fabricated module may share a loaded module's name.

#ifndef RDSM_CORE_FABRICATED_MODULE_H
#define RDSM_CORE_FABRICATED_MODULE_H

#include "Fabricating/Allocator.h"
#include "Fabricating/Registry.h"

#include <string>
#include <string_view>
#include <utility>
#include <vector>

namespace rdsm {

/// The module name when the image cannot be named.
inline constexpr const char *kFallbackModuleName = "SmokeAndMirrorsFabricated";

/// Returns the descriptor of module `name` in `allocator`, made on first use.
const void *fabricatedModuleDescriptor(Allocator& allocator, std::string_view name);

/// Returns the image's file name, sanitized to an identifier, as a module name. Immortal and cached per image.
const char *defaultModuleName(const void *addressInImage);

/// Returns `module`, or when it is null or empty the name of the image containing `callerAddress`.
const char *moduleOrCaller(const char *module, const void *callerAddress);

/// Returns the Swift v1 runtime name `_TtC<len>module<len>name`, which libobjc shows as `module.name`.
std::string objcClassName(std::string_view module, std::string_view name);

/// Returns the mangling `<len>module<len>name<kind>`, with `kind` 'C', 'V', or 'O'.
std::string mangledTypeName(std::string_view module, std::string_view name, char kind);

/// Under a type, `nominals` lists every enclosing type outermost first, and `parentTypeDescriptor` is the Parent.
struct ParentChain {
    std::string module;
    std::vector<std::pair<std::string, char>> nominals;
    const void *parentTypeDescriptor = nullptr;
};

Status deriveParentChain(const void *parentContext, ParentChain& out);

Status deriveParentChainFromType(const void *parentTypeMetadata, ParentChain& out);

/// Resolves a builder's context: under the type at `parentTypeMetadata` when it is set, otherwise in `module`.
Status resolveParentChain(const void *parentTypeMetadata, std::string_view module, ParentChain& out);

std::string mangledNestedTypeName(const ParentChain& chain, std::string_view name, char kind);

/// Returns the Objective-C runtime name of a class nested under `chain`, such as `_TtCC4main5Outer5Inner`.
std::string objcNestedClassName(const ParentChain& chain, std::string_view name);

/// A failed lookup is not cached, so probing cannot poison the name.
bool typeNameAlreadyResolves(std::string_view mangledName);

/// Rejects an empty identifier with `emptyMessage` and `emptyCode`.
/// Also rejects control bytes, which a mangling reads as symbolic references.
Status validateIdentifier(std::string_view identifier, const char *emptyMessage, int32_t emptyCode);

} // namespace rdsm

#endif // RDSM_CORE_FABRICATED_MODULE_H
