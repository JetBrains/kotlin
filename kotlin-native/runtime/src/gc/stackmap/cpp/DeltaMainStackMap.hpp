#pragma once

#include "RootsInfo.hpp"

#include <cstdint>

namespace kotlin::stackMap {

class DeltaMainStackMap {
public:
    DeltaMainStackMap() noexcept;
    DeltaMainStackMap(uint8_t* begin, uint8_t* end) noexcept : begin_(begin), end_(end) {}

    bool tryGetRootsInfo(const uint64_t* fp, uintptr_t pc, RootsInfo& rootsInfo) const;

private:
    uint8_t* begin_;
    uint8_t* end_;
};

} // namespace kotlin::stackMap
