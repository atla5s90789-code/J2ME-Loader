// JNI glue between the Android app and the J2ME engine.
#include <jni.h>
#include <android/log.h>
#include <dirent.h>
#include <sys/stat.h>
#include <deque>
#include <unordered_map>
#include <unordered_set>
#include <array>
#include <mutex>
#include <atomic>
#include <chrono>
#include <cstdio>
#include "vm.h"
#include "extras.h"

using namespace jvm;

#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "JvmEngine", __VA_ARGS__)

namespace {

static std::atomic<int> g_render3d{0};
static std::atomic<int> g_textfit{1};
static std::atomic<int> g_hd{1};
struct Engine {
	VM vm;
	ZipArchive lib, app;
	Rewind rewind{60, 8};
	std::mutex evMutex;
	std::deque<std::array<int, 3>> events;
	std::map<std::string, std::vector<u1>> rms;
	std::string dataDir, manifest;
	int sw = 240, sh = 320;
	std::vector<u4> frame; int fw = 0, fh = 0;
	JavaVM* jvm = nullptr;
	jobject host = nullptr;
	JNIEnv* env = nullptr;   // valid during a native call (all callbacks are synchronous)
	jmethodID mDecImg, mPrompt, mGlyph, mDecode, mEncode, mLog, mAOpen, mAPlay, mAStop, mAClose, mAVol, mAPlaying, mHostCall;
	bool started = false;
	// memory search
	int msize = 4; std::vector<u4> maddr; std::vector<i4> mprev;
	struct Freeze { u4 addr; int size; i4 val; }; std::vector<Freeze> freezes;
	std::atomic<int> detCols{0};
	struct Forced { std::string cls, field; i4 val; }; std::vector<Forced> forced; std::mutex forcedMu;   // game flags switched on by the user (built-in cheats)
	std::unordered_map<u4, Glyph> glyphCache; std::unordered_set<u4> glyphMiss;
	~Engine() {}
};

std::string rmsPath(Engine* e, const std::string& n) {
	std::string f; for (char c : n) f += (isalnum((u1)c) || c == '_' || c == '-') ? c : '_';
	return e->dataDir + "/" + f + ".rms";
}
void persistRms(Engine* e, const std::string& name) {
	auto it = e->rms.find(name);
	std::string p = rmsPath(e, name);
	if (e->vm.host.log) e->vm.host.log(1, "RMS " + std::string(it == e->rms.end() ? "delete " : "write ") + name + (it == e->rms.end() ? "" : " (" + std::to_string(it->second.size()) + " bytes)"));
	if (it == e->rms.end()) { remove(p.c_str()); return; }
	FILE* f = fopen(p.c_str(), "wb"); if (!f) return;
	u4 nl = (u4)name.size(); fwrite(&nl, 4, 1, f); fwrite(name.data(), 1, nl, f);
	fwrite(it->second.data(), 1, it->second.size(), f); fclose(f);
}
void loadRmsDir(Engine* e) {
	DIR* d = opendir(e->dataDir.c_str()); if (!d) return;
	while (dirent* de = readdir(d)) {
		std::string fn = de->d_name;
		if (fn.size() < 5 || fn.substr(fn.size() - 4) != ".rms") continue;
		FILE* f = fopen((e->dataDir + "/" + fn).c_str(), "rb"); if (!f) continue;
		u4 nl = 0; if (fread(&nl, 4, 1, f) == 1 && nl < 256) {
			std::string name(nl, 0); if (fread(&name[0], 1, nl, f) == nl) {
				std::vector<u1> data; u1 buf[4096]; size_t n;
				while ((n = fread(buf, 1, sizeof buf, f)) > 0) data.insert(data.end(), buf, buf + n);
				e->rms[name] = data;
			}
		}
		fclose(f);
	}
	closedir(d);
}

jstring jstr(JNIEnv* env, const std::string& s) { return env->NewStringUTF(s.c_str()); }

}  // namespace

extern "C" {


static i4 memRead(VM& vm, u4 a, int size) {
	if (a + size > vm.memSize) return 0;
	if (size == 1) return *(int8_t*)(vm.mem + a);
	if (size == 2) return *(int16_t*)(vm.mem + a);
	return *(i4*)(vm.mem + a);
}
static void memWrite(VM& vm, u4 a, int size, i4 v) {
	if (a + size > vm.memSize) return;
	if (size == 1) *(int8_t*)(vm.mem + a) = (int8_t)v; else if (size == 2) *(int16_t*)(vm.mem + a) = (int16_t)v; else *(i4*)(vm.mem + a) = v;
}
#define FN(ret, name) JNIEXPORT ret JNICALL Java_ru_playsoftware_j2meloader_engine_NativeEngine_##name

// ---- text dump / translation -------------------------------------------------------------------
static std::u16string utf8ToU16(const std::string& s) {
	std::u16string o;
	for (size_t i = 0; i < s.size();) {
		unsigned c = (u1)s[i];
		unsigned cp; int n;
		if (c < 0x80) { cp = c; n = 1; } else if ((c >> 5) == 6) { cp = c & 0x1F; n = 2; } else if ((c >> 4) == 14) { cp = c & 0x0F; n = 3; } else if ((c >> 3) == 30) { cp = c & 7; n = 4; } else { i++; continue; }
		for (int j = 1; j < n && i + j < s.size(); j++) cp = (cp << 6) | ((u1)s[i + j] & 0x3F);
		i += n;
		if (cp >= 0x10000) { cp -= 0x10000; o += (char16_t)(0xD800 + (cp >> 10)); o += (char16_t)(0xDC00 + (cp & 0x3FF)); } else o += (char16_t)cp;
	}
	return o;
}
static std::u16string unesc(const std::u16string& s) {
	std::u16string o;
	for (size_t i = 0; i < s.size(); i++) {
		if (s[i] == '\\' && i + 1 < s.size()) { char16_t c = s[++i]; o += c == 'n' ? u'\n' : c == 't' ? u'\t' : c == 'r' ? u'\r' : c; } else o += s[i];
	}
	return o;
}
// "orig<TAB>translation" per line (\n \t \r \\ escaped); empty translation = unchanged
static int textAddTsv(Engine* e, const std::string& data) {
	int n = 0; size_t pos = 0;
	std::lock_guard<std::mutex> lk(e->vm.text.mu);
	while (pos <= data.size()) {
		size_t nl = data.find('\n', pos); if (nl == std::string::npos) nl = data.size();
		std::string line = data.substr(pos, nl - pos); pos = nl + 1;
		if (!line.empty() && line.back() == '\r') line.pop_back();
		size_t tab = line.find('\t'); if (tab == std::string::npos || line[0] == '#') continue;
		std::u16string k = unesc(utf8ToU16(line.substr(0, tab))), v = unesc(utf8ToU16(line.substr(tab + 1)));
		if (k.empty() || v.empty() || k == v) continue;
		e->vm.text.map[k] = v; e->vm.text.seen.insert(v); n++;
	}
	return n;
}

FN(jlong, nCreate)(JNIEnv* env, jclass, jstring jlib, jstring japp, jstring jmidlet, jstring jdata, jint w, jint h, jobject host) {
	Engine* e = new Engine();
	const char* l = env->GetStringUTFChars(jlib, nullptr); std::string libp = l; env->ReleaseStringUTFChars(jlib, l);
	const char* a = env->GetStringUTFChars(japp, nullptr); std::string appp = a; env->ReleaseStringUTFChars(japp, a);
	const char* m = env->GetStringUTFChars(jmidlet, nullptr); std::string midlet = m; env->ReleaseStringUTFChars(jmidlet, m);
	const char* d = env->GetStringUTFChars(jdata, nullptr); e->dataDir = d; env->ReleaseStringUTFChars(jdata, d);
	mkdir(e->dataDir.c_str(), 0775);
	e->sw = w; e->sh = h;
	env->GetJavaVM(&e->jvm);
	e->host = env->NewGlobalRef(host);
	jclass hc = env->GetObjectClass(host);
	e->mGlyph = env->GetMethodID(hc, "glyph", "(IIZ)[I");
	e->mDecode = env->GetMethodID(hc, "decode", "([BLjava/lang/String;)[C");
	e->mEncode = env->GetMethodID(hc, "encode", "([CLjava/lang/String;)[B");
	e->mLog = env->GetMethodID(hc, "log", "(ILjava/lang/String;)V");
	e->mDecImg = env->GetMethodID(hc, "decodeImage", "([B)[I");
	e->mPrompt = env->GetMethodID(hc, "prompt", "(Ljava/lang/String;Ljava/lang/String;II)Ljava/lang/String;");
	e->mHostCall = env->GetMethodID(hc, "hostCall", "(Ljava/lang/String;[B)[B");
	e->mAOpen = env->GetMethodID(hc, "audioOpen", "([BLjava/lang/String;)I");
	e->mAPlay = env->GetMethodID(hc, "audioPlay", "(II)V");
	e->mAStop = env->GetMethodID(hc, "audioStop", "(I)V");
	e->mAClose = env->GetMethodID(hc, "audioClose", "(I)V");
	e->mAVol = env->GetMethodID(hc, "audioVolume", "(II)V");
	e->mAPlaying = env->GetMethodID(hc, "audioPlaying", "(I)Z");
	e->env = env;
	if (!e->lib.open(libp)) { LOG("cannot open engine lib %s", libp.c_str()); env->DeleteGlobalRef(e->host); delete e; return 0; }
	if (!e->app.open(appp)) { LOG("cannot open app jar %s", appp.c_str()); env->DeleteGlobalRef(e->host); delete e; return 0; }
	std::vector<u1> mf; if (e->app.read("META-INF/MANIFEST.MF", mf)) {
		std::string raw(mf.begin(), mf.end()), un;
		for (size_t i = 0; i < raw.size(); i++) {
			if (raw[i] == '\r' && i + 2 < raw.size() && raw[i + 1] == '\n' && raw[i + 2] == ' ') { i += 2; continue; }
			if (raw[i] == '\n' && i + 1 < raw.size() && raw[i + 1] == ' ') { i += 1; continue; }
			un += raw[i];
		}
		e->manifest = un;
	}
	loadRmsDir(e);
	{   // a JAR rebuilt by the text editor carries its translation table
		std::vector<u1> tr;
		if (e->app.read("META-INF/jl-translate.tsv", tr)) {
			if (textAddTsv(e, std::string(tr.begin(), tr.end())) > 0) e->vm.text.apply = true;
		}
	}

	VM& vm = e->vm;
	vm.host.log = [e](int lv, const std::string& s) {
		JNIEnv* en = e->env; if (!en) return;
		jstring js = en->NewStringUTF(s.c_str()); en->CallVoidMethod(e->host, e->mLog, lv, js); en->DeleteLocalRef(js);
	};
	vm.host.decodeImage = [e](const u1* d, int n, int& w, int& h, std::vector<u4>& argb) -> bool {
		JNIEnv* en = e->env; if (!en || !e->mDecImg) return false;
		jbyteArray ja = en->NewByteArray(n); en->SetByteArrayRegion(ja, 0, n, (const jbyte*)d);
		jintArray r = (jintArray)en->CallObjectMethod(e->host, e->mDecImg, ja);
		en->DeleteLocalRef(ja);
		if (en->ExceptionCheck()) { en->ExceptionClear(); return false; }
		if (!r) return false;
		jsize len = en->GetArrayLength(r);
		if (len < 2) { en->DeleteLocalRef(r); return false; }
		std::vector<jint> tmp(len); en->GetIntArrayRegion(r, 0, len, tmp.data()); en->DeleteLocalRef(r);
		w = tmp[0]; h = tmp[1];
		if (w <= 0 || h <= 0 || (long)w * h != len - 2) return false;
		argb.assign((size_t)w * h, 0);
		for (int i = 0; i < w * h; i++) argb[i] = (u4)tmp[2 + i];
		return true;
	};
	vm.host.prompt = [e](const std::string& t, const std::string& i, int mx, int cons, std::string& out) -> bool {
		JNIEnv* en = e->env; if (!en || !e->mPrompt) return false;
		jstring jt = en->NewStringUTF(t.c_str()), ji = en->NewStringUTF(i.c_str());
		jstring r = (jstring)en->CallObjectMethod(e->host, e->mPrompt, jt, ji, mx, cons);
		en->DeleteLocalRef(jt); en->DeleteLocalRef(ji);
		if (en->ExceptionCheck()) { en->ExceptionClear(); return false; }
		if (!r) return false;
		const char* c = en->GetStringUTFChars(r, nullptr); out = c ? c : ""; if (c) en->ReleaseStringUTFChars(r, c);
		en->DeleteLocalRef(r); return true;
	};
	vm.host.loadClassBytes = [e](const std::string& n, std::vector<u1>& out, bool& isLib) {
		std::string f = n + ".class";
		if (e->lib.read(f, out)) { isLib = true; return true; }
		isLib = false; return e->app.read(f, out);
	};
	vm.host.loadResource = [e](const std::string& p, std::vector<u1>& out) {
		std::string f = p.size() && p[0] == '/' ? p.substr(1) : p;
		return e->app.read(f, out);
	};
	vm.host.listResources = [e]() { return e->app.names(); };
	vm.host.getProperty = [e](const std::string& k, bool& f) -> std::string {
		f = true;
		if (k == "engine.render3d") return std::to_string(g_render3d.load());
		if (k == "engine.textfit") return std::to_string(g_textfit.load());
		if (k.compare(0, 4, "app:") == 0) {
			std::string key = k.substr(4) + ": ", m = "\n" + e->manifest;
			size_t p = m.find("\n" + key);
			if (p != std::string::npos) { size_t b = p + 1 + key.size(), en = m.find_first_of("\r\n", b); return m.substr(b, en - b); }
			// Gameloft titles read JAD-only attributes and crash on null
			if (k == "app:DevCredit") return "0";
			if (k.compare(4, 11, "URL-ORANGE") == 0 || k.compare(4, 11, "IGP-VERSION") == 0 || k.compare(4, 6, "IGP-BS") == 0) return "0";
			if (k.compare(4, 4, "URL-") == 0 || k.compare(4, 4, "IGP-") == 0) return "";
			f = false; return "";
		}
		if (k == "microedition.location.version") return "1.0";
		if (k == "microedition.io.file.FileConnection.version") return "1.0";
		if (k == "microedition.media.version") return "1.1";
		if (k == "supports.mixing") return "true";
		if (k == "supports.audio.capture") return "true";
		if (k == "supports.video.capture") return "true";
		if (k == "supports.recording") return "true";
		if (k == "audio.encodings") return "encoding=audio/wav encoding=pcm";
		if (k == "video.snapshot.encodings") return "encoding=jpeg encoding=png";
		if (k == "video.encodings") return "encoding=rgb565";
		if (k == "wireless.messaging.version") return "1.1";
		if (k == "wireless.messaging.sms.smsc") return "+0000000000";
		if (k == "bluetooth.api.version") return "1.1";
		if (k == "bluetooth.l2cap.receiveMTU.max") return "672";
		if (k == "bluetooth.connected.devices.max") return "7";
		if (k == "bluetooth.connected.inquiry") return "true";
		if (k == "bluetooth.connected.inquiry.scan") return "true";
		if (k == "bluetooth.connected.page") return "true";
		if (k == "bluetooth.connected.page.scan") return "true";
		if (k == "bluetooth.master.switch") return "false";
		if (k == "bluetooth.sd.attr.retrievable.max") return "8";
		if (k == "bluetooth.sd.trans.max") return "1";
		if (k == "fileconn.dir.photos") return "file:///root1/Photos/";
		if (k == "fileconn.dir.videos") return "file:///root1/Videos/";
		if (k == "fileconn.dir.graphics") return "file:///root1/Graphics/";
		if (k == "fileconn.dir.tones") return "file:///root1/Tones/";
		if (k == "fileconn.dir.music") return "file:///root1/Music/";
		if (k == "fileconn.dir.recordings") return "file:///root1/Recordings/";
		if (k == "fileconn.dir.memorycard") return "file:///root1/";
		if (k == "fileconn.dir.private") return "file:///root1/private/";
		if (k == "microedition.platform") return "Nokia6233/05.10";
		if (k == "microedition.encoding") return "UTF-8";
		if (k == "microedition.locale") return "en-US";
		if (k == "microedition.profiles") return "MIDP-2.0";
		if (k == "microedition.configuration") return "CLDC-1.1";
		if (k == "microedition.commports") return "";
		if (k == "file.separator") return "/";
		if (k == "os.name") return "Linux (Android)";
		f = false; return "";
	};
	vm.host.glyph = [e](u2 ch, int px, bool bold, Glyph& g) -> bool {
		u4 key = ((u4)px << 17) | ((u4)bold << 16) | ch;
		auto hit = e->glyphCache.find(key); if (hit != e->glyphCache.end()) { g = hit->second; return true; }
		if (e->glyphMiss.count(key)) return false;
		JNIEnv* en = e->env; if (!en) return false;
		jintArray r = (jintArray)en->CallObjectMethod(e->host, e->mGlyph, (jint)ch, (jint)px, (jboolean)bold);
		if (!r) { e->glyphMiss.insert(key); return false; }
		jsize n = en->GetArrayLength(r);
		if (n < 5) { en->DeleteLocalRef(r); e->glyphMiss.insert(key); return false; }
		std::vector<jint> v(n); en->GetIntArrayRegion(r, 0, n, v.data()); en->DeleteLocalRef(r);
		g.w = v[0]; g.h = v[1]; g.bx = v[2]; g.by = v[3]; g.adv = v[4];
		g.a.resize((size_t)g.w * g.h);
		for (size_t i = 0; i < g.a.size() && 5 + i < (size_t)n; i++) g.a[i] = (u1)v[5 + i];
		e->glyphCache[key] = g;
		return true;
	};
	vm.host.decode = [e](const std::string& enc, const u1* d, int n, std::vector<u2>& out) -> bool {
		JNIEnv* en = e->env; if (!en || enc.empty()) return false;
		std::string up; for (char c : enc) up += (char)toupper(c);
		if (up == "UTF-8" || up == "UTF8" || up == "ISO-8859-1") return false;
		jbyteArray b = en->NewByteArray(n); en->SetByteArrayRegion(b, 0, n, (const jbyte*)d);
		jstring je = en->NewStringUTF(enc.c_str());
		jcharArray r = (jcharArray)en->CallObjectMethod(e->host, e->mDecode, b, je);
		en->DeleteLocalRef(b); en->DeleteLocalRef(je);
		if (!r) { if (en->ExceptionCheck()) en->ExceptionClear(); return false; }
		jsize cn = en->GetArrayLength(r); out.resize(cn);
		en->GetCharArrayRegion(r, 0, cn, (jchar*)out.data()); en->DeleteLocalRef(r); return true;
	};
	vm.host.encode = [e](const std::string& enc, const u2* c, int n, std::vector<u1>& out) -> bool {
		JNIEnv* en = e->env; if (!en || enc.empty()) return false;
		std::string up; for (char ch : enc) up += (char)toupper(ch);
		if (up == "UTF-8" || up == "UTF8" || up == "ISO-8859-1") return false;
		jcharArray ca = en->NewCharArray(n); en->SetCharArrayRegion(ca, 0, n, (const jchar*)c);
		jstring je = en->NewStringUTF(enc.c_str());
		jbyteArray r = (jbyteArray)en->CallObjectMethod(e->host, e->mEncode, ca, je);
		en->DeleteLocalRef(ca); en->DeleteLocalRef(je);
		if (!r) { if (en->ExceptionCheck()) en->ExceptionClear(); return false; }
		jsize bn = en->GetArrayLength(r); out.resize(bn);
		en->GetByteArrayRegion(r, 0, bn, (jbyte*)out.data()); en->DeleteLocalRef(r); return true;
	};
	vm.host.pollEvent = [e](int* ev) {
		std::lock_guard<std::mutex> g(e->evMutex);
		if (e->events.empty()) return false;
		for (int i = 0; i < 3; i++) ev[i] = e->events.front()[i];
		e->events.pop_front(); return true;
	};
	vm.host.onFlush = [e](const u4* p, int w, int h) { e->frame.assign(p, p + (size_t)w * h); e->fw = w; e->fh = h; };
	vm.host.screenProp = [e](int which) { return which == 0 ? e->sw : which == 1 ? e->sh : g_hd.load(); };
	vm.host.rmsLoad = [e](const std::string& n, std::vector<u1>& o) { auto it = e->rms.find(n); if (it == e->rms.end()) return false; o = it->second; return true; };
	vm.host.rmsSave = [e](const std::string& n, const std::vector<u1>& d) { e->rms[n] = d; persistRms(e, n); };
	vm.host.rmsDelete = [e](const std::string& n) { e->rms.erase(n); persistRms(e, n); };
	vm.host.rmsList = [e]() { std::vector<std::string> l; for (auto& k : e->rms) l.push_back(k.first); return l; };
	vm.host.audioOpen = [e](const std::vector<u1>& d, const std::string& t) -> int {
		JNIEnv* en = e->env; if (!en) return -1;
		jbyteArray b = en->NewByteArray((jsize)d.size()); en->SetByteArrayRegion(b, 0, (jsize)d.size(), (const jbyte*)d.data());
		jstring js = en->NewStringUTF(t.c_str());
		int r = en->CallIntMethod(e->host, e->mAOpen, b, js); en->DeleteLocalRef(b); en->DeleteLocalRef(js); return r;
	};
	vm.host.hostCall = [e](const std::string& op, const std::vector<u1>& in, std::vector<u1>& out) -> bool {
		JNIEnv* en = e->env; if (!en || !e->mHostCall) return false;
		jstring jo = en->NewStringUTF(op.c_str());
		jbyteArray jb = en->NewByteArray((jsize)in.size());
		if (!in.empty()) en->SetByteArrayRegion(jb, 0, (jsize)in.size(), (const jbyte*)in.data());
		jbyteArray r = (jbyteArray)en->CallObjectMethod(e->host, e->mHostCall, jo, jb);
		en->DeleteLocalRef(jo); en->DeleteLocalRef(jb);
		if (en->ExceptionCheck()) { en->ExceptionClear(); return false; }
		if (!r) return false;
		jsize n = en->GetArrayLength(r); out.resize((size_t)n);
		if (n) en->GetByteArrayRegion(r, 0, n, (jbyte*)out.data());
		en->DeleteLocalRef(r); return true;
	};
	vm.host.audioPlay = [e](int h, int loops) { e->env->CallVoidMethod(e->host, e->mAPlay, h, loops); };
	vm.host.audioStop = [e](int h) { e->env->CallVoidMethod(e->host, e->mAStop, h); };
	vm.host.audioClose = [e](int h) { e->env->CallVoidMethod(e->host, e->mAClose, h); };
	vm.host.audioVolume = [e](int h, int l) { e->env->CallVoidMethod(e->host, e->mAVol, h, l); };
	vm.host.audioPlaying = [e](int h) -> bool { return e->env->CallBooleanMethod(e->host, e->mAPlaying, h); };

	// warm the glyph cache so the first frames don't stall on JNI text rendering
	{ Glyph g; for (int px : {12, 16, 20}) for (int bold = 0; bold < 2; bold++) for (u2 ch = 32; ch < 127; ch++) vm.host.glyph(ch, px, bold != 0, g); }
	if (!vm.init(48 * 1024 * 1024)) { env->DeleteGlobalRef(e->host); delete e; return 0; }
	for (const char* c : {"java/lang/Object", "java/lang/Class", "java/lang/String", "java/lang/Throwable", "java/lang/Thread", "java/lang/System"})
		if (!vm.findClass(c)) { LOG("missing core class %s", c); env->DeleteGlobalRef(e->host); delete e; return 0; }
	Class* boot = vm.findClass("jvm/Boot");
	Method* mm = boot ? vm.findMethod(boot, "main", "([Ljava/lang/String;)V") : nullptr;
	if (!mm) { LOG("jvm/Boot missing"); env->DeleteGlobalRef(e->host); delete e; return 0; }
	Ref tobj = vm.allocObject(vm.cThread); vm.pins.push_back(tobj);
	Ref args = vm.allocArray(vm.arrayClassOf("[Ljava/lang/String;"), 1);
	vm.pins.push_back(args);
	Ref s = vm.newString(midlet); ((u4*)vm.arrData(args))[0] = s;
	u4 av[1] = {args};
	Thread* t = vm.spawn(tobj, mm, av, 1);
	if (t && vm.classInit[boot->id] == 0) vm.initClass(*t, boot);
	vm.pins.clear();
	e->env = nullptr;
	return (jlong)(intptr_t)e;
}

FN(jint, nFrame)(JNIEnv* env, jclass, jlong h, jint dtMs, jint budgetUs) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return 0;
	e->env = env; VM& vm = e->vm;
	auto t0 = std::chrono::steady_clock::now();
	for (auto& f : e->freezes) memWrite(vm, f.addr, f.size, f.val);
	{
		std::lock_guard<std::mutex> g(e->forcedMu);
		for (auto& f : e->forced) {   // rewritten every frame because the game may reset its own flag
			auto it = vm.classByName.find(f.cls);
			if (it == vm.classByName.end() || !it->second || vm.classInit[it->second->id] == 0) continue;
			for (Field& fd : it->second->fields)
				if ((fd.access & ACC_STATIC) && fd.name == f.field && !fd.isWide && !fd.isRef) { *vm.staticPtr(fd.slot) = (u4)f.val; break; }
		}
	}
	{
		auto it = vm.classByName.find("javax/microedition/lcdui/Graphics");
		if (it != vm.classByName.end() && it->second && vm.classInit[it->second->id] != 0)
			for (Field& fd : it->second->fields)
				if ((fd.access & ACC_STATIC) && fd.name == "detCols" && !fd.isWide && !fd.isRef) { e->detCols = (int)*vm.staticPtr(fd.slot); break; }
	}
	u4 target = vm.now + (u4)dtMs;
	while (vm.now < target && !vm.exitRequested) {
		u4 step = std::min<u4>(8, target - vm.now);
		vm.now += step;
		for (int i = 0; i < 40; i++) {
			vm.run(20000);
			if (!vm.hasRunnable()) break;
			auto us = std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now() - t0).count();
			if (us > budgetUs) break;
		}
	}
	e->env = nullptr;
	return (jint)vm.frames;
}

FN(jint, nFrameSize)(JNIEnv*, jclass, jlong h) { Engine* e = (Engine*)(intptr_t)h; return e ? (e->fw << 16) | e->fh : 0; }
FN(jboolean, nCopyFrame)(JNIEnv* env, jclass, jlong h, jintArray out) {
	Engine* e = (Engine*)(intptr_t)h; if (!e || e->frame.empty()) return JNI_FALSE;
	if ((size_t)env->GetArrayLength(out) < e->frame.size()) return JNI_FALSE;
	env->SetIntArrayRegion(out, 0, (jsize)e->frame.size(), (const jint*)e->frame.data()); return JNI_TRUE;
}
FN(void, nEvent)(JNIEnv*, jclass, jlong h, jint type, jint a, jint b) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return;
	std::lock_guard<std::mutex> g(e->evMutex);
	if (e->events.size() < 256) e->events.push_back({type, a, b});
}
FN(jboolean, nExited)(JNIEnv*, jclass, jlong h) { Engine* e = (Engine*)(intptr_t)h; return e && e->vm.exitRequested; }

static const u4 STATE_MAGIC = 0x4A32534D;  // "J2SM"
FN(jboolean, nSave)(JNIEnv* env, jclass, jlong h, jstring jpath) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return JNI_FALSE;
	const char* p = env->GetStringUTFChars(jpath, nullptr); std::string path = p; env->ReleaseStringUTFChars(jpath, p);
	std::vector<u1> st; e->vm.saveState(st);
	std::string tmp = path + ".tmp"; FILE* f = fopen(tmp.c_str(), "wb"); if (!f) return JNI_FALSE;
	u4 magic = STATE_MAGIC, nr = (u4)e->rms.size();
	fwrite(&magic, 4, 1, f); fwrite(&nr, 4, 1, f);
	for (auto& kv : e->rms) {
		u4 nl = (u4)kv.first.size(), dl = (u4)kv.second.size();
		fwrite(&nl, 4, 1, f); fwrite(kv.first.data(), 1, nl, f); fwrite(&dl, 4, 1, f); fwrite(kv.second.data(), 1, dl, f);
	}
	u4 sl = (u4)st.size(); fwrite(&sl, 4, 1, f); fwrite(st.data(), 1, sl, f);
	bool ok = fclose(f) == 0 && rename(tmp.c_str(), path.c_str()) == 0;
	return ok;
}
FN(jboolean, nLoad)(JNIEnv* env, jclass, jlong h, jstring jpath) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return JNI_FALSE;
	const char* p = env->GetStringUTFChars(jpath, nullptr); std::string path = p; env->ReleaseStringUTFChars(jpath, p);
	FILE* f = fopen(path.c_str(), "rb"); if (!f) return JNI_FALSE;
	u4 magic = 0, nr = 0; std::map<std::string, std::vector<u1>> rms; bool ok = true;
	if (fread(&magic, 4, 1, f) != 1 || magic != STATE_MAGIC || fread(&nr, 4, 1, f) != 1 || nr > 4096) ok = false;
	for (u4 i = 0; ok && i < nr; i++) {
		u4 nl = 0, dl = 0; std::string name; std::vector<u1> d;
		if (fread(&nl, 4, 1, f) != 1 || nl > 256) { ok = false; break; }
		name.resize(nl); if (fread(&name[0], 1, nl, f) != nl || fread(&dl, 4, 1, f) != 1 || dl > (64u << 20)) { ok = false; break; }
		d.resize(dl); if (fread(d.data(), 1, dl, f) != dl) { ok = false; break; }
		rms[name] = d;
	}
	std::vector<u1> st; u4 sl = 0;
	if (ok && (fread(&sl, 4, 1, f) != 1 || sl > (256u << 20))) ok = false;
	if (ok) { st.resize(sl); if (fread(st.data(), 1, sl, f) != sl) ok = false; }
	fclose(f);
	if (!ok) return JNI_FALSE;
	e->env = env;
	bool r = e->vm.loadState(st);
	e->env = nullptr;
	if (r) {
		// The game's own saves (RMS) are NOT rolled back by loading a state: they live on disk and the in-VM copies
		// are re-read from there (RecordStore.sync). The RMS stored inside the state file is kept only for old files.
		(void)rms;
		{ std::lock_guard<std::mutex> g(e->evMutex); e->events.clear(); e->events.push_back({7, 0, 0}); }
		e->rewind.clear();
	}
	return r;
}

FN(void, nTextConfig)(JNIEnv*, jclass, jlong h, jboolean capture, jboolean apply, jboolean keepJar, jboolean keepSize) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return;
	std::lock_guard<std::mutex> lk(e->vm.text.mu);
	e->vm.text.capture = capture;
	e->vm.text.keepSize = keepSize;
	e->vm.text.apply = apply || (keepJar && !e->vm.text.map.empty());
}
FN(void, nTextSetMap)(JNIEnv* env, jclass, jlong h, jobjectArray keys, jobjectArray vals, jboolean clear) {
	Engine* e = (Engine*)(intptr_t)h; if (!e || !keys || !vals) return;
	jsize n = env->GetArrayLength(keys);
	std::vector<std::pair<std::u16string, std::u16string>> tmp;
	for (jsize i = 0; i < n; i++) {
		jstring k = (jstring)env->GetObjectArrayElement(keys, i), v = (jstring)env->GetObjectArrayElement(vals, i);
		if (k && v) {
			const jchar* kc = env->GetStringChars(k, nullptr); const jchar* vc = env->GetStringChars(v, nullptr);
			std::u16string ks((const char16_t*)kc, env->GetStringLength(k)), vs((const char16_t*)vc, env->GetStringLength(v));
			env->ReleaseStringChars(k, kc); env->ReleaseStringChars(v, vc);
			if (!ks.empty() && !vs.empty()) tmp.emplace_back(ks, vs);   // value == key means: no replacement
		}
		if (k) env->DeleteLocalRef(k); if (v) env->DeleteLocalRef(v);
	}
	std::lock_guard<std::mutex> lk(e->vm.text.mu);
	if (clear) e->vm.text.map.clear();
	for (auto& p : tmp) { if (p.first == p.second) e->vm.text.map.erase(p.first); else { e->vm.text.map[p.first] = p.second; e->vm.text.seen.insert(p.second); } }
}
// texts found since the last call
FN(jobjectArray, nTextTake)(JNIEnv* env, jclass, jlong h) {
	Engine* e = (Engine*)(intptr_t)h;
	jclass sc = env->FindClass("java/lang/String");
	if (!e) return env->NewObjectArray(0, sc, nullptr);
	std::vector<std::u16string> out;
	{
		std::lock_guard<std::mutex> lk(e->vm.text.mu);
		TextHook& t = e->vm.text;
		for (; t.taken < t.log.size(); t.taken++) out.push_back(t.log[t.taken]);
	}
	jobjectArray r = env->NewObjectArray((jsize)out.size(), sc, nullptr);
	for (size_t i = 0; i < out.size(); i++) { jstring js = env->NewString((const jchar*)out[i].data(), (jsize)out[i].size()); env->SetObjectArrayElement(r, (jsize)i, js); env->DeleteLocalRef(js); }
	return r;
}

// Live update on the engine thread: strings already in memory are changed in place. Returns, per entry, whether the
// change is visible without restarting (strings were patched, or the game draws that text with drawString on the spot).
FN(jbooleanArray, nTextLive)(JNIEnv* env, jclass, jlong h, jobjectArray keys, jobjectArray froms, jobjectArray tos) {
	Engine* e = (Engine*)(intptr_t)h;
	jsize n = keys ? env->GetArrayLength(keys) : 0;
	jbooleanArray r = env->NewBooleanArray(n);
	if (!e || n == 0) return r;
	auto get = [&](jobjectArray a, jsize i) { jstring s = (jstring)env->GetObjectArrayElement(a, i); std::u16string o; if (s) { const jchar* c = env->GetStringChars(s, nullptr); o.assign((const char16_t*)c, env->GetStringLength(s)); env->ReleaseStringChars(s, c); env->DeleteLocalRef(s); } return o; };
	std::vector<std::pair<std::u16string, std::u16string>> pairs; std::vector<std::u16string> ks;
	for (jsize i = 0; i < n; i++) { ks.push_back(get(keys, i)); pairs.emplace_back(get(froms, i), get(tos, i)); }
	std::vector<int> counts;
	e->vm.replaceStrings(pairs, counts);
	std::unordered_map<std::u16string, std::u16string> want; std::unordered_set<std::u16string> tableOk;
	for (jsize i = 0; i < n; i++) want[ks[i]] = pairs[i].second;
	e->vm.liveTables(want, tableOk);
	std::vector<jboolean> ok(n);
	{
		std::lock_guard<std::mutex> lk(e->vm.text.mu);
		for (jsize i = 0; i < n; i++) ok[i] = counts[i] > 0 || tableOk.count(ks[i]) || e->vm.text.drawn.count(ks[i]) ? JNI_TRUE : JNI_FALSE;
	}
	env->SetBooleanArrayRegion(r, 0, n, ok.data());
	return r;
}

FN(void, nSetProps)(JNIEnv* env, jclass, jlong h, jstring props) {
	Engine* e = (Engine*)(intptr_t)h; if (!e || !props) return;
	const char* c = env->GetStringUTFChars(props, nullptr);
	std::string s = c ? c : ""; if (c) env->ReleaseStringUTFChars(props, c);
	// accept "key: value" and "key=value" lines
	std::string out, line;
	for (size_t i = 0; i <= s.size(); i++) {
		if (i == s.size() || s[i] == '\n' || s[i] == '\r') {
			size_t a = line.find_first_not_of(" \t");
			if (a != std::string::npos) {
				line = line.substr(a);
				size_t col = line.find(':'), eq = line.find('=');
				if (col == std::string::npos && eq != std::string::npos) { line[eq] = ':'; col = eq; }
				if (col != std::string::npos) {
					std::string k = line.substr(0, col), v = line.substr(col + 1);
					while (!k.empty() && (k.back() == ' ' || k.back() == '\t')) k.pop_back();
					size_t b = v.find_first_not_of(" \t"); v = b == std::string::npos ? "" : v.substr(b);
					out += "\n" + k + ": " + v;
				}
			}
			line.clear();
		} else line += s[i];
	}
	e->manifest += out + "\n";
}

FN(jint, nMemFirst)(JNIEnv*, jclass, jlong h, jint size, jboolean unknown, jint value) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return 0;
	VM& vm = e->vm; e->msize = size; e->maddr.clear(); e->mprev.clear();
	auto range = [&](u4 lo, u4 hi) {
		lo = (lo + size - 1) / size * size;
		for (u4 a = lo; a + size <= hi && e->maddr.size() < 3000000; a += size) {
			i4 v = memRead(vm, a, size);
			if (unknown || v == value) { e->maddr.push_back(a); e->mprev.push_back(v); }
		}
	};
	range(16, vm.staticTop); range(vm.heapStart, vm.heapTop);
	return (jint)e->maddr.size();
}
FN(jint, nMemNext)(JNIEnv*, jclass, jlong h, jint mode, jint value) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return 0;
	VM& vm = e->vm; size_t o = 0;
	for (size_t i = 0; i < e->maddr.size(); i++) {
		i4 v = memRead(vm, e->maddr[i], e->msize), p = e->mprev[i]; bool keep;
		switch (mode) { case 0: keep = v == value; break; case 1: keep = v != p; break; case 2: keep = v == p; break; case 3: keep = v > p; break; default: keep = v < p; break; }
		if (keep) { e->maddr[o] = e->maddr[i]; e->mprev[o] = v; o++; }
	}
	e->maddr.resize(o); e->mprev.resize(o);
	return (jint)o;
}
FN(jintArray, nMemGet)(JNIEnv* env, jclass, jlong h, jint max) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return nullptr;
	int n = (int)std::min<size_t>(e->maddr.size(), (size_t)max);
	std::vector<jint> out((size_t)n * 2);
	for (int i = 0; i < n; i++) { out[i * 2] = (jint)e->maddr[i]; out[i * 2 + 1] = memRead(e->vm, e->maddr[i], e->msize); }
	jintArray r = env->NewIntArray(n * 2); env->SetIntArrayRegion(r, 0, n * 2, out.data()); return r;
}
FN(void, nMemSet)(JNIEnv*, jclass, jlong h, jint addr, jint size, jint value) {
	Engine* e = (Engine*)(intptr_t)h; if (e) memWrite(e->vm, (u4)addr, size, value);
}
FN(void, nMemFreeze)(JNIEnv*, jclass, jlong h, jint addr, jint size, jint value, jboolean on) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return;
	for (size_t i = 0; i < e->freezes.size(); i++) if (e->freezes[i].addr == (u4)addr) { e->freezes.erase(e->freezes.begin() + i); break; }
	if (on) e->freezes.push_back({(u4)addr, size, value});
}
FN(void, nSetCheats)(JNIEnv* env, jclass, jlong h, jobjectArray cls, jobjectArray fld, jintArray val) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return;
	jsize n = env->GetArrayLength(cls);
	std::vector<Engine::Forced> v;
	jint* vp = env->GetIntArrayElements(val, nullptr);
	for (jsize i = 0; i < n; i++) {
		jstring a = (jstring)env->GetObjectArrayElement(cls, i), b = (jstring)env->GetObjectArrayElement(fld, i);
		const char* ac = env->GetStringUTFChars(a, nullptr); const char* bc = env->GetStringUTFChars(b, nullptr);
		v.push_back({ac, bc, vp[i]});
		env->ReleaseStringUTFChars(a, ac); env->ReleaseStringUTFChars(b, bc);
		env->DeleteLocalRef(a); env->DeleteLocalRef(b);
	}
	env->ReleaseIntArrayElements(val, vp, JNI_ABORT);
	std::lock_guard<std::mutex> g(e->forcedMu);
	e->forced = v;
}
FN(jint, nDetectedCols)(JNIEnv*, jclass, jlong h) { Engine* e = (Engine*)(intptr_t)h; return e ? e->detCols.load() : 0; }
FN(jint, nMemFrozen)(JNIEnv*, jclass, jlong h) { Engine* e = (Engine*)(intptr_t)h; return e ? (jint)e->freezes.size() : 0; }
FN(void, nRewindPush)(JNIEnv* env, jclass, jlong h) { Engine* e = (Engine*)(intptr_t)h; if (e) { e->env = env; e->rewind.push(e->vm); e->env = nullptr; } }
FN(jboolean, nRewindPop)(JNIEnv* env, jclass, jlong h, jint steps) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return JNI_FALSE;
	e->env = env; bool r = e->rewind.pop(e->vm, steps); e->env = nullptr;
	if (r) { std::lock_guard<std::mutex> g(e->evMutex); e->events.clear(); e->events.push_back({7, 0, 0}); }
	return r;
}
FN(void, nSetHd)(JNIEnv*, jclass, jint d) { g_hd = d < 1 ? 1 : d > 4 ? 4 : d; }
FN(void, nSetTextFit)(JNIEnv*, jclass, jint d) { g_textfit = d < 0 ? 0 : d > 2 ? 2 : d; }
FN(void, nSetRender3d)(JNIEnv*, jclass, jint d) { g_render3d = d < 0 ? 0 : d > 4 ? 4 : d; }
FN(jint, nRewindSize)(JNIEnv*, jclass, jlong h) { Engine* e = (Engine*)(intptr_t)h; return e ? e->rewind.size() : 0; }
FN(void, nDestroy)(JNIEnv* env, jclass, jlong h) {
	Engine* e = (Engine*)(intptr_t)h; if (!e) return;
	env->DeleteGlobalRef(e->host); delete e;
}

}  // extern "C"
