#pragma once
#include <string>
// Compiles one stage of a Vulkan-flavoured GLSL (slang) shader to GLSL ES 3.00.
// stage: 0 = vertex, 1 = fragment. On failure returns an empty string and fills err.
std::string slangToEs(const std::string& src, int stage, std::string& err);
