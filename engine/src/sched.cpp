#include <cstdlib>
#include "vm.h"

namespace jvm {

Thread* VM::spawn(Ref threadObj, Method* m, const u4* args, int nargs) {
	for (int i = 1; i < MAX_THREADS; i++) {
		Thread& t = threads[i];
		if (t.state != TS_FREE && t.state != TS_DEAD) continue;
		memset(&t, 0, offsetof(Thread, frames));
		t.id = (u2)i; t.obj = threadObj; t.state = TS_RUNNABLE;
		for (int k = 0; k < nargs; k++) t.stack[k] = args[k];
		t.sp = nargs;
		if (!pushFrame(t, m, 0)) { t.state = TS_FREE; return nullptr; }
		return &t;
	}
	return nullptr;
}

Thread* VM::threadByObj(Ref obj) {
	for (int i = 1; i < MAX_THREADS; i++)
		if (threads[i].obj == obj && threads[i].state != TS_FREE && threads[i].state != TS_DEAD) return &threads[i];
	return nullptr;
}

bool VM::hasRunnable() const {
	for (int i = 1; i < MAX_THREADS; i++) {
		const Thread& t = threads[i];
		if (t.state == TS_RUNNABLE || t.state == TS_BLOCKED) return true;
	}
	return false;
}

bool VM::nextWake(u4& out) const {
	bool any = false;
	for (int i = 1; i < MAX_THREADS; i++) {
		const Thread& t = threads[i];
		if ((t.state == TS_SLEEPING || (t.state == TS_WAITING && t.wake)) && (!any || t.wake < out)) { out = t.wake; any = true; }
	}
	return any;
}

// wake sleepers / timed waiters whose time has come
void VM::tickTimers() {
	for (int i = 1; i < MAX_THREADS; i++) {
		Thread& t = threads[i];
		if (t.state == TS_SLEEPING && (i4)(now - t.wake) >= 0) t.state = TS_RUNNABLE;
		else if (t.state == TS_WAITING && t.wake && (i4)(now - t.wake) >= 0) { t.state = TS_BLOCKED; t.reacq = 1; t.wake = 0; }
		if (t.state == TS_WAITING && t.interrupted) { t.state = TS_BLOCKED; t.reacq = 1; t.wake = 0; }
		if (t.state == TS_SLEEPING && t.interrupted) t.state = TS_RUNNABLE;
	}
}

void VM::run(u4 maxInstr) {
	u4 slice = 2000;
	u4 spent = 0;
	tickTimers();
	while (spent < maxInstr) {
		bool ran = false;
		for (int k = 0; k < MAX_THREADS - 1 && spent < maxInstr; k++) {
			curThread = (curThread % (MAX_THREADS - 1)) + 1;
			Thread& t = threads[curThread];
			if (t.state == TS_BLOCKED) {
				Monitor* m = findMonitor(t.waitObj, true);
				if (m && m->count != 0 && m->owner != t.id) continue;
				if (t.reacq) {  // returning from wait(): take the monitor back with old recursion count
					if (m) { m->owner = t.id; m->count = (u2)t.waitCount; }
					t.reacq = 0;
				}
				t.state = TS_RUNNABLE; t.waitObj = 0;   // monitorenter retried by the interpreter
			}
			if (t.state != TS_RUNNABLE) continue;
			ran = true;
			t.exc = 0;
			u8 before = instrCount;
			(void)before;
			execute(t, slice);
			spent += slice;
			instrCount += slice;
		}
		if (!ran) break;
	}
}

}  // namespace jvm
