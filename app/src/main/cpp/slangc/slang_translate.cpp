#include "slang_translate.h"
#include <mutex>
#include <vector>
#include "glslang/Public/ShaderLang.h"
#include "SPIRV/GlslangToSpv.h"
#include "spirv_glsl.hpp"

static TBuiltInResource makeResources() {
	TBuiltInResource r = {};
	r.maxLights = 32; r.maxClipPlanes = 6; r.maxTextureUnits = 32; r.maxTextureCoords = 32; r.maxVertexAttribs = 64;
	r.maxVertexUniformComponents = 4096; r.maxVaryingFloats = 64; r.maxVertexTextureImageUnits = 32;
	r.maxCombinedTextureImageUnits = 80; r.maxTextureImageUnits = 32; r.maxFragmentUniformComponents = 4096;
	r.maxDrawBuffers = 32; r.maxVertexUniformVectors = 128; r.maxVaryingVectors = 8; r.maxFragmentUniformVectors = 16;
	r.maxVertexOutputVectors = 16; r.maxFragmentInputVectors = 15; r.minProgramTexelOffset = -8; r.maxProgramTexelOffset = 7;
	r.maxClipDistances = 8; r.maxComputeWorkGroupCountX = 65535; r.maxComputeWorkGroupCountY = 65535; r.maxComputeWorkGroupCountZ = 65535;
	r.maxComputeWorkGroupSizeX = 1024; r.maxComputeWorkGroupSizeY = 1024; r.maxComputeWorkGroupSizeZ = 64;
	r.maxComputeUniformComponents = 1024; r.maxComputeTextureImageUnits = 16; r.maxComputeImageUniforms = 8;
	r.maxComputeAtomicCounters = 8; r.maxComputeAtomicCounterBuffers = 1; r.maxVaryingComponents = 60;
	r.maxVertexOutputComponents = 64; r.maxGeometryInputComponents = 64; r.maxGeometryOutputComponents = 128;
	r.maxFragmentInputComponents = 128; r.maxImageUnits = 8; r.maxCombinedImageUnitsAndFragmentOutputs = 8;
	r.maxCombinedShaderOutputResources = 8; r.maxImageSamples = 0; r.maxVertexImageUniforms = 0; r.maxTessControlImageUniforms = 0;
	r.maxTessEvaluationImageUniforms = 0; r.maxGeometryImageUniforms = 0; r.maxFragmentImageUniforms = 8; r.maxCombinedImageUniforms = 8;
	r.maxGeometryTextureImageUnits = 16; r.maxGeometryOutputVertices = 256; r.maxGeometryTotalOutputComponents = 1024;
	r.maxGeometryUniformComponents = 1024; r.maxGeometryVaryingComponents = 64; r.maxTessControlInputComponents = 128;
	r.maxTessControlOutputComponents = 128; r.maxTessControlTextureImageUnits = 16; r.maxTessControlUniformComponents = 1024;
	r.maxTessControlTotalOutputComponents = 4096; r.maxTessEvaluationInputComponents = 128; r.maxTessEvaluationOutputComponents = 128;
	r.maxTessEvaluationTextureImageUnits = 16; r.maxTessEvaluationUniformComponents = 1024; r.maxTessPatchComponents = 120;
	r.maxPatchVertices = 32; r.maxTessGenLevel = 64; r.maxViewports = 16; r.maxVertexAtomicCounters = 0;
	r.maxTessControlAtomicCounters = 0; r.maxTessEvaluationAtomicCounters = 0; r.maxGeometryAtomicCounters = 0;
	r.maxFragmentAtomicCounters = 8; r.maxCombinedAtomicCounters = 8; r.maxAtomicCounterBindings = 1;
	r.maxVertexAtomicCounterBuffers = 0; r.maxTessControlAtomicCounterBuffers = 0; r.maxTessEvaluationAtomicCounterBuffers = 0;
	r.maxGeometryAtomicCounterBuffers = 0; r.maxFragmentAtomicCounterBuffers = 1; r.maxCombinedAtomicCounterBuffers = 1;
	r.maxAtomicCounterBufferSize = 16384; r.maxTransformFeedbackBuffers = 4; r.maxTransformFeedbackInterleavedComponents = 64;
	r.maxCullDistances = 8; r.maxCombinedClipAndCullDistances = 8; r.maxSamples = 4;
	r.maxMeshOutputVerticesNV = 256; r.maxMeshOutputPrimitivesNV = 512; r.maxMeshWorkGroupSizeX_NV = 32; r.maxMeshWorkGroupSizeY_NV = 1;
	r.maxMeshWorkGroupSizeZ_NV = 1; r.maxTaskWorkGroupSizeX_NV = 32; r.maxTaskWorkGroupSizeY_NV = 1; r.maxTaskWorkGroupSizeZ_NV = 1;
	r.maxMeshViewCountNV = 4; r.maxDualSourceDrawBuffersEXT = 1;
	r.limits.nonInductiveForLoops = 1; r.limits.whileLoops = 1; r.limits.doWhileLoops = 1;
	r.limits.generalUniformIndexing = 1; r.limits.generalAttributeMatrixVectorIndexing = 1; r.limits.generalVaryingIndexing = 1;
	r.limits.generalSamplerIndexing = 1; r.limits.generalVariableIndexing = 1; r.limits.generalConstantMatrixVectorIndexing = 1;
	return r;
}

std::string slangToEs(const std::string& src, int stage, std::string& err) {
	static std::once_flag once;
	std::call_once(once, [] { glslang::InitializeProcess(); });
	static const TBuiltInResource res = makeResources();
	EShLanguage lang = stage == 0 ? EShLangVertex : EShLangFragment;
	const char* s = src.c_str();
	glslang::TShader shader(lang);
	shader.setStrings(&s, 1);
	shader.setEnvInput(glslang::EShSourceGlsl, lang, glslang::EShClientVulkan, 100);
	shader.setEnvClient(glslang::EShClientVulkan, glslang::EShTargetVulkan_1_0);
	shader.setEnvTarget(glslang::EShTargetSpv, glslang::EShTargetSpv_1_0);
	EShMessages msgs = (EShMessages)(EShMsgSpvRules | EShMsgVulkanRules);
	if (!shader.parse(&res, 450, false, msgs)) { err = shader.getInfoLog(); return ""; }
	glslang::TProgram prog;
	prog.addShader(&shader);
	if (!prog.link(msgs)) { err = prog.getInfoLog(); return ""; }
	std::vector<unsigned int> spv0;
	glslang::GlslangToSpv(*prog.getIntermediate(lang), spv0);
	std::string firstErr;
	for (int ver : {300, 310}) {
		try {
			std::vector<unsigned int> spv = spv0;
			spirv_cross::CompilerGLSL comp(std::move(spv));
			spirv_cross::CompilerGLSL::Options o;
			o.version = ver; o.es = true;
			o.vertex.fixup_clipspace = false; o.vertex.flip_vert_y = false;
			o.fragment.default_float_precision = spirv_cross::CompilerGLSL::Options::Highp;
			o.fragment.default_int_precision = spirv_cross::CompilerGLSL::Options::Highp;
			o.emit_push_constant_as_uniform_buffer = false;
			o.emit_uniform_buffer_as_plain_uniforms = true;
			o.separate_shader_objects = false;
			comp.set_common_options(o);
			spirv_cross::ShaderResources r = comp.get_shader_resources();
			// ES 3.00 links varyings by name, so name them by location
			const auto& io = stage == 0 ? r.stage_outputs : r.stage_inputs;
			for (const auto& v : io) comp.set_name(v.id, "v_loc" + std::to_string(comp.get_decoration(v.id, spv::DecorationLocation)));
			return comp.compile();
		} catch (const std::exception& e) {
			if (firstErr.empty()) firstErr = std::string("spirv-cross: ") + e.what();
		}
	}
	err = firstErr;
	return "";
}
