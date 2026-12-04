#!/usr/bin/env python3
"""
Procedurally generates every texture in Realistic Fluids. Re-run to tweak the look:

    pip install pillow numpy
    python tools/generate_textures.py

Everything tiles seamlessly and every animation loops perfectly (all wave numbers and
time frequencies are integers, Voronoi cells live on a torus).

Water textures are deliberately near-white/grey: Minecraft multiplies them by the biome water
colour, exactly like the vanilla textures, so swamp/warm/cold ocean colours keep working.
"""
import json
import os
import sys

import numpy as np
from PIL import Image

TAU = 2.0 * np.pi
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets")
MC_BLOCK = os.path.join(ROOT, "minecraft", "textures", "block")
MC_PART = os.path.join(ROOT, "minecraft", "textures", "particle")
RF_PART = os.path.join(ROOT, "realisticfluids", "textures", "particle")
for d in (MC_BLOCK, MC_PART, RF_PART):
    os.makedirs(d, exist_ok=True)


def grid(S):
    ys, xs = np.mgrid[0:S, 0:S]
    return xs / S, ys / S


def save_strip(frames, path, mcmeta):
    """Stack frames vertically (Minecraft animation format) and write the .mcmeta."""
    strip = np.concatenate(frames, axis=0)
    Image.fromarray(np.clip(strip, 0, 255).astype(np.uint8), "RGBA").save(path)
    with open(path + ".mcmeta", "w") as f:
        json.dump({"animation": mcmeta}, f)


def waves(rng, n, kx_range, ky_range, tfreqs):
    out = []
    while len(out) < n:
        kx = int(rng.integers(*kx_range))
        ky = int(rng.integers(*ky_range))
        if kx == 0 and ky == 0:
            continue
        out.append((kx, ky, int(rng.choice(tfreqs)), rng.random() * TAU))
    return out


def eval_waves(ws, x, y, t, warp=0.0, scroll=None):
    h = np.zeros_like(x)
    norm = 0.0
    for kx, ky, m, ph in ws:
        amp = 1.0 / (1.0 + 0.18 * np.hypot(kx, ky))
        if scroll is None:
            arg = kx * x + ky * y + m * t
        else:  # pattern slides along +y by `scroll` full texture heights per loop
            arg = kx * x + ky * (y - scroll * t) + m * t * 0
        h += amp * np.cos(TAU * arg + ph + warp)
        norm += amp
    return h / norm


# ------------------------------------------------------------------------------ water

def water_frames(S, F, seed, flow):
    rng = np.random.default_rng(seed)
    x, y = grid(S)
    if not flow:
        base_w = waves(rng, 7, (-3, 4), (-3, 4), [-1, 1])
        warp_w = waves(rng, 8, (-5, 6), (-5, 6), [-2, -1, 1, 2])
    else:
        base_w = waves(rng, 7, (-4, 5), (1, 3), [0])
        warp_w = waves(rng, 9, (-7, 8), (1, 4), [0])
        foam_w = waves(rng, 8, (-9, 10), (1, 3), [0])
    frames = []
    for f in range(F):
        t = f / F
        sc = (lambda s: s) if not flow else (lambda s: s)
        if not flow:
            h1 = eval_waves(base_w, x, y, t)
            h2 = eval_waves(warp_w, x, y, t, warp=2.4 * h1)
        else:
            h1 = eval_waves(base_w, x, y, t, scroll=2)
            h2 = eval_waves(warp_w, x, y, t, warp=2.0 * h1, scroll=3)
        caustic = (1.0 - np.abs(np.tanh(2.4 * h2))) ** 3  # bright thin lines where h2 ~ 0
        shade = 0.5 + 0.5 * h1                              # broad light/dark swell
        base = 0.50 + 0.26 * shade
        r = base * 0.92 + 0.42 * caustic
        g = base * 0.97 + 0.42 * caustic
        b = base * 1.00 + 0.40 * caustic
        a = 0.58 + 0.10 * shade + 0.14 * caustic
        if flow:
            hf = eval_waves(foam_w, x, y, t, warp=1.4 * h1, scroll=4)
            streak = np.clip((hf - 0.10) / 0.4, 0, 1) ** 2
            r = r * (1 - 0.75 * streak) + 1.0 * 0.75 * streak
            g = g * (1 - 0.75 * streak) + 1.0 * 0.75 * streak
            b = b * (1 - 0.75 * streak) + 1.0 * 0.75 * streak
            a = a + 0.25 * streak
        frames.append(np.stack([r, g, b, a], axis=-1).clip(0, 1) * 255)
    return frames


# ------------------------------------------------------------------------------ lava

def lava_frames(S, F, seed, flow):
    rng = np.random.default_rng(seed)
    x, y = grid(S)
    gx, gy = (3, 3) if not flow else (3, 5)
    npts = gx * gy
    stretch = 1.0 if not flow else 0.50  # cells elongated along the flow direction (y)
    cells = np.array([[(i + 0.5) / gx, (j + 0.5) / gy] for i in range(gx) for j in range(gy)])
    base = (cells + (rng.random((npts, 2)) - 0.5) * np.array([0.95 / gx, 0.95 / gy])) % 1.0
    ph = rng.random(npts) * TAU
    amp = 0.015 + rng.random(npts) * 0.025
    low = waves(rng, 7, (-3, 4), (-3, 4), [-1, 1])
    fine = waves(rng, 9, (-6, 7), (-6, 7), [-2, -1, 1, 2])
    speckle = rng.random((S, S))
    crust_a = np.array([20, 12, 10]) / 255.0
    crust_b = np.array([66, 36, 28]) / 255.0
    stops = [0.0, 0.35, 0.7, 1.0]
    cr = [120, 215, 255, 255]
    cg = [14, 55, 120, 205]
    cb = [3, 4, 14, 80]
    frames = []
    for f in range(F):
        t = f / F
        px = (base[:, 0] + amp * np.cos(TAU * (t + ph / TAU))) % 1.0
        py = (base[:, 1] + amp * np.sin(TAU * (t + ph / TAU)) + (2.0 * t if flow else 0.0)) % 1.0
        dx = np.abs(x[..., None] - px)
        dx = np.minimum(dx, 1 - dx)
        dy = np.abs(y[..., None] - py)
        dy = np.minimum(dy, 1 - dy) * stretch
        d = np.sqrt(dx * dx + dy * dy)
        two = np.partition(d, 1, axis=-1)[..., :2]
        f1 = two.min(axis=-1)
        f2 = two.max(axis=-1)
        edge = f2 - f1
        n_low = 0.5 + 0.5 * eval_waves(low, x, y, t)
        n_fine = 0.5 + 0.5 * eval_waves(fine, x, y, t)
        crack = np.clip(1 - edge / 0.045, 0, 1) ** 1.4
        wide = np.clip(1 - edge / 0.20, 0, 1) ** 1.8
        heat = crack * (0.55 + 0.55 * n_fine) + wide * (0.10 + 0.35 * n_low)
        heat = heat * (0.9 + 0.1 * np.cos(TAU * (t + n_low)))
        heat = np.clip(heat, 0, 1)
        crust = crust_a[None, None, :] * (1 - n_low[..., None]) + crust_b[None, None, :] * n_low[..., None]
        crust = crust * (0.85 + 0.3 * speckle[..., None])
        mask = np.clip(heat * 1.15, 0, 1)
        glow = np.stack([np.interp(mask, stops, cr), np.interp(mask, stops, cg), np.interp(mask, stops, cb)], axis=-1) / 255.0
        col = crust * (1 - mask[..., None]) + glow * mask[..., None]
        rgba = np.concatenate([col, np.ones((S, S, 1))], axis=-1)
        frames.append(rgba.clip(0, 1) * 255)
    return frames


# ------------------------------------------------------------------------------ particles

def supersample(img, S):
    return np.asarray(Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), "RGBA").resize((S, S), Image.LANCZOS)).astype(np.float64)


def bubble_image(S=32):
    N = S * 4
    yy, xx = np.mgrid[0:N, 0:N]
    c = (N - 1) / 2
    R = N * 0.44
    dx = (xx - c) / R
    dy = (yy - c) / R
    r = np.hypot(dx, dy)
    ang = np.arctan2(dy, dx)
    rim = np.exp(-(((r - 0.90) / 0.085) ** 2))
    light = 0.5 + 0.5 * np.cos(ang + 3 * np.pi / 4)           # strong top-left
    light2 = np.clip(np.cos(ang - np.pi / 4), 0, 1) ** 3       # secondary bottom-right arc
    a = rim * (0.30 + 0.70 * np.clip(light + 0.55 * light2, 0, 1))
    a = np.maximum(a, (r < 0.90) * 0.09)
    spot = np.exp(-(((dx + 0.40) / 0.14) ** 2 + ((dy + 0.42) / 0.09) ** 2))
    spot2 = np.exp(-(((dx - 0.42) / 0.07) ** 2 + ((dy - 0.40) / 0.05) ** 2)) * 0.6
    a = np.clip(np.maximum(a, np.maximum(spot, spot2)), 0, 1)
    col = np.zeros((N, N, 3))
    col[..., 0], col[..., 1], col[..., 2] = 205, 232, 255
    hl = np.clip(np.maximum(spot, spot2), 0, 1)[..., None]
    col = col * (1 - hl) + 255 * hl
    img = np.concatenate([col, a[..., None] * 255], axis=-1)
    return supersample(img, S)


def foam_frames(S=32, n_frames=4, seed=5):
    N = S * 4
    rng = np.random.default_rng(seed)
    yy, xx = np.mgrid[0:N, 0:N]
    circles = []
    for _ in range(46):
        ang = rng.random() * TAU
        rad = 0.55 * np.sqrt(rng.random())
        circles.append((N / 2 + np.cos(ang) * rad * N * 0.5, N / 2 + np.sin(ang) * rad * N * 0.5, N * (0.025 + 0.075 * rng.random() ** 1.6)))
    frames = []
    for k in range(n_frames):
        keep = int(len(circles) * (1.0 - 0.20 * k))
        shrink = 1.0 - 0.08 * k
        fade = 0.95 - 0.13 * k
        trans = np.ones((N, N))
        for (cx, cy, rr) in circles[:keep]:
            rr = rr * shrink
            d = np.hypot(xx - cx, yy - cy) / rr
            fill = np.clip(1 - d, 0, 1) ** 0.4 * (d < 1) * 0.50
            ring = np.exp(-(((d - 0.88) / 0.14) ** 2)) * 0.55
            spot = np.exp(-(((xx - (cx - rr * 0.35)) / (rr * 0.22)) ** 2 + ((yy - (cy - rr * 0.38)) / (rr * 0.18)) ** 2)) * 0.8
            a = np.clip(fill + ring + spot, 0, 1)
            trans *= (1 - a)
        alpha = (1 - trans) * fade
        col = np.zeros((N, N, 3))
        col[..., 0], col[..., 1], col[..., 2] = 246, 251, 255
        img = np.concatenate([col, alpha[..., None] * 255], axis=-1)
        frames.append(supersample(img, S))
    return frames


def lava_bubble_frames(S=32, seed=9):
    N = S * 4
    rng = np.random.default_rng(seed)
    yy, xx = np.mgrid[0:N, 0:N]
    c = (N - 1) / 2
    frames = []
    for k in range(3):
        R = N * (0.34 + 0.05 * k)
        dx = (xx - c) / R
        dy = (yy - c * 1.08) / R
        r = np.hypot(dx, dy)
        disc = np.clip((1 - r) / 0.08, 0, 1)
        t = np.clip(1 - r, 0, 1)
        heat = 0.25 + 0.35 * k / 2 + 0.5 * t ** 1.3
        hl = np.exp(-(((dx + 0.35) / 0.22) ** 2 + ((dy + 0.38) / 0.14) ** 2))
        R_ = np.interp(heat, [0, 0.4, 0.8, 1], [70, 200, 255, 255])
        G_ = np.interp(heat, [0, 0.4, 0.8, 1], [12, 60, 150, 235])
        B_ = np.interp(heat, [0, 0.4, 0.8, 1], [4, 6, 30, 140])
        R_ = R_ * (1 - hl * 0.6) + 255 * hl * 0.6
        G_ = G_ * (1 - hl * 0.6) + 245 * hl * 0.6
        B_ = B_ * (1 - hl * 0.6) + 170 * hl * 0.6
        img = np.stack([R_, G_, B_, disc * 255 * 0.95], axis=-1)
        frames.append(supersample(img, S))
    # pop: broken ring + flying specks
    R = N * 0.40
    dx = (xx - c) / R
    dy = (yy - c) / R
    r = np.hypot(dx, dy)
    ang = np.arctan2(dy, dx)
    gaps = 0.5 + 0.5 * np.cos(ang * 5 + 1.3)
    ring = np.exp(-(((r - 0.85) / 0.10) ** 2)) * (gaps > 0.35)
    a = ring * 0.85
    for _ in range(10):
        a_ang = rng.random() * TAU
        a_r = 0.9 + 0.45 * rng.random()
        sx, sy = np.cos(a_ang) * a_r, np.sin(a_ang) * a_r
        a = np.maximum(a, np.exp(-(((dx - sx) ** 2 + (dy - sy) ** 2) / 0.006)) * 0.9)
    img = np.stack([np.full_like(a, 255), np.full_like(a, 140) + 60 * (a > 0.6), np.full_like(a, 20), a * 255], axis=-1)
    frames.append(supersample(img, S))
    return frames


def write_png(arr, path):
    Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGBA").save(path)


def main():
    print("water still...")
    ws = water_frames(64, 24, seed=3, flow=False)
    save_strip(ws, os.path.join(MC_BLOCK, "water_still.png"), {"frametime": 3, "interpolate": True})
    write_png(np.concatenate([ws[0][..., :3], ws[0][..., 3:] * 0.55], axis=-1), os.path.join(MC_BLOCK, "water_overlay.png"))

    print("water flow...")
    wf = water_frames(64, 24, seed=11, flow=True)
    save_strip(wf, os.path.join(MC_BLOCK, "water_flow.png"), {"frametime": 3, "interpolate": True})

    print("lava still...")
    ls = lava_frames(64, 24, seed=21, flow=False)
    save_strip(ls, os.path.join(MC_BLOCK, "lava_still.png"), {"frametime": 6, "interpolate": True})

    print("lava flow...")
    lf = lava_frames(64, 24, seed=33, flow=True)
    save_strip(lf, os.path.join(MC_BLOCK, "lava_flow.png"), {"frametime": 6, "interpolate": True})

    print("particles...")
    b = bubble_image(32)
    write_png(b, os.path.join(RF_PART, "bubble.png"))
    write_png(b, os.path.join(MC_PART, "bubble.png"))  # replaces the vanilla bubble sprite too
    for i, fr in enumerate(foam_frames()):
        write_png(fr, os.path.join(RF_PART, f"foam_{i}.png"))
    for i, fr in enumerate(lava_bubble_frames()):
        write_png(fr, os.path.join(RF_PART, f"lava_bubble_{i}.png"))
    print("done")


if __name__ == "__main__":
    sys.exit(main())
