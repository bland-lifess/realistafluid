#!/usr/bin/env python3
"""
A line-for-line Python model of FluidSimulator.java on a plain voxel grid with a scheduled-tick queue.
Used to sanity-check the rules (termination, conservation, reach) without launching Minecraft.

    python tools/sim_model.py
"""
import random
from collections import defaultdict

FULL = 8
AIR, SOLID, FLOW, SOURCE = "air", "solid", "flow", "source"
H = [(0, 0, -1), (1, 0, 0), (0, 0, 1), (-1, 0, 0)]  # N E S W  (x, y, z); y is up


class World:
    def __init__(self, water=True, nether=False, seed=1, evaporation=True):
        self.b = defaultdict(lambda: (SOLID, 0, False))  # unloaded = solid
        self.sched = {}
        self.t = 0
        self.rng = random.Random(seed)
        self.water = water
        self.min_diff = 2 if (water or nether) else 3
        self.max_flow = FULL if water else 1
        self.max_fall = FULL if water else 3
        self.delay = 2 if water else (24 if nether else 60)
        self.nb_delay = max(1, self.delay // 2)
        self.evap = evaporation
        self.evap_chance = 0.4 if water else 0.30
        self.evap_interval = 20 if water else 100
        self.sets = 0

    def fill_air(self, lo, hi):
        for x in range(lo[0], hi[0] + 1):
            for y in range(lo[1], hi[1] + 1):
                for z in range(lo[2], hi[2] + 1):
                    self.b[(x, y, z)] = (AIR, 0, False)

    def put(self, p, kind, mass=0, falling=False):
        self.b[p] = (kind, mass, falling)

    def schedule(self, p, delay):
        self.sched.setdefault(p, self.t + delay)

    def read(self, p):
        kind, mass, falling = self.b[p]
        return {"p": p, "kind": kind, "mass": mass, "falling": falling,
                "new": mass, "newfall": falling, "newsrc": False, "dirty": False}

    @staticmethod
    def accepts(c):
        return c["kind"] == AIR or (c["kind"] == FLOW and c["new"] < FULL)

    def tick(self, p):
        kind, mass, _ = self.b[p]
        if kind not in (FLOW, SOURCE):
            return
        add = lambda a, d: (a[0] + d[0], a[1] + d[1], a[2] + d[2])
        c = self.read(p)
        d = self.read(add(p, (0, -1, 0)))
        u = self.read(add(p, (0, 1, 0)))
        side = [self.read(add(p, v)) for v in H]
        src_cell = c["kind"] == SOURCE
        supplied = u["kind"] == SOURCE or (u["kind"] == FLOW and u["mass"] > 0)
        emitter = src_cell or supplied

        if not src_cell and self.water:
            n = sum(1 for s in side if s["kind"] == SOURCE)
            ground = d["kind"] == SOURCE or d["kind"] == SOLID
            if n >= 2 and ground:
                c.update(newsrc=True, new=FULL, newfall=False, dirty=True)
                return self.finish(c, d, side, False)

        m = FULL if src_cell else c["mass"]
        if supplied and not src_cell:
            m = FULL
            if c["mass"] != FULL or not c["falling"]:
                c.update(new=FULL, newfall=True, dirty=True)

        down_open = self.accepts(d)
        if m > 0 and down_open:
            room = FULL - d["new"]
            t = room if emitter else min(m, room)
            t = min(t, self.max_fall)
            if t > 0:
                d["new"] += t
                d["newfall"] = emitter or (m - t) > 0
                d["dirty"] = True
                if not emitter:
                    m -= t
                    c["new"] = m
                    c["dirty"] = True

        if m > 0 and not self.accepts(d) and not (emitter and down_open):
            start = self.rng.randrange(4)
            for k in range(4):
                s = side[(start + k) & 3]
                if not self.accepts(s):
                    continue
                diff = m - s["new"]
                if diff < self.min_diff:
                    continue
                t = diff - (self.min_diff - 1) if emitter else (diff - (self.min_diff - 1) + 1) // 2
                t = min(t, self.max_flow)
                if not emitter:
                    t = min(t, m)
                if t <= 0:
                    continue
                s["new"] += t
                s["newfall"] = False
                s["dirty"] = True
                if not emitter:
                    m -= t
                    c["new"] = m
                    c["dirty"] = True

        if c["dirty"] or d["dirty"] or any(s["dirty"] for s in side):
            return self.finish(c, d, side, False)

        if self.evap and not emitter and m > 0:
            fed = any(s["kind"] == SOURCE or (s["kind"] == FLOW and s["mass"] > m) for s in side)
            if not fed:
                if self.rng.random() < self.evap_chance:
                    c.update(new=m - 1, dirty=True)
                    self.finish(c, d, side, True)
                else:
                    self.sched[p] = self.t + self.evap_interval

    def apply(self, cell):
        if not cell["dirty"]:
            return
        if cell["new"] <= 0 and not cell["newsrc"]:
            self.b[cell["p"]] = (AIR, 0, False)
        elif cell["newsrc"]:
            self.b[cell["p"]] = (SOURCE, FULL, False)
        else:
            self.b[cell["p"]] = (FLOW, min(cell["new"], FULL), cell["newfall"])
        self.sets += 1

    def notify(self, cell):
        if not cell["dirty"]:
            return
        if cell["new"] > 0 or cell["newsrc"]:
            self.schedule(cell["p"], self.delay)
        for dx, dy, dz in [(1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)]:
            q = (cell["p"][0] + dx, cell["p"][1] + dy, cell["p"][2] + dz)
            if self.b[q][0] in (FLOW, SOURCE):
                self.schedule(q, self.nb_delay)

    def finish(self, c, d, side, evap_only):
        for cell in [c, d] + side:
            self.apply(cell)
        if evap_only:
            if c["new"] > 0:
                self.sched[c["p"]] = self.t + self.evap_interval
            for dx, dy, dz in [(1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)]:
                q = (c["p"][0] + dx, c["p"][1] + dy, c["p"][2] + dz)
                if self.b[q][0] in (FLOW, SOURCE):
                    self.sched.setdefault(q, self.t + self.evap_interval)
            return
        for cell in [c, d] + side:
            self.notify(cell)

    def run(self, max_ticks=20000):
        while self.sched and self.t < max_ticks:
            self.t += 1
            due = [p for p, when in self.sched.items() if when <= self.t]
            for p in due:
                self.sched.pop(p, None)
            self.rng.shuffle(due)
            for p in due:
                self.tick(p)
        return self.t, not self.sched

    def total_mass(self, kinds=(FLOW,)):
        return sum(m for (k, m, _) in self.b.values() if k in kinds)


def row(w, y, z, x0, x1):
    return [(w.b[(x, y, z)][1] if w.b[(x, y, z)][0] in (FLOW, SOURCE) else 0) for x in range(x0, x1 + 1)]


def test_source_on_floor(water=True, nether=False):
    w = World(water=water, nether=nether, evaporation=False)
    w.fill_air((-14, 1, -14), (14, 3, 14))  # floor at y=0 (solid), air above
    w.put((0, 1, 0), SOURCE, FULL)
    w.schedule((0, 1, 0), 1)
    t, done = w.run()
    return w, t, done


def main():
    print("1) Water source on a flat floor")
    w, t, done = test_source_on_floor(True)
    print("   settled:", done, "after", t, "ticks, block writes:", w.sets)
    print("   +x row from source:", row(w, 1, 0, 0, 9))
    print("   +z row from source:", [w.b[(0, 1, z)][1] if w.b[(0, 1, z)][0] != AIR else 0 for z in range(0, 10)])

    print("2) Overworld lava source on a flat floor (viscous)")
    w, t, done = test_source_on_floor(False)
    print("   settled:", done, "after", t, "ticks (water took the figure above)")
    print("   +x row from source:", row(w, 1, 0, 0, 6))

    print("3) Nether lava source")
    w, t, done = test_source_on_floor(False, nether=True)
    print("   settled:", done, "after", t, "ticks; +x row:", row(w, 1, 0, 0, 9))

    print("4) Waterfall: source on a ledge, 6-block drop")
    w = World(evaporation=False)
    w.fill_air((-12, 1, -12), (12, 8, 12))
    for x in range(-12, 1):
        for z in range(-12, 13):
            w.put((x, 1, z), SOLID); w.put((x, 2, z), SOLID); w.put((x, 3, z), SOLID); w.put((x, 4, z), SOLID); w.put((x, 5, z), SOLID); w.put((x, 6, z), SOLID)
    w.put((0, 7, 0), SOURCE, FULL)  # sits on solid ledge top at y=6 (x<=0)
    for y in range(1, 7):
        w.put((1, y, 0), AIR)
    w.put((-1, 7, 0), SOLID); w.put((0, 7, -1), SOLID); w.put((0, 7, 1), SOLID); w.put((0, 8, 0), SOLID)
    w.schedule((0, 7, 0), 1)
    t, done = w.run()
    col = [(y, w.b[(1, y, 0)][0], w.b[(1, y, 0)][1]) for y in range(7, 0, -1)]
    print("   settled:", done, "after", t, "ticks")
    print("   column x=1 (y, kind, mass), top to bottom:", col)

    print("5) Source removed from a settled puddle: conservation, then evaporation")
    w, t, done = test_source_on_floor(True)
    w.evap = False
    before = w.total_mass((FLOW, SOURCE))
    w.put((0, 1, 0), AIR)
    for dx, dz in [(1, 0), (-1, 0), (0, 1), (0, -1)]:
        w.schedule((dx, 1, dz), 1)
    w.run()
    print("   mass before removal (incl. source 8):", before, "-> after drain, no evaporation:", w.total_mass((FLOW, SOURCE)),
          "(expected", before - FULL, ")")
    w.evap = True
    for p, (k, _, _) in list(w.b.items()):
        if k == FLOW:
            w.schedule(p, 1)
    t0 = w.t
    t, done = w.run()
    print("   with evaporation: settled:", done, "after", t - t0, "more ticks; remaining mass:", w.total_mass())


if __name__ == "__main__":
    main()
