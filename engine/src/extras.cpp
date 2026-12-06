#include "extras.h"
#include <zlib.h>
#include <cstdio>

namespace jvm {

static u4 le32(const u1* p) { return p[0] | (p[1] << 8) | (p[2] << 16) | ((u4)p[3] << 24); }
static u2 le16(const u1* p) { return p[0] | (p[1] << 8); }

bool ZipArchive::open(const std::string& path) {
	FILE* f = fopen(path.c_str(), "rb");
	if (!f) return false;
	fseek(f, 0, SEEK_END); long n = ftell(f); fseek(f, 0, SEEK_SET);
	if (n < 22) { fclose(f); return false; }
	data_.resize(n);
	bool ok = fread(data_.data(), 1, n, f) == (size_t)n;
	fclose(f);
	if (!ok) return false;
	long e = n - 22;
	for (; e >= 0 && e > n - 22 - 65536; e--) if (le32(&data_[e]) == 0x06054b50) break;
	if (e < 0 || le32(&data_[e]) != 0x06054b50) return false;
	u2 count = le16(&data_[e + 10]); u4 off = le32(&data_[e + 16]);
	for (u2 i = 0; i < count && off + 46 <= (u4)n; i++) {
		const u1* p = &data_[off];
		if (le32(p) != 0x02014b50) break;
		u2 nl = le16(p + 28), xl = le16(p + 30), cl = le16(p + 32);
		Entry en{le32(p + 42), le32(p + 20), le32(p + 24), le16(p + 10)};
		std::string name((const char*)p + 46, nl);
		entries_[name] = en;
		off += 46 + nl + xl + cl;
	}
	return true;
}

bool ZipArchive::read(const std::string& name, std::vector<u1>& out) const {
	auto it = entries_.find(name);
	if (it == entries_.end()) return false;
	const Entry& e = it->second;
	if (e.offset + 30 > data_.size()) return false;
	const u1* p = &data_[e.offset];
	if (le32(p) != 0x04034b50) return false;
	size_t start = e.offset + 30 + le16(p + 26) + le16(p + 28);
	if (start + e.csize > data_.size()) return false;
	out.resize(e.usize);
	if (e.method == 0) { memcpy(out.data(), &data_[start], e.usize); return true; }
	if (e.method != 8) return false;
	z_stream zs{}; inflateInit2(&zs, -MAX_WBITS);
	zs.next_in = (Bytef*)&data_[start]; zs.avail_in = e.csize; zs.next_out = out.data(); zs.avail_out = e.usize;
	int r = inflate(&zs, Z_FINISH); inflateEnd(&zs);
	return r == Z_STREAM_END;
}

std::vector<std::string> ZipArchive::names() const { std::vector<std::string> v; for (auto& k : entries_) v.push_back(k.first); return v; }

// ---- Rewind -----------------------------------------------------------------------------
static void zpack(const std::vector<u1>& raw, std::vector<u1>& z) {
	uLongf cap = compressBound(raw.size()); z.resize(cap);
	compress2(z.data(), &cap, raw.data(), raw.size(), 1); z.resize(cap);
}
static bool zunpack(const std::vector<u1>& z, u4 rawSize, std::vector<u1>& raw) {
	raw.resize(rawSize); uLongf n = rawSize;
	return uncompress(raw.data(), &n, z.data(), z.size()) == Z_OK && n == rawSize;
}

void Rewind::push(VM& vm) {
	std::vector<u1> raw; vm.captureRaw(raw);
	Item it; it.rawSize = (u4)raw.size();
	bool needKey = items_.empty() || forceKey_ || (count_ % keyEvery_) == 0; forceKey_ = false;
	if (needKey) {
		keyId_++; it.isKey = true; it.keyId = keyId_; key_ = raw;
		zpack(raw, it.z); keys_[keyId_] = it.z;
	} else {
		it.isKey = false; it.keyId = keyId_;
		std::vector<u1> d(raw.size());
		for (size_t i = 0; i < raw.size(); i++) d[i] = raw[i] ^ (i < key_.size() ? key_[i] : 0);
		zpack(d, it.z);
	}
	count_++;
	items_.push_back(std::move(it));
	while ((int)items_.size() > max_) items_.erase(items_.begin());
	// drop keyframes that no item refers to
	for (auto k = keys_.begin(); k != keys_.end();) {
		bool used = false; for (auto& i : items_) if (i.keyId == k->first) { used = true; break; }
		if (used) ++k; else k = keys_.erase(k);
	}
}

bool Rewind::rawOf(size_t idx, std::vector<u1>& out) {
	Item& it = items_[idx];
	if (it.isKey) return zunpack(it.z, it.rawSize, out);
	auto k = keys_.find(it.keyId);
	if (k == keys_.end()) return false;
	// key raw size unknown from the map: first item with that key id that isKey has it, else use stored size
	std::vector<u1> keyRaw, d;
	uLongf kn = 0; (void)kn;
	// keyframes are stored compressed; unpack with a generous buffer by trial using the zlib stream size hint
	u4 ksize = 0;
	for (auto& i2 : items_) if (i2.isKey && i2.keyId == it.keyId) ksize = i2.rawSize;
	if (!ksize) ksize = it.rawSize;
	if (!zunpack(k->second, ksize, keyRaw)) return false;
	if (!zunpack(it.z, it.rawSize, d)) return false;
	out.resize(it.rawSize);
	for (size_t i = 0; i < out.size(); i++) out[i] = d[i] ^ (i < keyRaw.size() ? keyRaw[i] : 0);
	return true;
}

bool Rewind::pop(VM& vm, int steps) {
	if (items_.empty()) return false;
	// the newest entry is "now-ish"; step back `steps` entries and drop everything newer
	int target = (int)items_.size() - steps;
	if (target < 0) target = 0;
	std::vector<u1> raw;
	if (!rawOf(target, raw)) return false;
	if (!vm.restoreRaw(raw)) return false;
	items_.resize(target);
	count_ = (u4)items_.size(); forceKey_ = true;
	return true;
}

}  // namespace jvm
