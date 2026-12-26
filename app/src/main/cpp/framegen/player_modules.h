#pragma once
#include "lsfg_dll.h"
#include <memory>

namespace lsfg {
// Render sessions take one immutable reference. Replacing an import cannot change a live frame.
std::shared_ptr<const ModuleSet> playerModules();
}
