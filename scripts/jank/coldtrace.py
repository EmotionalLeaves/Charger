#!/usr/bin/env python3
"""
What happens before the first frame of a cold start, from a perfetto trace taken by run.py (traces/cold_*.pftrace).

  python3 scripts/jank/coldtrace.py jank-out/traces/cold_test.pftrace [more traces...]

Needs `pip install perfetto` (downloads trace_processor on first use). Prints, for the app's launch window (the
system's "launching:" slice): the main thread's time by state (running, runnable, sleeping, blocked), its longest
slices, the same aggregated by name, and the busiest slices on the app's other threads.
"""
import sys

from perfetto.trace_processor import TraceProcessor

PKG = "com.emotionalleaves.gamelibrary"


def q(tp, sql):
    return list(tp.query(sql))


def report(path):
    print("=" * 100)
    print(path)
    tp = TraceProcessor(trace=path)
    launch = q(tp, "select ts, dur from slice where name like 'launching: %%%s%%' order by ts limit 1" % PKG)
    procs = q(tp, "select upid, pid, start_ts from process where name like '%s%%' order by upid" % PKG)
    if not procs:
        print("  app process not in trace"); return
    p = procs[-1]
    if launch:
        t0, t1 = launch[0].ts, launch[0].ts + launch[0].dur
    else:
        first = q(tp, "select min(ts) as ts from thread_state join thread using(utid) where upid = %d" % p.upid)
        t0 = first[0].ts; t1 = t0 + 3_000_000_000
    print("launch window: %.1f ms (process pid %d)" % ((t1 - t0) / 1e6, p.pid))
    main = q(tp, "select utid from thread where tid = %d" % p.pid)
    if not main:
        print("  no main thread"); return
    utid = main[0].utid
    # Where the main thread's time went.
    print("\nmain thread by state:")
    for r in q(tp, """select state, sum(min(ts + dur, %d) - max(ts, %d)) as d from thread_state where utid = %d and ts < %d and ts + dur > %d
                     group by state order by d desc""" % (t1, t0, utid, t1, t0)):
        print("  %-6s %8.1f ms" % (r.state, r.d / 1e6))
    first_ts = q(tp, "select min(ts) as ts from thread_state where utid = %d" % utid)[0].ts
    if first_ts is not None:
        print("  (main thread first seen %.1f ms after the launch began)" % ((first_ts - t0) / 1e6))
    rows = q(tp, """select s.name, s.ts, s.dur, s.depth from slice s join thread_track tt on s.track_id = tt.id
                   where tt.utid = %d and s.ts >= %d and s.ts < %d order by s.ts""" % (utid, t0 - 2_000_000_000, t1))
    rows = [r for r in rows if r.ts + r.dur > t0]
    print("\nmain thread timeline (depth <= 2, >= 4 ms):")
    for r in rows:
        if r.depth <= 2 and r.dur >= 4_000_000:
            print("  +%7.1f %7.1f ms %s%s" % ((r.ts - t0) / 1e6, r.dur / 1e6, "  " * r.depth, r.name[:110]))
    agg = {}
    for r in rows:
        k = r.name.split(" ")[0][:60] if r.name.startswith(("Lock contention", "VerifyClass", "OpenDexFilesFromOat", "Contending")) else r.name[:80]
        c, d = agg.get(k, (0, 0)); agg[k] = (c + 1, d + r.dur)
    print("\nmain thread slices by name (total, may nest):")
    for k, (c, d) in sorted(agg.items(), key=lambda kv: -kv[1][1])[:45]:
        print("  %8.1f ms  x%-4d %s" % (d / 1e6, c, k))
    print("\nother app threads (>= 5 ms):")
    for r in q(tp, """select t.name as tname, s.name, s.dur, s.ts from slice s join thread_track tt on s.track_id = tt.id join thread t using(utid)
                     where t.upid = %d and tt.utid != %d and s.ts >= %d and s.ts < %d and s.dur >= 5000000 and s.depth <= 1 order by s.dur desc limit 30"""
                  % (p.upid, utid, t0 - 2_000_000_000, t1)):
        print("  +%7.1f %7.1f ms [%s] %s" % ((r.ts - t0) / 1e6, r.dur / 1e6, r.tname, r.name[:100]))
    try:
        m = tp.metric(["android_startup"])
        s = str(m)
        print("\nandroid_startup metric (excerpt):")
        print("\n".join(s.splitlines()[:160]))
    except Exception as e:  # metric names differ between versions
        print("metric: %r" % e)
    tp.close()


if __name__ == "__main__":
    for a in sys.argv[1:]:
        report(a)
