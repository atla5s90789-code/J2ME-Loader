LOCAL_PATH := $(call my-dir)

# glslang (slang -> SPIR-V) + SPIRV-Cross (SPIR-V -> GLSL ES 3.00), used to translate RetroArch .slang shaders.
include $(CLEAR_VARS)
LOCAL_MODULE := slangc
GL := glslang/glslang
LOCAL_SRC_FILES := slangc_jni.cpp slang_translate.cpp \
	$(patsubst $(LOCAL_PATH)/%,%,$(wildcard $(LOCAL_PATH)/$(GL)/MachineIndependent/*.cpp)) \
	$(patsubst $(LOCAL_PATH)/%,%,$(wildcard $(LOCAL_PATH)/$(GL)/MachineIndependent/preprocessor/*.cpp)) \
	$(patsubst $(LOCAL_PATH)/%,%,$(wildcard $(LOCAL_PATH)/$(GL)/GenericCodeGen/*.cpp)) \
	$(GL)/OSDependent/Unix/ossource.cpp \
	glslang/OGLCompilersDLL/InitializeDll.cpp \
	glslang/SPIRV/GlslangToSpv.cpp glslang/SPIRV/InReadableOrder.cpp glslang/SPIRV/Logger.cpp \
	glslang/SPIRV/SpvBuilder.cpp glslang/SPIRV/SpvPostProcess.cpp glslang/SPIRV/doc.cpp glslang/SPIRV/disassemble.cpp \
	spirv-cross/spirv_cross.cpp spirv-cross/spirv_cfg.cpp spirv-cross/spirv_cross_parsed_ir.cpp \
	spirv-cross/spirv_cross_util.cpp spirv-cross/spirv_glsl.cpp spirv-cross/spirv_parser.cpp
LOCAL_C_INCLUDES := $(LOCAL_PATH)/glslang $(LOCAL_PATH)/glslang/glslang $(LOCAL_PATH)/spirv-cross
LOCAL_CPPFLAGS += -std=c++17 -O2 -fexceptions -frtti -w -DAMD_EXTENSIONS -DNV_EXTENSIONS
LOCAL_LDFLAGS += -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384
LOCAL_LDLIBS := -llog
include $(BUILD_SHARED_LIBRARY)
