#pragma once
#include "vm.h"
#include <map>
#include <memory>

namespace jvm {

// Read-only zip/jar access.
class ZipArchive {
public:
	bool open(const std::string& path);
	bool has(const std::string& name) const { return entries_.count(name) != 0; }
	bool read(const std::string& name, std::vector<u1>& out) const;
	std::vector<std::string> names() const;
private:
	struct Entry { u4 offset, csize, usize; u2 method; };
	std::vector<u1> data_;
	std::map<std::string, Entry> entries_;
};

// Rewind ring: the newest snapshot is kept whole; older ones are stored as reverse page deltas.
class Rewind {
public:
	Rewind(int maxEntries = 60, int = 8) : max_(maxEntries) {}
	void push(VM& vm);
	bool pop(VM& vm, int steps = 1);   // restores an older state; false if nothing available
	int size() const { return newest_.empty() ? 0 : (int)deltas_.size() + 1; }
	void clear() { newest_.clear(); deltas_.clear(); }
private:
	struct Delta { u4 bodySize = 0; std::vector<u4> pages; std::vector<u1> data; std::vector<u1> tail; };
	static const u4 PAGE = 1024;
	static void makeDelta(const std::vector<u1>& older, const std::vector<u1>& newer, Delta& d);
	static void applyDelta(std::vector<u1>& raw, const Delta& d);
	int max_;
	std::vector<u1> newest_;
	std::vector<Delta> deltas_;   // deltas_[i] turns entry i+1 into entry i
};

}  // namespace jvm
