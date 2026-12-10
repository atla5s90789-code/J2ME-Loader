LOCAL_PATH := $(call my-dir)
ENGINE := $(LOCAL_PATH)/../../../../../engine

include $(CLEAR_VARS)
LOCAL_MODULE := jvmengine
LOCAL_SRC_FILES := engine_jni.cpp \
	../../../../../engine/src/classfile.cpp \
	../../../../../engine/src/heap.cpp \
	../../../../../engine/src/interp.cpp \
	../../../../../engine/src/sched.cpp \
	../../../../../engine/src/natives.cpp \
	../../../../../engine/src/midp.cpp \
	../../../../../engine/src/m3g.cpp \
	../../../../../engine/src/png.cpp \
	../../../../../engine/src/snapshot.cpp \
	../../../../../engine/src/extras.cpp \
	../../../../../engine/src/arm.cpp \
	../../../../../engine/src/arm_core.cpp
LOCAL_C_INCLUDES := $(ENGINE)/include
LOCAL_CPPFLAGS += -std=c++17 -O2 -fexceptions
LOCAL_LDFLAGS += -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384
LOCAL_LDLIBS := -lz -llog
include $(BUILD_SHARED_LIBRARY)
