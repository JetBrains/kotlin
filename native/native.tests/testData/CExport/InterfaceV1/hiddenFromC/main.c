#include <assert.h>
#include "hiddenFromC_api.h"

int main(void) {
    hiddenFromC_ExportedSymbols* api = hiddenFromC_symbols();
    assert(api->kotlin.root.hiddenfromc.visibleFunction() == 55);
    assert(api->kotlin.root.hiddenfromc.visibleInC() == 100);
    assert(api->kotlin.root.hiddenfromc.get_visibleProperty() == 42);
    api->kotlin.root.hiddenfromc.set_visibleProperty(43);
    assert(api->kotlin.root.hiddenfromc.get_visibleProperty() == 43);
    hiddenFromC_kref_hiddenfromc_Visible instance = api->kotlin.root.hiddenfromc.Visible.Visible();
    assert(api->kotlin.root.hiddenfromc.Visible.value(instance) == 19);
    api->DisposeStablePointer(instance.pinned);
    hiddenFromC_kref_hiddenfromc_Choice choice = api->kotlin.root.hiddenfromc.Choice.VISIBLE.get();
    api->DisposeStablePointer(choice.pinned);
    return 0;
}
