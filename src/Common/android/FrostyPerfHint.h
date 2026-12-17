#pragma once
// Frosty Cemu: Android Dynamic Performance Framework (ADPF) hints.
// Tells the CPU governor which threads run the game (the guest CPU scheduler threads and
// the GPU thread) and how long frames take, so clocks ramp up before a frame runs late
// instead of after. Uses dlsym so it is a no-op on Android versions without the API (< 13).
#if __ANDROID__
#include <dlfcn.h>
#include <unistd.h>
#include <chrono>
#include <mutex>
#include <vector>

namespace FrostyPerfHint
{
	struct Api
	{
		void* (*getManager)() = nullptr;
		void* (*createSession)(void*, const int32_t*, size_t, int64_t) = nullptr;
		int (*updateTarget)(void*, int64_t) = nullptr;
		int (*reportActual)(void*, int64_t) = nullptr;
		void (*closeSession)(void*) = nullptr;
		bool ok = false;
		Api()
		{
			void* lib = dlopen("libandroid.so", RTLD_NOW);
			if (!lib)
				return;
			getManager = (decltype(getManager))dlsym(lib, "APerformanceHint_getManager");
			createSession = (decltype(createSession))dlsym(lib, "APerformanceHint_createSession");
			updateTarget = (decltype(updateTarget))dlsym(lib, "APerformanceHint_updateTargetWorkDuration");
			reportActual = (decltype(reportActual))dlsym(lib, "APerformanceHint_reportActualWorkDuration");
			closeSession = (decltype(closeSession))dlsym(lib, "APerformanceHint_closeSession");
			ok = getManager && createSession && updateTarget && reportActual && closeSession;
		}
	};

	inline Api& api() { static Api a; return a; }
	inline std::mutex g_lock;
	inline std::vector<int32_t> g_tids;
	inline void* g_session = nullptr;
	inline int64_t g_target = 16'666'667;
	inline std::chrono::steady_clock::time_point g_last{};
	inline double g_avgNs = 16'666'667.0;

	inline void RebuildSessionLocked()
	{
		auto& a = api();
		if (!a.ok || g_tids.empty())
			return;
		if (g_session)
			a.closeSession(g_session);
		void* manager = a.getManager();
		g_session = manager ? a.createSession(manager, g_tids.data(), g_tids.size(), g_target) : nullptr;
	}

	// Call at the start of a thread that does per-frame game work.
	inline void RegisterThisThread()
	{
		std::lock_guard l(g_lock);
		g_tids.push_back((int32_t)gettid());
		RebuildSessionLocked();
	}

	// Call once per presented frame.
	inline void FrameDone()
	{
		auto now = std::chrono::steady_clock::now();
		std::lock_guard l(g_lock);
		if (g_last.time_since_epoch().count() != 0 && g_session)
		{
			int64_t ns = std::chrono::duration_cast<std::chrono::nanoseconds>(now - g_last).count();
			if (ns > 0 && ns < 1'000'000'000)
			{
				// Follow the game's own frame rate (30 or 60) so a steady 30 fps game is not
				// treated as always late; only frames slower than that boost the clocks.
				g_avgNs = g_avgNs * 0.95 + ns * 0.05;
				int64_t target = g_avgNs > 25'000'000.0 ? 33'333'333 : 16'666'667;
				if (target != g_target)
				{
					g_target = target;
					api().updateTarget(g_session, g_target);
				}
				api().reportActual(g_session, ns);
			}
		}
		g_last = now;
	}
}
#define FROSTY_PERF_REGISTER_THREAD() FrostyPerfHint::RegisterThisThread()
#define FROSTY_PERF_FRAME_DONE() FrostyPerfHint::FrameDone()
#else
#define FROSTY_PERF_REGISTER_THREAD() ((void)0)
#define FROSTY_PERF_FRAME_DONE() ((void)0)
#endif
