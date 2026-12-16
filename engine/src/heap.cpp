#include "vm.h"
#include <cstdlib>
#include <map>
#include <string>

namespace jvm {

static inline u4 align8(u4 v) { return (v + 7) & ~7u; }

VM::VM() { memset(bins, 0, sizeof bins); memset(monitors, 0, sizeof monitors); }
VM::~VM() { free(mem); free(threads); }

bool VM::init(u4 arenaBytes) {
	memSize = align8(arenaBytes);
	mem = (u1*)calloc(memSize, 1);
	threads = (Thread*)calloc(MAX_THREADS, sizeof(Thread));
	if (!mem || !threads) return false;
	heapStart = STATIC_BYTES;
	heapTop = heapStart;
	startBits.assign(memSize / 64 + 8, 0);
	registerCoreNatives(*this);
	registerArmNatives(*this);
	return true;
}

static inline void setBit(std::vector<u1>& b, u4 off, bool v) {
	u4 i = off >> 3;
	if (v) b[i >> 3] |= (u1)(1u << (i & 7)); else b[i >> 3] &= (u1)~(1u << (i & 7));
}
static inline bool getBit(const std::vector<u1>& b, u4 off) { u4 i = off >> 3; return (b[i >> 3] >> (i & 7)) & 1; }

bool VM::isObj(u4 v) const {
	return v >= heapStart && v < heapTop && !(v & 7) && getBit(startBits, v);
}

static inline int binOf(u4 size) { return size <= 512 ? (int)((size - 16) / 8) : 64; }

static void binPush(VM& vm, u4 off, u4 size) {
	ObjHdr* h = vm.hdr(off);
	h->cls = 0; h->flags = 0; h->kind = KIND_FREE; h->size = size;
	int b = binOf(size);
	*(u4*)(vm.mem + off + 8) = vm.bins[b];
	vm.bins[b] = off;
}

Ref VM::allocRaw(u4 payload, u2 cls, u1 kind) {
	u4 total = align8(8 + payload);
	if (total < 16) total = 16;
	if (bytesSinceGc > 3u * 1024 * 1024) gc();   // keep the heap (and snapshots) compact
	bytesSinceGc += total;
	for (int attempt = 0; attempt < 2; attempt++) {
		u4 got = 0, gotSize = 0;
		if (total <= 512) {
			for (int b = binOf(total); b < 64 && !got; b++) {
				if (bins[b]) { got = bins[b]; bins[b] = *(u4*)(mem + got + 8); gotSize = hdr(got)->size; }
			}
		}
		if (!got) {  // large list first fit
			u4 prev = 0, cur = bins[64];
			while (cur) {
				ObjHdr* h = hdr(cur);
				if (h->size >= total) {
					u4 nxt = *(u4*)(mem + cur + 8);
					if (prev) *(u4*)(mem + prev + 8) = nxt; else bins[64] = nxt;
					got = cur; gotSize = h->size; break;
				}
				prev = cur; cur = *(u4*)(mem + cur + 8);
			}
		}
		if (got) {
			if (gotSize - total >= 16) { binPush(*this, got + total, gotSize - total); gotSize = total; }
		} else if (heapTop + total <= memSize) {
			got = heapTop; heapTop += total; gotSize = total;
		}
		if (got) {
			memset(mem + got, 0, gotSize);
			ObjHdr* h = hdr(got);
			h->cls = cls; h->flags = 0; h->kind = kind; h->size = gotSize;
			setBit(startBits, got, true);
			usedBytes += gotSize;
			return got;
		}
		if (attempt == 0) gc();
	}
	oomFlag = true;
	return 0;
}

Ref VM::allocObject(Class* c) { return allocRaw(c->instSlots * 4, c->id, 0); }

Ref VM::allocArray(Class* ac, i4 len) {
	if (len < 0) return 0;
	u4 payload = 8 + (u4)len * atypeSize(ac->elemKind);
	Ref r = allocRaw(payload, ac->id, ac->elemKind);
	if (r) *(i4*)(mem + r + ARR_LEN_OFF) = len;
	return r;
}

// ---- GC: conservative roots, precise heap scan, non-moving mark/sweep --------------------------
void VM::gc() {
	bytesSinceGc = 0;
	std::vector<Ref> st;
	auto push = [&](u4 v) {
		if (isObj(v)) { ObjHdr* h = hdr(v); if (!(h->flags & 1)) { h->flags |= 1; st.push_back(v); } }
	};
	for (u4 o = 16; o < staticTop; o += 4) push(*(u4*)(mem + o));
	for (int i = 0; i < MAX_THREADS; i++) {
		Thread& t = threads[i];
		if (t.state == TS_FREE) continue;
		push(t.obj); push(t.waitObj); push(t.exc);
		for (u4 k = 0; k < t.sp && k < STACK_SLOTS; k++) push(t.stack[k]);
		for (u4 f = 0; f < t.nframes; f++) push(t.frames[f].syncRef);
	}
	for (Ref r : internRoots) push(r);
	for (Ref r : mirrors) push(r);
	for (Ref r : pins) push(r);
	while (!st.empty()) {
		Ref r = st.back(); st.pop_back();
		ObjHdr* h = hdr(r);
		if (h->kind == 0) {
			Class* c = classes[h->cls];
			for (u4 s : c->refSlots) push(*fieldPtr(r, s));
		} else if (h->kind == AT_REF) {
			i4 n = arrLen(r);
			u4* d = (u4*)arrData(r);
			for (i4 i = 0; i < n; i++) push(d[i]);
		}
	}
	// monitors on dead objects
	for (int i = 0; i < MAX_MONITORS; i++)
		if (monitors[i].obj && monitors[i].obj != MON_TOMB && !(hdr(monitors[i].obj)->flags & 1)) monitors[i].obj = MON_TOMB;
	// sweep
	memset(bins, 0, sizeof bins);
	usedBytes = 0;
	u4 p = heapStart, runStart = 0;
	while (p < heapTop) {
		ObjHdr* h = hdr(p);
		u4 size = h->size;
		bool live = h->kind != KIND_FREE && (h->flags & 1);
		if (live) {
			h->flags &= ~1;
			usedBytes += size;
			if (runStart) { binPush(*this, runStart, p - runStart); runStart = 0; }
		} else {
			if (h->kind != KIND_FREE) setBit(startBits, p, false);
			if (!runStart) runStart = p;
		}
		p += size;
	}
	if (runStart) heapTop = runStart;  // trailing free run returns to the bump area
	// fix: runs pushed above keep bins consistent; trailing run was not pushed
}

// ---- strings -------------------------------------------------------------------------------------
Ref VM::newStringUtf16(const u2* chars, int n) {
	Class* ca = arrayClassOf("[C");
	Ref arr = allocArray(ca, n);
	if (!arr) return 0;
	memcpy(arrData(arr), chars, (size_t)n * 2);
	pins.push_back(arr);
	Ref s = allocObject(cString);
	pins.pop_back();
	if (!s) return 0;
	*fieldPtr(s, strValueSlot) = arr;
	*fieldPtr(s, strCountSlot) = (u4)n;
	return s;
}

void VM::replaceStrings(const std::vector<std::pair<std::u16string, std::u16string>>& pairs, std::vector<int>& counts) {
	counts.assign(pairs.size(), 0);
	if (pairs.empty() || !cString) return;
	std::unordered_map<std::u16string, size_t> idx;
	for (size_t i = 0; i < pairs.size(); i++) idx[pairs[i].first] = i;
	// replacement arrays are allocated up front and pinned; no collection can run while strings are patched
	bytesSinceGc = 0;
	std::vector<Ref> arrs(pairs.size(), 0);
	Class* ca = arrayClassOf("[C");
	for (size_t i = 0; i < pairs.size(); i++) {
		bytesSinceGc = 0;
		Ref arr = allocArray(ca, (i4)pairs[i].second.size());
		if (!arr) continue;
		if (!pairs[i].second.empty()) memcpy(arrData(arr), pairs[i].second.data(), pairs[i].second.size() * 2);
		pins.push_back(arr);
		arrs[i] = arr;
	}
	for (u4 p = heapStart; p < heapTop;) {
		ObjHdr* h = hdr(p);
		u4 sz = h->size;
		if (sz < 16) break;
		if (h->kind == AT_BYTE && isObj(p)) {   // packed text inside byte arrays (C-style strings)
			int len = arrLen(p);
			if (len >= 4 && len <= 700000) {
				u1* d = arrData(p);
				TextHook::forRuns(d, (size_t)len, [&](size_t a, size_t b) {
					std::u16string k = TextHook::latin1(d + a, b - a);
					auto it = idx.find(k);
					if (it == idx.end()) return;
					const std::u16string& to = pairs[it->second].second;
					if (to.size() > k.size()) return;
					for (size_t i = 0; i < to.size(); i++) d[a + i] = to[i] < 256 ? (u1)to[i] : (u1)'?';
					u1 fill = (b < (size_t)len && d[b] == 0) ? 0 : ' ';
					for (size_t i = to.size(); i < k.size(); i++) d[a + i] = fill;
					counts[it->second]++;
				});
			}
		}
		if (h->kind == AT_CHAR && isObj(p)) {   // text inside char arrays (not whole arrays: those are the strings' own)
			int len = arrLen(p);
			if (len >= 4 && len <= 100000) {
				char16_t* d = (char16_t*)arrData(p);
				int i = 0;
				while (i < len) {
					if (d[i] < 0x20 || d[i] == 0xFFFF) { i++; continue; }
					int j = i; while (j < len && d[j] >= 0x20 && d[j] != 0xFFFF) j++;
					if (j - i >= 3 && !(i == 0 && j == len)) {
						auto it = idx.find(std::u16string(d + i, d + j));
						if (it != idx.end()) {
							const std::u16string& to = pairs[it->second].second;
							if (to.size() <= (size_t)(j - i)) {
								char16_t fill = (j < len && d[j] == 0) ? 0 : u' ';
								for (int x = 0; x < j - i; x++) d[i + x] = x < (int)to.size() ? to[x] : fill;
								counts[it->second]++;
							}
						}
					}
					i = j;
				}
			}
		}
		if (h->kind == 0 && h->cls == cString->id && isObj(p)) {
			Ref arr = *fieldPtr(p, strValueSlot);
			int n = (int)*fieldPtr(p, strCountSlot);
			if (arr && n > 0 && n <= 1500) {
				std::u16string k((const char16_t*)arrData(arr), (size_t)n);
				auto it = idx.find(k);
				if (it != idx.end() && arrs[it->second]) {
					*fieldPtr(p, strValueSlot) = arrs[it->second];
					*fieldPtr(p, strCountSlot) = (u4)pairs[it->second].second.size();
					counts[it->second]++;
				}
			}
		}
		p += sz;
	}
	for (size_t i = 0; i < arrs.size(); i++) if (arrs[i]) pins.pop_back();
}

void VM::liveTables(const std::unordered_map<std::u16string, std::u16string>& want, std::unordered_set<std::u16string>& ok) {
	std::lock_guard<std::mutex> lk(text.mu);
	for (auto& lt : text.tables) {
		struct Patch { size_t a, b; std::vector<u1> bytes; size_t idx; };
		std::vector<Patch> patches;
		for (size_t i = 0; i < lt.keys.size(); i++) {
			auto it = want.find(lt.keys[i]);
			if (it == want.end() || it->second == lt.cur[i]) continue;
			std::vector<u1> e;
			for (size_t j = 0; j < it->second.size(); j++) {
				unsigned c = it->second[j];
				if (c >= 0xD800 && c < 0xDC00 && j + 1 < it->second.size()) c = 0x10000 + ((c - 0xD800) << 10) + (it->second[++j] - 0xDC00);
				if (!lt.utf8) e.push_back(c < 256 ? (u1)c : (u1)'?');
				else if (c < 0x80) e.push_back((u1)c);
				else if (c < 0x800) { e.push_back((u1)(0xC0 | (c >> 6))); e.push_back((u1)(0x80 | (c & 0x3F))); }
				else if (c < 0x10000) { e.push_back((u1)(0xE0 | (c >> 12))); e.push_back((u1)(0x80 | ((c >> 6) & 0x3F))); e.push_back((u1)(0x80 | (c & 0x3F))); }
				else { e.push_back((u1)(0xF0 | (c >> 18))); e.push_back((u1)(0x80 | ((c >> 12) & 0x3F))); e.push_back((u1)(0x80 | ((c >> 6) & 0x3F))); e.push_back((u1)(0x80 | (c & 0x3F))); }
			}
			size_t a = lt.slots[i].first, b = lt.slots[i].second;
			if (e.size() > b - a) {   // does not fit the slot: the game keeps reading the old text, so translate it when it makes a String
				std::u16string old;
				for (size_t q = a; q < b;) {
					unsigned c = lt.blob[q++];
					if (lt.utf8 && c >= 0x80) {
						int more = c >= 0xF0 ? 3 : c >= 0xE0 ? 2 : 1; c &= 0x3F >> more;
						while (more-- && q < b) c = (c << 6) | (lt.blob[q++] & 0x3F);
					}
					old.push_back((char16_t)c);
				}
				std::u16string tr = old; while (!tr.empty() && tr.back() == u' ') tr.pop_back();
				if (tr.size() >= 2) text.alias[tr] = it->second;
				if (old.size() >= 2) text.alias[old] = it->second;
				lt.cur[i] = it->second;   // not reported as live: the game may already hold its own copy, so the app offers a reload
				continue;
			}
			e.resize(b - a, ' ');
			patches.push_back({a, b, e, i});
		}
		if (patches.empty() || lt.blob.size() < 24) continue;
		int found = 0;
		for (u4 p = heapStart; p < heapTop;) {
			ObjHdr* h = hdr(p); u4 sz = h->size; if (sz < 16) break;
			if (h->kind == AT_BYTE && isObj(p)) {
				int len = arrLen(p);
				if ((size_t)len >= lt.blob.size()) {
					u1* d = arrData(p);
					for (size_t at = 0; at + lt.blob.size() <= (size_t)len; at++) {
						if (d[at] != lt.blob[0] || memcmp(d + at, lt.blob.data(), lt.blob.size()) != 0) continue;
						for (auto& pt : patches) memcpy(d + at + pt.a, pt.bytes.data(), pt.bytes.size());
						found++;
						break;
					}
				}
			}
			p += sz;
		}
		if (!found) continue;
		for (auto& pt : patches) {
			memcpy(&lt.blob[pt.a], pt.bytes.data(), pt.bytes.size());
			lt.cur[pt.idx] = want.find(lt.keys[pt.idx])->second;
			ok.insert(lt.keys[pt.idx]);
		}
	}
}

static std::vector<u2> utf8Chars(const std::string& u) {
	std::vector<u2> out;
	out.reserve(u.size());
	for (size_t i = 0; i < u.size();) {
		u1 c = (u1)u[i];
		if (c < 0x80) { out.push_back(c); i++; }
		else if ((c & 0xE0) == 0xC0 && i + 1 < u.size()) { out.push_back((u2)(((c & 0x1F) << 6) | (u[i + 1] & 0x3F))); i += 2; }
		else if ((c & 0xF0) == 0xE0 && i + 2 < u.size()) { out.push_back((u2)(((c & 0x0F) << 12) | ((u[i + 1] & 0x3F) << 6) | (u[i + 2] & 0x3F))); i += 3; }
		else { out.push_back('?'); i++; }
	}
	return out;
}

Ref VM::newString(const std::string& u) {
	std::vector<u2> out = utf8Chars(u);
	return newStringUtf16(out.data(), (int)out.size());
}

// String literals (ldc): the first use of each is offered to the text dump and may be replaced by a translation.
Ref VM::intern(const std::string& u) {
	auto it = internMap.find(u);
	if (it != internMap.end()) return it->second;
	std::vector<u2> chars = utf8Chars(u);
	std::u16string rep;
	Ref s;
	if ((text.apply || text.capture) && text.process((const char16_t*)chars.data(), chars.size(), true, rep))
		s = newStringUtf16((const u2*)rep.data(), (int)rep.size());
	else
		s = newStringUtf16(chars.data(), (int)chars.size());
	if (s) { internMap[u] = s; internRoots.push_back(s); }
	return s;
}

std::string VM::stringToUtf8(Ref s) {
	if (!s) return "null";
	Ref arr = *fieldPtr(s, strValueSlot);
	int n = (int)*fieldPtr(s, strCountSlot);
	std::string out;
	if (!arr) return out;
	const u2* c = (const u2*)arrData(arr);
	for (int i = 0; i < n; i++) {
		u2 ch = c[i];
		if (ch < 0x80) out += (char)ch;
		else if (ch < 0x800) { out += (char)(0xC0 | (ch >> 6)); out += (char)(0x80 | (ch & 0x3F)); }
		else { out += (char)(0xE0 | (ch >> 12)); out += (char)(0x80 | ((ch >> 6) & 0x3F)); out += (char)(0x80 | (ch & 0x3F)); }
	}
	return out;
}

Ref VM::mirrorOf(Class* c) {
	if (mirrors[c->id]) return mirrors[c->id];
	Ref m = allocObject(cClass);
	if (!m) return 0;
	*fieldPtr(m, clsIdSlot) = c->id;
	mirrors[c->id] = m;
	return m;
}

std::string VM::traceOf(Thread& t, bool skipInit) {
	std::string out; int n = 0; bool lead = skipInit;
	for (int i = (int)t.nframes - 1; i >= 0 && n < 8; i--) {
		u4 mid = t.frames[i].method; if (mid >= methodsById.size() || !methodsById[mid]) continue;
		Method* m = methodsById[mid];
		if (lead && m->name == "<init>") continue;
		lead = false; n++;
		out += "  at " + (m->cls ? m->cls->name : std::string("?")) + "." + m->name + " (pc " + std::to_string(t.frames[i].pc) + ")\n";
	}
	return out;
}

void VM::logThrown(Thread& t, Ref e) {
	if (!e) return;
	static std::map<std::string, int> seen;
	Class* c = classes[hdr(e)->cls];
	std::string m;
	Ref ms = *fieldPtr(e, thrMsgSlot);
	if (ms) m = stringToUtf8(ms);
	std::string where = t.nframes ? traceOf(t, false) : std::string();
	if (where.size() > 300) where.resize(300);
	std::string key = c->name + "|" + m + "|" + where;
	int& n = seen[key];
	if (++n > 3 || seen.size() > 2000) return;
	log(2, "exception %s: %s\n  at %s%s", c->name.c_str(), m.c_str(), where.c_str(), n == 3 ? "  (further repeats hidden)" : "");
}

void VM::throwNew(Thread& t, const char* cls, const char* msg) {
	Class* c = findClass(cls);
	if (!c) c = cThrowable;
	Ref e = allocObject(c);
	if (!e) { e = threads[0].exc; }
	if (e && msg) {
		pins.push_back(e);
		Ref s = newString(msg);
		pins.pop_back();
		*fieldPtr(e, thrMsgSlot) = s;
	}
	if (e && t.nframes) {
		pins.push_back(e);
		Ref ts = newString(traceOf(t, false));
		pins.pop_back();
		*fieldPtr(e, thrTraceSlot) = ts;
	}
	t.exc = e;
	logThrown(t, e);
}

}  // namespace jvm
