/*
 * Copyright 2010-2017 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

#include "porting/Symbols.hpp"

#include <cstdio>
#include <cstdlib>
#include <vector>

#include "Porting.h"

#if __has_include(<dlfcn.h>)
#include <dlfcn.h>
#include <cstring>
#endif

const char* kotlin::porting::ImageName(const void* address) noexcept {
#if __has_include(<dlfcn.h>)
    Dl_info info{};
    if (dladdr(address, &info) && info.dli_fname) {
        const char* slash = std::strrchr(info.dli_fname, '/');
        return slash ? slash + 1 : info.dli_fname;
    }
#endif
    return nullptr;
}

#if USE_ELF_SYMBOLS

#include <elf.h>
#include <fcntl.h>
#include <stdio.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <unistd.h>

namespace {

#if !defined(ELFSIZE)
#error "Define ELFSIZE to 32 or 64"
#endif

#if ELFSIZE == 32
#define Elf_Ehdr        Elf32_Ehdr
#define Elf_Shdr        Elf32_Shdr
#define Elf_Sym         Elf32_Sym
#elif ELFSIZE == 64
#define Elf_Ehdr        Elf64_Ehdr
#define Elf_Shdr        Elf64_Shdr
#define Elf_Sym         Elf64_Sym
#else
#error "Impossible ELFSIZE"
#endif

struct SymRecord {
  Elf_Sym* symtabBegin;
  Elf_Sym* symtabEnd;
  char* strtab;
  size_t strtabSize;
};

// Unfortunately, symbol tables are stored in ELF sections not mapped
// during regular execution, so we have to map binary ourselves.
std::vector<SymRecord> readSymbols() {
    int fd = open("/proc/self/exe", O_RDONLY);
    if (fd < 0) return {};
    struct stat status;
    if (fstat(fd, &status) < 0 || status.st_size < static_cast<off_t>(sizeof(Elf_Ehdr))) {
        close(fd);
        return {};
    }
    void* mapping = mmap(nullptr, status.st_size, PROT_READ, MAP_PRIVATE, fd, 0);
    close(fd);
    if (mapping == MAP_FAILED) return {};
    auto* header = static_cast<Elf_Ehdr*>(mapping);
    const auto size = static_cast<size_t>(status.st_size);
    if (memcmp(header->e_ident, ELFMAG, SELFMAG) != 0 || header->e_shoff > size ||
        header->e_shnum > (size - header->e_shoff) / sizeof(Elf_Shdr)) {
        munmap(mapping, status.st_size);
        return {};
    }
    auto* base = static_cast<char*>(mapping);
    auto* sections = reinterpret_cast<Elf_Shdr*>(base + header->e_shoff);
    std::vector<SymRecord> symbols;
    for (int i = 0; i < header->e_shnum; ++i) {
        const auto& section = sections[i];
        if (section.sh_type != SHT_SYMTAB && section.sh_type != SHT_DYNSYM) continue;
        if (section.sh_link >= header->e_shnum || section.sh_offset > size || section.sh_size > size - section.sh_offset) continue;
        const auto& strings = sections[section.sh_link];
        if (strings.sh_offset > size || !strings.sh_size || strings.sh_size > size - strings.sh_offset) continue;
        if (base[strings.sh_offset + strings.sh_size - 1] != '\0') continue;
        if (section.sh_size % sizeof(Elf_Sym) != 0) continue;
        auto* start = base + section.sh_offset;
        symbols.push_back({reinterpret_cast<Elf_Sym*>(start), reinterpret_cast<Elf_Sym*>(start + section.sh_size),
                           base + strings.sh_offset, strings.sh_size});
    }
    if (symbols.empty()) munmap(mapping, status.st_size);
    return symbols;
}

const char* addressToSymbol(const void* address, ptrdiff_t& resultOffset) {
  if (address == nullptr) return nullptr;

  // First, look up in dynamically loaded symbols.
  Dl_info info;
  if (dladdr(address, &info) != 0 && info.dli_sname != nullptr) {
    resultOffset = reinterpret_cast<ptrdiff_t>(address) - reinterpret_cast<ptrdiff_t>(info.dli_saddr);
    return info.dli_sname;
  }

  // The first stack traces can race. Publish a complete table and keep
  // the mapping available through static and thread-local destruction.
  [[clang::no_destroy]] static const auto symbols = readSymbols();
  auto addressValue = reinterpret_cast<uintptr_t>(address);

  for (const auto& record : symbols) {
    auto begin = record.symtabBegin;
    auto end = record.symtabEnd;
    while (begin < end) {
      // st_value is load address adjusted.
      if (begin->st_name < record.strtabSize && addressValue >= begin->st_value && addressValue - begin->st_value < begin->st_size) {
        resultOffset = addressValue - begin->st_value;
        return &record.strtab[begin->st_name];
      }
      begin++;
    }
  }
  return nullptr;
}

}  // namespace

bool kotlin::porting::LookupSymbol(const void* address, char* resultBuffer, size_t resultBufferSize, ptrdiff_t& resultOffset) noexcept {
    if (!address || !resultBufferSize) return false;
  const char* result = addressToSymbol(address, resultOffset);
  if (result == nullptr) {
    return false;
  } else {
    strncpy(resultBuffer, result, resultBufferSize);
    resultBuffer[resultBufferSize - 1] = '\0';
    return true;
  }
}

#elif USE_PE_COFF_SYMBOLS

#include <windows.h>
#include <stdlib.h>
#include <string.h>

#include "KAssert.h"

namespace {

static void* mapModuleFile(HMODULE hModule) {
  DWORD bufferLength = 64;
  wchar_t* buffer = nullptr;
  for (;;) {
    auto newBuffer = (wchar_t*)std::calloc(bufferLength, sizeof(wchar_t));
    RuntimeAssert(newBuffer != nullptr, "Out of memory");
    if (buffer != nullptr) {
      std::free(buffer);
    }
    buffer = newBuffer;

    DWORD res = GetModuleFileNameW(hModule, buffer, bufferLength);
    if (res != 0 && res < bufferLength) {
      break;
    }
    const int MAX_BUFFER_SIZE = 32768; // Max path length + 1.
    if (res == bufferLength && bufferLength < MAX_BUFFER_SIZE) {
      // Buffer is too small, continue:
      bufferLength *= 2;
      continue;
    }

    // Invalid result.
    std::free(buffer);
    return nullptr;
  }

  HANDLE hFile = CreateFileW(
      /* lpFileName = */ buffer,
      /* dwDesiredAccess = */ GENERIC_READ,
      /* dwShareMode =  */ FILE_SHARE_READ,
      /* lpSecurityAttributes = */ nullptr,
      /* dwCreationDisposition = */ OPEN_EXISTING,
      /* dwFlagsAndAttributes = */ FILE_ATTRIBUTE_NORMAL,
      /* hTemplateFile = */ nullptr
  );
  std::free(buffer);
  if (hFile == INVALID_HANDLE_VALUE) {
    // Can't open module file.
    return nullptr;
  }

  HANDLE hFileMappingObject = CreateFileMapping(
      hFile,
      /* lpAttributes =  */ nullptr,
      /* flProtect = */ PAGE_READONLY,
      /* dwMaximumSizeHigh = */ 0,
      /* dwMaximumSizeLow =  */ 0,
      /* lpName = */ nullptr
  );
  if (hFileMappingObject == nullptr) {
    // Can't create file mapping.
    CloseHandle(hFile);
    return nullptr;
  }

  LPVOID mapAddress = MapViewOfFile(
      hFileMappingObject,
      /* dwDesiredAccess = */ FILE_MAP_READ,
      /* dwFileOffsetHigh = */ 0,
      /* dwFileOffsetLow = */ 0,
      /* dwNumberOfBytesToMap = */ 0
  );
  // A mapped view keeps the file mapping alive on its own.
  CloseHandle(hFileMappingObject);
  CloseHandle(hFile);
  return mapAddress;
}

class SymbolTable {
 private:

  char* imageBase = nullptr;
  IMAGE_SECTION_HEADER* sectionHeaders = nullptr;
  IMAGE_SYMBOL* symbols = nullptr;
  DWORD numberOfSymbols = 0;

  static const int SYMBOL_SHORT_NAME_LENGTH = 8;

  void getSymbolName(IMAGE_SYMBOL* sym, char* resultBuffer, size_t resultBufferSize) const {
    if (sym->N.Name.Short != 0) {
      // ShortName is not zero-terminated if its length exactly equals SYMBOL_SHORT_NAME_LENGTH.
      // Copy it to the buffer and zero-terminate explicitly:
      size_t bytesToCopy = SYMBOL_SHORT_NAME_LENGTH;
      if (bytesToCopy > resultBufferSize - 1) bytesToCopy = resultBufferSize - 1;

      memcpy(resultBuffer, sym->N.ShortName, bytesToCopy);
      resultBuffer[bytesToCopy] = '\0';
    } else {
      const char* strTable = (const char*)(symbols + numberOfSymbols);
      const char* result = strTable + sym->N.Name.Long;
      strncpy(resultBuffer, result, resultBufferSize);
      resultBuffer[resultBufferSize - 1] = '\0';
    }
  }

  const void* getSymbolAddress(IMAGE_SYMBOL* symbol) const {
    IMAGE_SECTION_HEADER* sectionHeader = &sectionHeaders[symbol->SectionNumber - 1];
    return (const void*)(imageBase + sectionHeader->VirtualAddress + symbol->Value);
  }

  // Finds symbol having nearest smaller address
  IMAGE_SYMBOL* findFunctionSymbol(const void* address) const {
    IMAGE_SYMBOL* result = nullptr;
    auto addressPtr = reinterpret_cast<uintptr_t>(address);
    auto resultPtr = reinterpret_cast<uintptr_t>(nullptr);
    for (DWORD i = 0; i < numberOfSymbols; ++i) {
      IMAGE_SYMBOL* symbol = &symbols[i];
      if (symbol->Type == 0x20) {
          auto symbolPtr = reinterpret_cast<uintptr_t>(getSymbolAddress(symbol));
          if(resultPtr < symbolPtr && symbolPtr <= addressPtr) {
            resultPtr = symbolPtr;
            result = symbol;
          }
      }
    }
    return result;
  }

 public:
  SymbolTable() {
    HMODULE hModule = nullptr;
    if (!GetModuleHandleExW(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
                            reinterpret_cast<LPCWSTR>(&kotlin::porting::LookupSymbol), &hModule)) {
      return;
    }
    imageBase = (char*)hModule;
    IMAGE_DOS_HEADER* dosHeader = (IMAGE_DOS_HEADER*)imageBase;
    RuntimeAssert(dosHeader->e_magic == IMAGE_DOS_SIGNATURE, "PE executable e_magic mismatch");

    IMAGE_NT_HEADERS* ntHeaders = (IMAGE_NT_HEADERS*)(imageBase + dosHeader->e_lfanew);
    RuntimeAssert(ntHeaders->Signature == IMAGE_NT_SIGNATURE, "PE executable NT signature mismatch");

    IMAGE_FILE_HEADER* fileHeader = &ntHeaders->FileHeader;

    sectionHeaders = (IMAGE_SECTION_HEADER*)(((char*)(fileHeader + 1)) + fileHeader->SizeOfOptionalHeader);
    if (fileHeader->PointerToSymbolTable == 0 || fileHeader->NumberOfSymbols == 0) {
      // No symbols.
      return;
    }

    // Symbol table doesn't get mapped to the memory, so we have to load it ourselves:
    char* mappedModuleFile = (char*)mapModuleFile(hModule);
    if (mappedModuleFile != nullptr) {
      symbols = (IMAGE_SYMBOL*)(mappedModuleFile + fileHeader->PointerToSymbolTable);
      numberOfSymbols = fileHeader->NumberOfSymbols;
    }
  }

  bool functionAddressToSymbol(const void* address, char* resultBuffer, size_t resultBufferSize, ptrdiff_t &resultOffset) const {
    IMAGE_SYMBOL* symbol = findFunctionSymbol(address);
    if (symbol == nullptr) {
      return false;
    } else {
      resultOffset = reinterpret_cast<ptrdiff_t>(address) - reinterpret_cast<ptrdiff_t>(getSymbolAddress(symbol));
      getSymbolName(symbol, resultBuffer, resultBufferSize);
      return true;
    }
  }

};

}  // namespace

bool kotlin::porting::LookupSymbol(const void* address, char* resultBuffer, size_t resultBufferSize, ptrdiff_t& resultOffset) noexcept {
    if (!address || !resultBufferSize) return false;
    static const SymbolTable symbols;
    return symbols.functionAddressToSymbol(address, resultBuffer, resultBufferSize, resultOffset);
}

#elif __has_include(<dlfcn.h>)

bool kotlin::porting::LookupSymbol(const void* address, char* resultBuffer, size_t resultBufferSize, ptrdiff_t& resultOffset) noexcept {
    if (!address || !resultBufferSize) return false;
    Dl_info info;
    if (dladdr(address, &info) == 0) return false;
    const char *result = nullptr;
    char symbuf[20];

    if (info.dli_sname) {
        result = info.dli_sname;
        resultOffset = reinterpret_cast<ptrdiff_t>(address) - reinterpret_cast<ptrdiff_t>(info.dli_saddr);
    } else if (info.dli_fname) {
        result = info.dli_fname;
        resultOffset = reinterpret_cast<ptrdiff_t>(address) - reinterpret_cast<ptrdiff_t>(info.dli_fbase);
    } else if (0 < std::snprintf(symbuf, sizeof(symbuf), "%p", info.dli_saddr)) {
        result = symbuf;
        resultOffset = reinterpret_cast<ptrdiff_t>(address) - reinterpret_cast<ptrdiff_t>(info.dli_saddr);
    } else {
        resultOffset = reinterpret_cast<ptrdiff_t>(address);
    }

    if (result == nullptr) {
        return false;
    } else {
        strncpy(resultBuffer, result, resultBufferSize);
        resultBuffer[resultBufferSize - 1] = '\0';
        return true;
    }
}

#else

bool kotlin::porting::LookupSymbol(const void* address, char* resultBuffer, size_t resultBufferSize, ptrdiff_t& resultOffset) noexcept {
    if (!address || !resultBufferSize) return false;
  return false;
}

#endif // USE_ELF_SYMBOLS
