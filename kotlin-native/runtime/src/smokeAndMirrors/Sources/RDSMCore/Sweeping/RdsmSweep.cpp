// RdsmSweep.cpp: implements rdsm/sweep.h. Iterators and contexts are rdsm objects whose state is the C++ below.

#if defined(__LP64__)

#include "Reflecting/AbiReaders.h"
#include "rdsm/core.h"
#include "rdsm/reflect.h"
#include "rdsm/sweep.h"

#include <rdsm/object.hpp>
#include "Fabricating/Registry.h"
#include "Util/VendoredABI.h"

#include <dlfcn.h>
#include <mach-o/dyld.h>
#include <mach-o/getsect.h>
#include <mach-o/loader.h>
#include <objc/runtime.h>

#include <Block.h>


#include <string.h>
#include <string_view>
#include <unordered_set>
#include <vector>

using namespace swift;
using rdsm::newObject;
using rdsm::stateOf;

// A __swift5_proto entry is an untagged relative pointer; type and protocol records keep their tags in its low bits.
static_assert(sizeof(ProtocolConformanceRecord) == 4, "conformance records are 4-byte relative pointers");
static_assert(sizeof(TypeMetadataRecord) == 4, "type records are 4-byte relative pointers + 2 tag bits");
static_assert(sizeof(ProtocolRecord) == 4, "protocol records are 4-byte relative pointers + 1 tag bit");
// Four relative pointers and four flag bytes, so a section is a flat array.
static_assert(sizeof(AccessibleFunctionRecord) == 20, "acfunc records are 20 bytes, flat");


namespace {

struct SweepImage {
    const struct mach_header_64 *header;
    /// dyld's string, valid while the image stays loaded.
    const char *path;
};

/// Image headers and paths, nothing copied. Pins every image that can unload, and leaves out one it cannot pin.
struct ImageSnapshot {
    std::vector<SweepImage> images;
    std::vector<void *> pins;

    ImageSnapshot() = default;
    ImageSnapshot(const ImageSnapshot&) = delete;
    ImageSnapshot& operator=(const ImageSnapshot&) = delete;
    ~ImageSnapshot() {
        for (void *pin : pins)
            dlclose(pin);
    }

    void take(const rdsm_image_selector_t& selector) {
        switch (selector.kind) {
        case rdsm_image_selector_kind_none: return;
        case rdsm_image_selector_kind_header: {
            if (!selector.header)
                return;
            auto *header = static_cast<const struct mach_header_64 *>(selector.header);
            // dladdr also checks that the header is a loaded image's.
            Dl_info info{};
            if (!dladdr(selector.header, &info) || info.dli_fbase != selector.header)
                return;
            if (hold(header, info.dli_fname))
                images.push_back({header, info.dli_fname});
            return;
        }
        default: break;
        }
        // The count is sampled once; an index whose image unloads during the walk returns NULL.
        uint32_t count = _dyld_image_count();
        for (uint32_t i = 0; i < count; ++i) {
            auto *header = reinterpret_cast<const struct mach_header_64 *>(_dyld_get_image_header(i));
            if (!header || !selects(selector, header))
                continue;
            // dyld's list is read without a lock, so an index can come to name another image. For an image
            // that never unloads, the same header on both sides of the name read means the name is its
            // own.
            const char *path = nullptr;
            if (neverUnloads(header)) {
                path = _dyld_get_image_name(i);
                if (reinterpret_cast<const struct mach_header_64 *>(_dyld_get_image_header(i)) != header)
                    path = nullptr;
            }
            // Otherwise dladdr takes dyld's lock.
            if (!path) {
                Dl_info info{};
                if (!dladdr(header, &info) || info.dli_fbase != header)
                    continue;
                path = info.dli_fname;
            }
            if (hold(header, path))
                images.push_back({header, path});
        }
    }

  private:
    static bool selects(const rdsm_image_selector_t& selector, const struct mach_header_64 *header) {
        bool inCache = (header->flags & MH_DYLIB_IN_CACHE) != 0;
        switch (selector.kind) {
        case rdsm_image_selector_kind_default: return !inCache;
        case rdsm_image_selector_kind_all_loaded: return true;
        case rdsm_image_selector_kind_main_executable: return header->filetype == MH_EXECUTE;
        case rdsm_image_selector_kind_shared_cache: return inCache;
        default: return false;
        }
    }

    // The main executable and cache images never unload, and dlopen would reject the executable anyway.
    static bool neverUnloads(const struct mach_header_64 *header) {
        return header->filetype == MH_EXECUTE || (header->flags & MH_DYLIB_IN_CACHE) != 0;
    }

    /// Holds the image at `header` loaded until destruction. False when it cannot, so the snapshot leaves the
    /// image out.
    bool hold(const struct mach_header_64 *header, const char *path) {
        if (neverUnloads(header))
            return true;
        if (!path)
            return false;
        // RTLD_NOLOAD takes a reference without loading anything.
        void *handle = dlopen(path, RTLD_LAZY | RTLD_NOLOAD);
        if (!handle)
            return false;
        // The handle was taken by path, so only an image still based at `header` is this one.
        Dl_info info{};
        if (!dladdr(header, &info) || info.dli_fbase != header) {
            dlclose(handle);
            return false;
        }
        pins.push_back(handle);
        return true;
    }
};

}  // namespace

// symoff is a file offset, so the tables are found through __LINKEDIT's vmaddr minus fileoff.

#include <mach-o/nlist.h>

namespace {

/// Per-image cursor over defined, non-debug symbols, with slid addresses.
struct NlistWalk {
    const struct nlist_64 *symbols = nullptr;
    const char *strings = nullptr;
    uint32_t stringsSize = 0;
    uint32_t count = 0;
    uint32_t index = 0;
    intptr_t slide = 0;

    bool load(const struct mach_header_64 *header) {
        symbols = nullptr;
        strings = nullptr;
        count = 0;
        index = 0;
        const struct symtab_command *symtab = nullptr;
        const struct segment_command_64 *linkedit = nullptr;
        const struct segment_command_64 *text = nullptr;
        auto *command = reinterpret_cast<const struct load_command *>(header + 1);
        for (uint32_t i = 0; i < header->ncmds; ++i) {
            if (command->cmd == LC_SYMTAB) {
                symtab = reinterpret_cast<const struct symtab_command *>(command);
            } else if (command->cmd == LC_SEGMENT_64) {
                auto *segment = reinterpret_cast<const struct segment_command_64 *>(command);
                if (strcmp(segment->segname, SEG_LINKEDIT) == 0)
                    linkedit = segment;
                else if (strcmp(segment->segname, SEG_TEXT) == 0)
                    text = segment;
            }
            command = reinterpret_cast<const struct load_command *>(
                reinterpret_cast<const uint8_t *>(command) + command->cmdsize
            );
        }
        if (!symtab || !linkedit || !text || symtab->nsyms == 0 || symtab->strsize == 0)
            return false;
        slide = reinterpret_cast<intptr_t>(header) - static_cast<intptr_t>(text->vmaddr);
        auto *linkeditBase =
            reinterpret_cast<const uint8_t *>(static_cast<uintptr_t>(linkedit->vmaddr) + slide - linkedit->fileoff);
        symbols = reinterpret_cast<const struct nlist_64 *>(linkeditBase + symtab->symoff);
        strings = reinterpret_cast<const char *>(linkeditBase + symtab->stroff);
        stringsSize = symtab->strsize;
        count = symtab->nsyms;
        return true;
    }

    bool next(rdsm_symbol_record_t& out) {
        while (index < count) {
            const struct nlist_64& symbol = symbols[index++];
            if (symbol.n_type & N_STAB)
                continue;  // debug entries
            if ((symbol.n_type & N_TYPE) != N_SECT)
                continue;  // undefined, absolute, indirect
            if (symbol.n_un.n_strx == 0 || symbol.n_un.n_strx >= stringsSize)
                continue;  // no name, or out of the table's bounds
            const char *name = strings + symbol.n_un.n_strx;
            if (*name == '\0')
                continue;
            out.name = name;
            out.address = reinterpret_cast<const void *>(static_cast<uintptr_t>(symbol.n_value) + slide);
            out.type = symbol.n_type;
            out.section = symbol.n_sect;
            out.desc = symbol.n_desc;
            return true;
        }
        return false;
    }
};

bool nameHasSuffix(const char *name, const char *suffix) {
    size_t nameLength = strlen(name);
    size_t suffixLength = strlen(suffix);
    return nameLength >= suffixLength && memcmp(name + nameLength - suffixLength, suffix, suffixLength) == 0;
}

bool imageUUID(const struct mach_header_64 *header, uint8_t out[16]) {
    auto *command = reinterpret_cast<const struct load_command *>(header + 1);
    for (uint32_t i = 0; i < header->ncmds; ++i) {
        if (command->cmd == LC_UUID) {
            memcpy(out, reinterpret_cast<const struct uuid_command *>(command)->uuid, 16);
            return true;
        }
        command = reinterpret_cast<const struct load_command *>(
            reinterpret_cast<const uint8_t *>(command) + command->cmdsize
        );
    }
    return false;
}

}  // namespace


static_assert(RDSM_HAS_PREDICATES, "the core is built with blocks; only consumers may opt out");

namespace {

template <class Block> struct BlockRef {
    Block block = nullptr;

    BlockRef() = default;
    BlockRef(const BlockRef& other) { set(other.block); }
    BlockRef& operator=(const BlockRef& other) {
        set(other.block);
        return *this;
    }
    ~BlockRef() {
        if (block)
            Block_release(block);
    }

    void set(Block next) {
        Block copy = next ? Block_copy(next) : static_cast<Block>(nullptr);
        if (block)
            Block_release(block);
        block = copy;
    }

    /// Returns whether to yield the record, and sets `stopped` when the decision ends the walk.
    template <class Arg> bool decide(Arg arg, bool& stopped) const {
        if (!block)
            return true;
        unsigned long decision = block(arg);
        if (decision & rdsm_enumeration_action_stop)
            stopped = true;
        return (decision & rdsm_enumeration_action_accept) != 0;
    }
};

}  // namespace


namespace {

struct ImageIter {
    ImageSnapshot snapshot;
    size_t index = 0;
};

}  // namespace

extern "C" rdsm_image_iter_t rdsm_image_iter_begin(const rdsm_image_selector_t *images) {
    rdsm_image_selector_t selector;
    selector.kind = static_cast<uint8_t>(rdsm_image_selector_kind_default);
    selector.header = nullptr;
    if (images)
        selector = *images;
    void *handle = newObject<ImageIter>();
    stateOf<ImageIter>(handle)->snapshot.take(selector);
    return static_cast<rdsm_image_iter_t>(handle);
}

extern "C" bool rdsm_image_iter_next(rdsm_image_iter_t handle, rdsm_image_info_t *imageOut) {
    auto *it = stateOf<ImageIter>(handle);
    if (!it || !imageOut || it->index >= it->snapshot.images.size())
        return false;
    const SweepImage& image = it->snapshot.images[it->index++];
    imageOut->header = image.header;
    imageOut->path = image.path;
    imageOut->isInSharedCache = (image.header->flags & MH_DYLIB_IN_CACHE) != 0;
    imageOut->hasUUID = imageUUID(image.header, imageOut->uuid);
    return true;
}


namespace {

struct ConformanceContext {
    BlockRef<rdsm_conformance_predicate_t> predicate;
};

/// Where an iterator finds its records: mapped sections, a fabrication list, or a best-effort symbol-table walk.
enum class SweepSource { sections, registered, symbolTable };

struct ConformanceIter {
    ImageSnapshot snapshot;
    BlockRef<rdsm_conformance_predicate_t> predicate;
    bool stopped = false;
    size_t imageIndex = 0;
    const ProtocolConformanceRecord *records = nullptr;
    size_t recordCount = 0;
    size_t recordIndex = 0;
    SweepSource source = SweepSource::sections;
    /// The fabricated scope: a snapshot of the fabrication registered.
    std::vector<const void *> registered;
    size_t registeredIndex = 0;
    /// The symbol-table scope: conformance descriptors found by their `Mc` symbols, best-effort.
    NlistWalk symbols;
};

}  // namespace

extern "C" rdsm_conformance_enumeration_context_t rdsm_conformance_enumeration_context_create(void) {
    return static_cast<rdsm_conformance_enumeration_context_t>(newObject<ConformanceContext>());
}

extern "C" void rdsm_conformance_enumeration_context_set_predicate(
    rdsm_conformance_enumeration_context_t context,
    rdsm_conformance_predicate_t predicate
) {
    if (auto *state = stateOf<ConformanceContext>(context))
        state->predicate.set(predicate);
}

extern "C" rdsm_conformance_iter_t rdsm_conformance_iter_begin(
    rdsm_scope_t scope,
    rdsm_conformance_enumeration_context_t context
) {
    // Conformance descriptors live in __swift5_proto, the fabrication list, and, best-effort, `Mc` symbols.
    if (scope.mechanism != rdsm_scope_mechanism_compiled_metadata &&
        scope.mechanism != rdsm_scope_mechanism_fabricated && scope.mechanism != rdsm_scope_mechanism_symbol_tables)
        return nullptr;
    void *handle = newObject<ConformanceIter>();
    auto *it = stateOf<ConformanceIter>(handle);
    if (auto *config = stateOf<ConformanceContext>(context))
        it->predicate = config->predicate;
    if (scope.mechanism == rdsm_scope_mechanism_fabricated) {
        it->source = SweepSource::registered;
        it->registered = rdsm::Registry::shared().fabricatedConformances();
    } else {
        it->source =
            scope.mechanism == rdsm_scope_mechanism_symbol_tables ? SweepSource::symbolTable : SweepSource::sections;
        it->snapshot.take(scope.images);
    }
    return static_cast<rdsm_conformance_iter_t>(handle);
}

extern "C" bool rdsm_conformance_iter_next(rdsm_conformance_iter_t handle, const void **conformanceDescriptorOut) {
    auto *it = stateOf<ConformanceIter>(handle);
    if (!it || !conformanceDescriptorOut || it->stopped)
        return false;
    auto offer = [&](const ProtocolConformanceDescriptor *descriptor) {
        bool yield = it->predicate.decide(static_cast<const void *>(descriptor), it->stopped);
        if (yield)
            *conformanceDescriptorOut = descriptor;
        return yield;
    };
    if (it->source == SweepSource::symbolTable) {
        for (;;) {
            rdsm_symbol_record_t symbol;
            while (it->symbols.next(symbol)) {
                // A conformance descriptor's symbol: "_$s...Mc".
                if (strncmp(symbol.name, "_$s", 3) != 0 || !nameHasSuffix(symbol.name, "Mc"))
                    continue;
                if (offer(reinterpret_cast<const ProtocolConformanceDescriptor *>(symbol.address)))
                    return true;
                if (it->stopped)
                    return false;
            }
            if (it->imageIndex >= it->snapshot.images.size())
                return false;
            it->symbols.load(it->snapshot.images[it->imageIndex++].header);
        }
    }
    if (it->source == SweepSource::registered) {
        while (it->registeredIndex < it->registered.size()) {
            auto *descriptor =
                reinterpret_cast<const ProtocolConformanceDescriptor *>(it->registered[it->registeredIndex++]);
            if (offer(descriptor))
                return true;
            if (it->stopped)
                return false;
        }
        return false;
    }
    for (;;) {
        while (it->recordIndex < it->recordCount) {
            const ProtocolConformanceRecord& record = it->records[it->recordIndex++];
            // A zeroed entry would resolve to the record's own address, so skip it.
            if (*reinterpret_cast<const int32_t *>(&record) == 0)
                continue;
            if (offer(record.get()))
                return true;
            if (it->stopped)
                return false;
        }
        if (it->imageIndex >= it->snapshot.images.size())
            return false;
        const SweepImage& image = it->snapshot.images[it->imageIndex++];
        unsigned long size = 0;
        uint8_t *section = getsectiondata(image.header, "__TEXT", "__swift5_proto", &size);
        it->records = reinterpret_cast<const ProtocolConformanceRecord *>(section);
        it->recordCount = section ? size / sizeof(ProtocolConformanceRecord) : 0;
        it->recordIndex = 0;
    }
}


namespace {

uint32_t declarationKindMask(const ContextDescriptor *descriptor) {
    switch (descriptor->getKind()) {
    case ContextDescriptorKind::Class: return rdsm_declaration_kind_mask_class;
    case ContextDescriptorKind::Struct: return rdsm_declaration_kind_mask_struct;
    case ContextDescriptorKind::Enum: return rdsm_declaration_kind_mask_enum;
    case ContextDescriptorKind::OpaqueType: return rdsm_declaration_kind_mask_opaque_type;
    case ContextDescriptorKind::Protocol: return rdsm_declaration_kind_mask_protocol;
    default: return rdsm_declaration_kind_mask_other;
    }
}

struct DeclarationContext {
    uint32_t kinds = 0;
    BlockRef<rdsm_declaration_predicate_t> predicate;
};

struct DeclarationIter {
    ImageSnapshot snapshot;
    uint32_t kinds = 0;
    BlockRef<rdsm_declaration_predicate_t> predicate;
    bool stopped = false;
    /// The extra-section scope reads __swift5_types2 only; compiled metadata reads types, then protocols.
    bool typesFromExtraSection = false;
    bool wantTypes = true;
    bool wantProtos = true;
    /// One past the image being drained.
    size_t imageIndex = 0;
    /// 0 for the type section, 1 for protocols. Starts at 1, so the first advance moves to the first image.
    int sectionIndex = 1;
    const uint8_t *records = nullptr;
    size_t recordCount = 0;
    size_t recordIndex = 0;
    SweepSource source = SweepSource::sections;
    /// The fabricated scope: the lists of fabricated types and protocols, snapshotted at begin.
    std::vector<const void *> registered;
    size_t registeredIndex = 0;
    /// The symbol-table scope: descriptors found by their `Mn` and `Mp` symbols, best-effort.
    NlistWalk symbols;

    /// Applies the kind mask, then the predicate. Returns whether to yield.
    bool offer(const ContextDescriptor *descriptor) {
        if (kinds && !(kinds & declarationKindMask(descriptor)))
            return false;
        return predicate.decide(static_cast<const void *>(descriptor), stopped);
    }

    void applyKinds(uint32_t mask) {
        kinds = mask;
        if (mask) {
            wantTypes = (mask & ~uint32_t(rdsm_declaration_kind_mask_protocol)) != 0;
            wantProtos = (mask & rdsm_declaration_kind_mask_protocol) != 0;
        }
    }
};

}  // namespace

extern "C" rdsm_declaration_enumeration_context_t rdsm_declaration_enumeration_context_create(void) {
    return static_cast<rdsm_declaration_enumeration_context_t>(newObject<DeclarationContext>());
}

extern "C" void rdsm_declaration_enumeration_context_set_kinds(
    rdsm_declaration_enumeration_context_t context,
    uint32_t kinds
) {
    if (auto *state = stateOf<DeclarationContext>(context))
        state->kinds = kinds;
}

extern "C" void rdsm_declaration_enumeration_context_set_predicate(
    rdsm_declaration_enumeration_context_t context,
    rdsm_declaration_predicate_t predicate
) {
    if (auto *state = stateOf<DeclarationContext>(context))
        state->predicate.set(predicate);
}

extern "C" rdsm_declaration_iter_t rdsm_declaration_iter_begin(
    rdsm_scope_t scope,
    rdsm_declaration_enumeration_context_t context
) {
    // Context descriptors live in the compiled-metadata sections, the fabrication lists, and, best-effort, `Mn` and
    // `Mp` symbols.
    if (scope.mechanism != rdsm_scope_mechanism_compiled_metadata &&
        scope.mechanism != rdsm_scope_mechanism_compiled_metadata_extra &&
        scope.mechanism != rdsm_scope_mechanism_fabricated && scope.mechanism != rdsm_scope_mechanism_symbol_tables)
        return nullptr;
    void *handle = newObject<DeclarationIter>();
    auto *it = stateOf<DeclarationIter>(handle);
    if (auto *config = stateOf<DeclarationContext>(context)) {
        it->applyKinds(config->kinds);
        it->predicate = config->predicate;
    }
    switch (scope.mechanism) {
    case rdsm_scope_mechanism_symbol_tables:
        it->source = SweepSource::symbolTable;
        it->snapshot.take(scope.images);
        break;
    case rdsm_scope_mechanism_fabricated: {
        it->source = SweepSource::registered;
        it->registered = rdsm::fabricatedTypeDescriptors();
        std::vector<const void *> protocols = rdsm::fabricatedProtocolDescriptors();
        it->registered.insert(it->registered.end(), protocols.begin(), protocols.end());
        break;
    }
    default:
        it->typesFromExtraSection = scope.mechanism == rdsm_scope_mechanism_compiled_metadata_extra;
        // The extra section lists type records only.
        if (it->typesFromExtraSection)
            it->wantProtos = false;
        if (!it->wantTypes && !it->wantProtos) {
            // A kind mask that keeps nothing this scope lists: empty.
            rdsm_release(handle);
            return nullptr;
        }
        it->snapshot.take(scope.images);
        break;
    }
    return static_cast<rdsm_declaration_iter_t>(handle);
}

extern "C" bool rdsm_declaration_iter_next(rdsm_declaration_iter_t handle, const void **descriptorOut) {
    auto *it = stateOf<DeclarationIter>(handle);
    if (!it || !descriptorOut || it->stopped)
        return false;
    if (it->source == SweepSource::symbolTable) {
        for (;;) {
            rdsm_symbol_record_t symbol;
            while (it->symbols.next(symbol)) {
                // `Mn` names a nominal type descriptor and `Mp` a protocol; the mask and predicate
                // decide what each resolves to.
                if (strncmp(symbol.name, "_$s", 3) != 0)
                    continue;
                bool nominal = nameHasSuffix(symbol.name, "Mn");
                bool protocol = !nominal && nameHasSuffix(symbol.name, "Mp");
                if ((!nominal || !it->wantTypes) && (!protocol || !it->wantProtos))
                    continue;
                auto *descriptor = reinterpret_cast<const ContextDescriptor *>(symbol.address);
                if (it->offer(descriptor)) {
                    *descriptorOut = descriptor;
                    return true;
                }
                if (it->stopped)
                    return false;
            }
            if (it->imageIndex >= it->snapshot.images.size())
                return false;
            it->symbols.load(it->snapshot.images[it->imageIndex++].header);
        }
    }
    if (it->source == SweepSource::registered) {
        while (it->registeredIndex < it->registered.size()) {
            auto *descriptor = reinterpret_cast<const ContextDescriptor *>(it->registered[it->registeredIndex++]);
            if (it->offer(descriptor)) {
                *descriptorOut = descriptor;
                return true;
            }
            if (it->stopped)
                return false;
        }
        return false;
    }
    for (;;) {
        // Type and protocol records are both 4 bytes but tag differently, so each resolves through its own
        // accessor.
        while (it->recordIndex < it->recordCount) {
            size_t index = it->recordIndex++;
            const ContextDescriptor *descriptor = nullptr;
            if (it->sectionIndex == 0) {
                auto& record = reinterpret_cast<const TypeMetadataRecord *>(it->records)[index];
                if (*reinterpret_cast<const int32_t *>(&record) == 0)
                    continue;
                descriptor = record.getContextDescriptor();
            } else {
                auto& record = reinterpret_cast<const ProtocolRecord *>(it->records)[index];
                if (*reinterpret_cast<const int32_t *>(&record) == 0)
                    continue;
                descriptor = record.Protocol.getPointer();
            }
            if (!descriptor)
                continue;
            if (it->offer(descriptor)) {
                *descriptorOut = descriptor;
                return true;
            }
            if (it->stopped)
                return false;
        }
        // Next: this image's protocol section if wanted, else the next image's first wanted section.
        if (it->sectionIndex == 0 && it->wantProtos) {
            it->sectionIndex = 1;
        } else {
            if (it->imageIndex >= it->snapshot.images.size())
                return false;
            ++it->imageIndex;
            it->sectionIndex = it->wantTypes ? 0 : 1;
        }
        const SweepImage& image = it->snapshot.images[it->imageIndex - 1];
        const char *sectionName = it->sectionIndex == 0
            ? (it->typesFromExtraSection ? "__swift5_types2" : "__swift5_types")
            : "__swift5_protos";
        unsigned long size = 0;
        uint8_t *section = getsectiondata(image.header, "__TEXT", sectionName, &size);
        it->records = section;
        it->recordCount = section ? size / 4 : 0;
        it->recordIndex = 0;
    }
}


extern "C" rdsm_metadata_t rdsm_declaration_realize(const void *contextDescriptor) {
    if (!contextDescriptor)
        return nullptr;
    auto *descriptor = reinterpret_cast<const ContextDescriptor *>(contextDescriptor);
    switch (descriptor->getKind()) {
    case ContextDescriptorKind::Class:
    case ContextDescriptorKind::Struct:
    case ContextDescriptorKind::Enum: break;
    default: return nullptr;
    }
    // A generic declaration has no arguments to instantiate with.
    if (descriptor->isGeneric())
        return nullptr;
    auto access = static_cast<const TypeContextDescriptor *>(descriptor)->getAccessFunction();
    if (!access)
        return nullptr;
    MetadataResponse response = access(MetadataRequest(MetadataState::Complete));
    if (response.State != MetadataState::Complete)
        return nullptr;
    return response.Value;
}


namespace {

struct AcfuncIter {
    ImageSnapshot snapshot;
    size_t imageIndex = 0;
    const AccessibleFunctionRecord *records = nullptr;
    size_t recordCount = 0;
    size_t recordIndex = 0;
};

} // namespace

extern "C" rdsm_acfunc_iter_t rdsm_acfunc_iter_begin(rdsm_scope_t scope) {
    if (scope.mechanism != rdsm_scope_mechanism_compiled_metadata)
        return nullptr;
    void *handle = newObject<AcfuncIter>();
    auto *it = stateOf<AcfuncIter>(handle);
    it->snapshot.take(scope.images);
    return static_cast<rdsm_acfunc_iter_t>(handle);
}

namespace {

/// Decodes an acfuncs record; every field is a relative pointer from the record's own address.
void decodeAcfunc(const AccessibleFunctionRecord& record, rdsm_accessible_function_record_t *recordOut) {
    recordOut->present = true;
    recordOut->record = &record;
    recordOut->name = record.Name.get();
    const char *type = record.FunctionType.get();
    recordOut->typeName.name = type;
    recordOut->typeName.length = rdsm::abi::symbolicMangledNameLength(type);
    recordOut->genericEnvironment = record.GenericEnvironment.get();
    recordOut->entryPoint = record.Function.get();
    uint32_t flags = 0;
    memcpy(&flags, &record.Flags, sizeof(flags));
    recordOut->flags = flags;
}

} // namespace

extern "C" void rdsm_acfunc_decode(const void *record, rdsm_accessible_function_record_t *recordOut) {
    if (!recordOut)
        return;
    if (!record) {
        *recordOut = rdsm_accessible_function_record_t{};
        return;
    }
    decodeAcfunc(*reinterpret_cast<const AccessibleFunctionRecord *>(record), recordOut);
}

extern "C" bool rdsm_acfunc_iter_next(rdsm_acfunc_iter_t handle, rdsm_accessible_function_record_t *recordOut) {
    auto *it = stateOf<AcfuncIter>(handle);
    if (!it || !recordOut)
        return false;
    for (;;) {
        if (it->recordIndex < it->recordCount) {
            decodeAcfunc(it->records[it->recordIndex++], recordOut);
            return true;
        }
        if (it->imageIndex >= it->snapshot.images.size()) {
            recordOut->present = false;
            return false;
        }
        const SweepImage& image = it->snapshot.images[it->imageIndex++];
        unsigned long size = 0;
        uint8_t *section = getsectiondata(image.header, "__TEXT", "__swift5_acfuncs", &size);
        it->records = reinterpret_cast<const AccessibleFunctionRecord *>(section);
        it->recordCount = section ? size / sizeof(AccessibleFunctionRecord) : 0;
        it->recordIndex = 0;
    }
}


namespace {

/// The segments dyld searches for __objc_* sections, in its order (ObjCVisitor.cpp findObjCDataSection).
constexpr const char *kObjCSegments[] = {"__DATA", "__DATA_CONST", "__DATA_DIRTY"};
constexpr size_t kObjCSegmentCount = sizeof(kObjCSegments) / sizeof(kObjCSegments[0]);

struct SectionSlice {
    const void *const *entries;
    size_t count;
};

void gatherPointerSections(const struct mach_header_64 *header, const char *sectname, std::vector<SectionSlice>& out) {
    for (size_t i = 0; i < kObjCSegmentCount; ++i) {
        unsigned long size = 0;
        uint8_t *section = getsectiondata(header, kObjCSegments[i], sectname, &size);
        if (!section || size < sizeof(void *))
            continue;
        out.push_back({reinterpret_cast<const void *const *>(section), size / sizeof(void *)});
    }
}

/// category_t's leading fields (objc-runtime-new.h). Its method and property lists are ptrauth-wrapped and are
/// not read.
struct RawObjCCategory {
    const char *name;
    const void *cls;
};

/// protocol_t's leading fields (objc-runtime-new.h), read as plain data: a duplicate the runtime did not install
/// may have no isa.
struct RawObjCProtocol {
    const void *isa;
    const char *mangledName;
};

struct SliceCursor {
    std::vector<SectionSlice> slices;
    size_t sliceIndex = 0;
    size_t entryIndex = 0;

    const void *next() {
        while (sliceIndex < slices.size()) {
            const SectionSlice& slice = slices[sliceIndex];
            while (entryIndex < slice.count) {
                if (const void *entry = slice.entries[entryIndex++])
                    return entry;
            }
            ++sliceIndex;
            entryIndex = 0;
        }
        return nullptr;
    }

    void reset() {
        slices.clear();
        sliceIndex = 0;
        entryIndex = 0;
    }
};

struct ObjCClassContext {
    const void *conformingTo = nullptr;
    const void *subclassing = nullptr;
    BlockRef<rdsm_objc_class_predicate_t> predicate;
};

struct ObjCClassIter {
    ImageSnapshot snapshot;
    BlockRef<rdsm_objc_class_predicate_t> predicate;
    bool stopped = false;
    /// The runtime scopes buffer at begin, since objc_enumerateClasses is a callback API. The predicate still runs
    /// per next.
    bool buffered = false;
    std::vector<const void *> buffer;
    size_t bufferIndex = 0;
    size_t imageIndex = 0;
    SliceCursor cursor;
};

void bufferEnumeratedClasses(const void *image, const ObjCClassContext *config, std::vector<const void *>& out) {
    objc_enumerateClasses(
        image,
        nullptr,
        config ? (Protocol *)config->conformingTo : nullptr,
        config ? (Class)config->subclassing : nullptr,
        ^(Class cls, BOOL *stop) {
            (void)stop;
            out.push_back((const void *)cls);
        }
    );
}

} // namespace

extern "C" rdsm_objc_class_enumeration_context_t rdsm_objc_class_enumeration_context_create(void) {
    return static_cast<rdsm_objc_class_enumeration_context_t>(newObject<ObjCClassContext>());
}

extern "C" void rdsm_objc_class_enumeration_context_set_conforming_to(
    rdsm_objc_class_enumeration_context_t context,
    const void *protocol
) {
    if (auto *state = stateOf<ObjCClassContext>(context))
        state->conformingTo = protocol;
}

extern "C" void rdsm_objc_class_enumeration_context_set_subclassing(
    rdsm_objc_class_enumeration_context_t context,
    const void *classObject
) {
    if (auto *state = stateOf<ObjCClassContext>(context))
        state->subclassing = classObject;
}

extern "C" void rdsm_objc_class_enumeration_context_set_predicate(
    rdsm_objc_class_enumeration_context_t context,
    rdsm_objc_class_predicate_t predicate
) {
    if (auto *state = stateOf<ObjCClassContext>(context))
        state->predicate.set(predicate);
}

extern "C" rdsm_objc_class_iter_t rdsm_objc_class_iter_begin(
    rdsm_scope_t scope,
    rdsm_objc_class_enumeration_context_t context
) {
    if (scope.mechanism != rdsm_scope_mechanism_compiled_metadata &&
        scope.mechanism != rdsm_scope_mechanism_objc_runtime && scope.mechanism != rdsm_scope_mechanism_fabricated)
        return nullptr;
    void *handle = newObject<ObjCClassIter>();
    auto *it = stateOf<ObjCClassIter>(handle);
    const ObjCClassContext *config = stateOf<ObjCClassContext>(context);
    if (config)
        it->predicate = config->predicate;
    switch (scope.mechanism) {
    case rdsm_scope_mechanism_compiled_metadata: it->snapshot.take(scope.images); break;
    case rdsm_scope_mechanism_objc_runtime:
        it->buffered = true;
        it->snapshot.take(scope.images);
        for (const SweepImage& image : it->snapshot.images)
            bufferEnumeratedClasses(image.header, config, it->buffer);
        break;
    case rdsm_scope_mechanism_fabricated:
        // The runtime's list of dynamically registered classes, which does not include this library's
        // fabricated classes.
        it->buffered = true;
        bufferEnumeratedClasses(OBJC_DYNAMIC_CLASSES, config, it->buffer);
        break;
    }
    return static_cast<rdsm_objc_class_iter_t>(handle);
}

extern "C" bool rdsm_objc_class_iter_next(rdsm_objc_class_iter_t handle, const void **classObjectOut) {
    auto *it = stateOf<ObjCClassIter>(handle);
    if (!it || !classObjectOut || it->stopped)
        return false;
    auto offer = [&](const void *cls) {
        bool yield = it->predicate.decide(cls, it->stopped);
        if (yield)
            *classObjectOut = cls;
        return yield;
    };
    if (it->buffered) {
        while (it->bufferIndex < it->buffer.size()) {
            if (offer(it->buffer[it->bufferIndex++]))
                return true;
            if (it->stopped)
                return false;
        }
        return false;
    }
    for (;;) {
        while (const void *cls = it->cursor.next()) {
            if (offer(cls))
                return true;
            if (it->stopped)
                return false;
        }
        if (it->imageIndex >= it->snapshot.images.size())
            return false;
        const SweepImage& image = it->snapshot.images[it->imageIndex++];
        it->cursor.reset();
        gatherPointerSections(image.header, "__objc_classlist", it->cursor.slices);
    }
}

extern "C" const char *rdsm_objc_class_object_name(const void *classObject) {
    if (!classObject)
        return nullptr;
    // class_getName is safe on an unrealized class (objc-runtime-new.mm).
    return class_getName((Class)classObject);
}

extern "C" const void *rdsm_objc_object_class(const void *object) {
    if (!object)
        return nullptr;
    // object_getClass reads the isa without realizing anything.
    return (const void *)object_getClass((id)object);
}

extern "C" bool rdsm_objc_class_object_is_metaclass(const void *classObject) {
    // A metaclass's isa and a root class's isa are both the root metaclass, whose isa is itself. A root class has
    // no superclass and a metaclass always has one. class_isMetaClass is wrong for an unrealized class.
    const void *isa = rdsm_objc_object_class(classObject);
    if (!isa || rdsm_objc_object_class(isa) != isa)
        return false;
    return rdsm_class_superclass(classObject) != nullptr;
}

extern "C" const void *rdsm_objc_class_object_named(const char *name) {
    if (!name)
        return nullptr;
    return (const void *)objc_lookUpClass(name);
}

extern "C" void rdsm_objc_category_decode(const void *category, rdsm_objc_category_record_t *recordOut) {
    if (!recordOut)
        return;
    if (!category) {
        *recordOut = rdsm_objc_category_record_t{};
        return;
    }
    auto *raw = reinterpret_cast<const RawObjCCategory *>(category);
    recordOut->present = true;
    recordOut->category = category;
    recordOut->name = raw->name;
    recordOut->classObject = raw->cls;
}

namespace {

struct ObjCProtocolContext {
    BlockRef<rdsm_objc_protocol_predicate_t> predicate;
};

struct ObjCProtocolIter {
    ImageSnapshot snapshot;
    BlockRef<rdsm_objc_protocol_predicate_t> predicate;
    bool stopped = false;
    size_t imageIndex = 0;
    SliceCursor cursor;
    /// Every translation unit that references a protocol lists it, and a prelinked object keeps its own record.
    std::unordered_set<std::string_view> seenInImage;
};

} // namespace

extern "C" rdsm_objc_protocol_enumeration_context_t rdsm_objc_protocol_enumeration_context_create(void) {
    return static_cast<rdsm_objc_protocol_enumeration_context_t>(newObject<ObjCProtocolContext>());
}

extern "C" void rdsm_objc_protocol_enumeration_context_set_predicate(
    rdsm_objc_protocol_enumeration_context_t context,
    rdsm_objc_protocol_predicate_t predicate
) {
    if (auto *state = stateOf<ObjCProtocolContext>(context))
        state->predicate.set(predicate);
}

extern "C" rdsm_objc_protocol_iter_t rdsm_objc_protocol_iter_begin(
    rdsm_scope_t scope,
    rdsm_objc_protocol_enumeration_context_t context
) {
    if (scope.mechanism != rdsm_scope_mechanism_compiled_metadata)
        return nullptr;
    void *handle = newObject<ObjCProtocolIter>();
    auto *it = stateOf<ObjCProtocolIter>(handle);
    if (auto *config = stateOf<ObjCProtocolContext>(context))
        it->predicate = config->predicate;
    it->snapshot.take(scope.images);
    return static_cast<rdsm_objc_protocol_iter_t>(handle);
}

extern "C" bool rdsm_objc_protocol_iter_next(rdsm_objc_protocol_iter_t handle, rdsm_objc_protocol_record_t *recordOut) {
    auto *it = stateOf<ObjCProtocolIter>(handle);
    if (!it || !recordOut || it->stopped)
        return false;
    for (;;) {
        while (const void *proto = it->cursor.next()) {
            // The runtime installs one protocol per name, so one per name per image is yielded.
            const char *name = reinterpret_cast<const RawObjCProtocol *>(proto)->mangledName;
            if (name && !it->seenInImage.insert(name).second)
                continue;
            recordOut->protocol = proto;
            recordOut->mangledName = name;
            if (it->predicate.decide(static_cast<const rdsm_objc_protocol_record_t *>(recordOut), it->stopped))
                return true;
            if (it->stopped)
                break;
        }
        if (it->stopped || it->imageIndex >= it->snapshot.images.size()) {
            return false;
        }
        const SweepImage& image = it->snapshot.images[it->imageIndex++];
        it->cursor.reset();
        it->seenInImage.clear();
        gatherPointerSections(image.header, "__objc_protolist", it->cursor.slices);
    }
}

namespace {

struct ObjCCategoryContext {
    BlockRef<rdsm_objc_category_predicate_t> predicate;
};

struct ObjCCategoryIter {
    ImageSnapshot snapshot;
    BlockRef<rdsm_objc_category_predicate_t> predicate;
    bool stopped = false;
    size_t imageIndex = 0;
    SliceCursor cursor;
};

} // namespace

extern "C" rdsm_objc_category_enumeration_context_t rdsm_objc_category_enumeration_context_create(void) {
    return static_cast<rdsm_objc_category_enumeration_context_t>(newObject<ObjCCategoryContext>());
}

extern "C" void rdsm_objc_category_enumeration_context_set_predicate(
    rdsm_objc_category_enumeration_context_t context,
    rdsm_objc_category_predicate_t predicate
) {
    if (auto *state = stateOf<ObjCCategoryContext>(context))
        state->predicate.set(predicate);
}

extern "C" rdsm_objc_category_iter_t rdsm_objc_category_iter_begin(
    rdsm_scope_t scope,
    rdsm_objc_category_enumeration_context_t context
) {
    if (scope.mechanism != rdsm_scope_mechanism_compiled_metadata)
        return nullptr;
    void *handle = newObject<ObjCCategoryIter>();
    auto *it = stateOf<ObjCCategoryIter>(handle);
    if (auto *config = stateOf<ObjCCategoryContext>(context))
        it->predicate = config->predicate;
    it->snapshot.take(scope.images);
    return static_cast<rdsm_objc_category_iter_t>(handle);
}

extern "C" bool rdsm_objc_category_iter_next(rdsm_objc_category_iter_t handle, rdsm_objc_category_record_t *recordOut) {
    auto *it = stateOf<ObjCCategoryIter>(handle);
    if (!it || !recordOut || it->stopped)
        return false;
    for (;;) {
        while (const void *category = it->cursor.next()) {
            auto *raw = reinterpret_cast<const RawObjCCategory *>(category);
            recordOut->present = true;
            recordOut->category = category;
            recordOut->name = raw->name;
            recordOut->classObject = raw->cls;
            if (it->predicate.decide(static_cast<const rdsm_objc_category_record_t *>(recordOut), it->stopped))
                return true;
            if (it->stopped)
                break;
        }
        if (it->stopped || it->imageIndex >= it->snapshot.images.size()) {
            recordOut->present = false;
            return false;
        }
        const SweepImage& image = it->snapshot.images[it->imageIndex++];
        it->cursor.reset();
        // catlist and catlist2 hold every category (load_categories_nolock); __objc_nlcatlist repeats a
        // subset.
        gatherPointerSections(image.header, "__objc_catlist", it->cursor.slices);
        gatherPointerSections(image.header, "__objc_catlist2", it->cursor.slices);
    }
}


namespace {

/// nlist names have the leading underscore; lookups may come without it.
bool symbolNameMatches(const char *entry, const char *wanted) {
    if (entry[0] == '_' && strcmp(entry + 1, wanted) == 0)
        return true;
    return strcmp(entry, wanted) == 0;
}

struct SymbolContext {
    BlockRef<rdsm_symbol_predicate_t> predicate;
};

struct SymbolIter {
    ImageSnapshot snapshot;
    BlockRef<rdsm_symbol_predicate_t> predicate;
    bool stopped = false;
    size_t imageIndex = 0;
    NlistWalk walk;
};

} // namespace

extern "C" rdsm_symbol_enumeration_context_t rdsm_symbol_enumeration_context_create(void) {
    return static_cast<rdsm_symbol_enumeration_context_t>(newObject<SymbolContext>());
}

extern "C" void rdsm_symbol_enumeration_context_set_predicate(
    rdsm_symbol_enumeration_context_t context,
    rdsm_symbol_predicate_t predicate
) {
    if (auto *state = stateOf<SymbolContext>(context))
        state->predicate.set(predicate);
}

extern "C" rdsm_symbol_iter_t rdsm_symbol_iter_begin(rdsm_scope_t scope, rdsm_symbol_enumeration_context_t context) {
    if (scope.mechanism != rdsm_scope_mechanism_symbol_tables)
        return nullptr;
    void *handle = newObject<SymbolIter>();
    auto *it = stateOf<SymbolIter>(handle);
    if (auto *config = stateOf<SymbolContext>(context))
        it->predicate = config->predicate;
    it->snapshot.take(scope.images);
    return static_cast<rdsm_symbol_iter_t>(handle);
}

extern "C" bool rdsm_symbol_iter_next(rdsm_symbol_iter_t handle, rdsm_symbol_record_t *recordOut) {
    auto *it = stateOf<SymbolIter>(handle);
    if (!it || !recordOut || it->stopped)
        return false;
    for (;;) {
        while (it->walk.next(*recordOut)) {
            if (it->predicate.decide(static_cast<const rdsm_symbol_record_t *>(recordOut), it->stopped))
                return true;
            if (it->stopped)
                break;
        }
        if (it->stopped || it->imageIndex >= it->snapshot.images.size()) {
            return false;
        }
        it->walk.load(it->snapshot.images[it->imageIndex++].header);
    }
}

extern "C" const void *rdsm_symbol_table_lookup(const rdsm_image_selector_t *images, const char *name) {
    if (!name || !*name)
        return nullptr;
    rdsm_image_selector_t selector = {rdsm_image_selector_kind_default, nullptr};
    if (images)
        selector = *images;
    ImageSnapshot snapshot;
    snapshot.take(selector);
    NlistWalk walk;
    rdsm_symbol_record_t record;
    for (const SweepImage& image : snapshot.images) {
        if (!walk.load(image.header))
            continue;
        while (walk.next(record)) {
            if (symbolNameMatches(record.name, name))
                return record.address;
        }
    }
    return nullptr;
}

#endif // defined(__LP64__)
