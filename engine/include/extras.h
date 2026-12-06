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

// Ring of compressed snapshots for rewind (keyframe + XOR deltas against it).
class Rewind {
public:
	Rewind(int maxEntries = 60, int keyEvery = 8) : max_(maxEntries), keyEvery_(keyEvery) {}
	void push(VM& vm);
	bool pop(VM& vm, int steps = 1);   // restores an older state; false if nothing available
	int size() const { return (int)items_.size(); }
	void clear() { items_.clear(); key_.clear(); count_ = 0; }
private:
	struct Item { bool isKey; std::vector<u1> z; u4 rawSize; u4 keyId; };
	bool rawOf(size_t idx, std::vector<u1>& out);
	int max_, keyEvery_; u4 count_ = 0; bool forceKey_ = false;
	std::vector<u1> key_; u4 keyId_ = 0;
	std::vector<Item> items_;
	std::map<u4, std::vector<u1>> keys_;   // keyId -> raw keyframe (compressed)
};

}  // namespace jvm
