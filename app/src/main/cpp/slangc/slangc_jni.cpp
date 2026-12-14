#include <jni.h>
#include <string>
#include "slang_translate.h"

// Returns the GLSL ES 3.00 source, or a string starting with "ERROR:" and the compiler message.
extern "C" JNIEXPORT jstring JNICALL
Java_ru_playsoftware_j2meloader_engine_gl_SlangNative_translate(JNIEnv* env, jclass, jstring jsrc, jint stage) {
	const char* c = env->GetStringUTFChars(jsrc, nullptr);
	std::string src(c);
	env->ReleaseStringUTFChars(jsrc, c);
	std::string err;
	std::string out;
	try {
		out = slangToEs(src, stage, err);
	} catch (...) {
		err = "exception";
	}
	if (out.empty()) out = "ERROR:" + err;
	return env->NewStringUTF(out.c_str());
}
