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
static u4 tailOffOf(const std::vector<u1>& raw) { u4 v = 0; memcpy(&v, raw.data() + 36, 4); return v; }  // SnapHdr::tailOff

void Rewind::makeDelta(const std::vector<u1>& older, const std::vector<u1>& newer, Delta& d) {
	u4 oBody = tailOffOf(older), nBody = tailOffOf(newer);
	d.bodySize = oBody;
	for (u4 p = 0; p * PAGE < oBody; p++) {
		u4 off = p * PAGE, len = std::min<u4>(PAGE, oBody - off);
		bool same = off + len <= nBody && memcmp(&older[off], &newer[off], len) == 0;
		if (!same) { d.pages.push_back(p); d.data.insert(d.data.end(), older.begin() + off, older.begin() + off + len); }
	}
	d.tail.assign(older.begin() + oBody, older.end());
}

void Rewind::applyDelta(std::vector<u1>& raw, const Delta& d) {
	raw.resize(d.bodySize);   // body of the older state (shrinks or grows with zero fill)
	size_t pos = 0;
	for (u4 p : d.pages) {
		u4 off = p * PAGE, len = std::min<u4>(PAGE, d.bodySize - off);
		memcpy(&raw[off], &d.data[pos], len); pos += len;
	}
	raw.insert(raw.end(), d.tail.begin(), d.tail.end());
}

void Rewind::push(VM& vm) {
	std::vector<u1> raw; vm.captureRaw(raw);
	if (!newest_.empty()) {
		Delta d; makeDelta(newest_, raw, d);
		deltas_.push_back(std::move(d));
		while ((int)deltas_.size() >= max_) deltas_.erase(deltas_.begin());
	}
	newest_ = std::move(raw);
}

bool Rewind::pop(VM& vm, int steps) {
	if (newest_.empty()) return false;
	if (steps < 1) steps = 1;
	std::vector<u1> cur = newest_;
	int used = 0;
	for (int i = 1; i < steps && !deltas_.empty(); i++) { applyDelta(cur, deltas_.back()); deltas_.pop_back(); used++; }
	if (!vm.restoreRaw(cur)) return false;
	// the state we just restored is consumed; the previous one becomes the newest
	if (!deltas_.empty()) { applyDelta(cur, deltas_.back()); deltas_.pop_back(); newest_ = std::move(cur); }
	else newest_.clear();
	return true;
}

}  // namespace jvm
