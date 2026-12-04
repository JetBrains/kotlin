#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""charts.py <bench-out> <outdir> <config>... : build charts from bench.sh output (needs matplotlib).

For each config the timed run at the (lower) median wall time is drawn (timeline.py --median). The figures are sized for a
6.5-inch text width and written at 300 dpi, so the font sizes are the printed sizes.
  timelines.png       one row per module, all configs on the same time axis, critical path in red
  critical_path.png   the tasks of the critical path as bars over time, one row per module on it,
                      for the first and the last config on the same time axis
  wall_time.png       median wall time per config with the min-max range
Colors: each config has one color in every chart (stock gray, chained purple, flat orange; others
from a fixed list); task kinds have their own colors (Kotlin compile, Java compile, Kosabi ABI).
"""
import json
import statistics
import sys
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
from matplotlib.patches import Patch  # noqa: E402

sys.path.insert(0, str(Path(__file__).parent))
import timeline  # noqa: E402

WIDTH_IN = 6.5
DPI = 300
TASK_COLORS = {"compileKotlin": "#4C78A8", "compileJava": "#9ECAE9", "kosabi": "#54A24B", "other": "#BAB0AC"}
TASK_LABELS = {"compileKotlin": "Kotlin compile", "compileJava": "Java compile", "kosabi": "Kosabi ABI", "other": "other"}
CRITICAL = "#D62728"
CONFIG_COLORS = {"stock": "#7F7F7F", "chained": "#8E6BB8", "flat": "#F58518"}
EXTRA_COLORS = ["#2CA02C", "#17BECF", "#8C564B", "#E377C2"]
CONFIG_NAMES = {"stock": "Stock", "chained": "Kosabi chained", "flat": "Kosabi flat"}

plt.rcParams.update({
    "font.family": "DejaVu Sans",
    "font.size": 9,
    "axes.titlesize": 10,
    "axes.labelsize": 9,
    "xtick.labelsize": 9,
    "ytick.labelsize": 9,
    "legend.fontsize": 8.5,
    "axes.spines.top": False,
    "axes.spines.right": False,
    "axes.titlelocation": "left",
    "axes.titleweight": "bold",
})


def config_color(config: str, index: int) -> str:
    return CONFIG_COLORS.get(config, EXTRA_COLORS[index % len(EXTRA_COLORS)])


def name(config: str) -> str:
    return CONFIG_NAMES.get(config, config)


def kind(task: str) -> str:
    if task.startswith("kosabi"):
        return "kosabi"
    return task if task in ("compileKotlin", "compileJava") else "other"


def short(module: str) -> str:
    return module.lstrip(":")


def load(out: Path, config: str):
    rid = timeline.median_run(out, config)
    run, tasks, deps = timeline.load(out, rid)
    cp = timeline.critical_path(tasks, deps)
    work = [t for t in tasks.values() if t["outcome"] == "EXECUTED" and t["end"] - t["start"] >= 0.02]
    return {"config": config, "id": rid, "wall": run["wall_ms"] / 1000, "tasks": work, "cp": cp}


def titles_at_left_edge(fig):
    """Moves every axes title to the left edge of the figure (long titles would otherwise run past
    the right edge of axes that start after wide tick labels). Call after tight_layout."""
    for ax in fig.axes:
        text = ax.get_title(loc="left")
        if not text:
            continue
        color = ax._left_title.get_color()
        ax.set_title("", loc="left")
        ax.annotate(text, xy=(0.01, 1.0), xycoords=(fig.transFigure, ax.transAxes), xytext=(0, 6),
                    textcoords="offset points", ha="left", va="bottom", color=color,
                    fontsize=plt.rcParams["axes.titlesize"], fontweight="bold")


def task_legend(fig, y, kinds=("compileKotlin", "compileJava", "kosabi")):
    handles = [Patch(color=TASK_COLORS[k], label=TASK_LABELS[k]) for k in kinds]
    handles.append(Patch(color=CRITICAL, label="critical path"))
    fig.legend(handles=handles, loc="lower center", bbox_to_anchor=(0.5, y), ncol=len(handles), frameon=False)


def timelines(data, path: Path):
    xmax = max(d["wall"] for d in data) * 1.04
    fig, axes = plt.subplots(len(data), 1, figsize=(WIDTH_IN, 2.3 * len(data) + 0.6), sharex=True)
    axes = list(axes) if len(data) > 1 else [axes]
    for i, (ax, d) in enumerate(zip(axes, data)):
        mods = {}
        for t in d["tasks"]:
            mods.setdefault(t["module"], []).append(t)
        order = sorted(mods, key=lambda m: min(t["start"] for t in mods[m]))
        row = {m: n for n, m in enumerate(order)}
        cp = {t["path"] for t in d["cp"]}
        for t in d["tasks"]:
            on_path = t["path"] in cp
            ax.barh(row[t["module"]], t["end"] - t["start"], left=t["start"], height=0.85,
                    color=CRITICAL if on_path else TASK_COLORS[kind(t["task"])], linewidth=0,
                    zorder=3 if on_path else 2)
        ax.axvline(d["wall"], color=config_color(d["config"], i), linewidth=1.2, linestyle="--", zorder=4)
        ax.text(d["wall"] + xmax * 0.008, len(order) * 0.04, f"{d['wall']:.1f} s", va="top", ha="left",
                color=config_color(d["config"], i), fontweight="bold")
        ax.set_ylim(len(order), -1)
        ax.set_yticks([])
        ax.set_ylabel(f"{len(order)} modules")
        ax.set_title(f"{name(d['config'])}: median run, {d['wall']:.1f} s", color=config_color(d["config"], i))
        ax.set_xlim(0, xmax)
        ax.grid(axis="x", color="#E5E5E5", linewidth=0.6, zorder=0)
    axes[-1].set_xlabel("Time since the build command started (s)")
    task_legend(fig, 0.0)
    fig.tight_layout(rect=(0, 0.035, 1, 1))
    titles_at_left_edge(fig)
    fig.savefig(path, dpi=DPI)
    plt.close(fig)


def path_modules(cp):
    """The critical path grouped by module: one entry per consecutive run of one module's tasks,
    without tasks shorter than 50 ms (classes, jar, configuration checks)."""
    groups = []
    for t in cp:
        if t["end"] - t["start"] < 0.05:
            continue
        if groups and groups[-1]["module"] == t["module"]:
            groups[-1]["tasks"].append(t)
        else:
            groups.append({"module": t["module"], "tasks": [t]})
    return groups


def critical(data, path: Path):
    pair = [data[0], data[-1]] if len(data) > 1 else data
    idx = [0, len(data) - 1] if len(data) > 1 else [0]
    xmax = max(d["wall"] for d in pair) * 1.18
    groups = [path_modules(d["cp"]) for d in pair]
    heights = [max(len(g), 2) + 1.2 for g in groups]
    fig, axes = plt.subplots(len(pair), 1, figsize=(WIDTH_IN, 0.18 * sum(heights) + 1.3), sharex=True,
                             gridspec_kw={"height_ratios": heights})
    axes = list(axes) if len(pair) > 1 else [axes]
    for ax, d, gs, i in zip(axes, pair, groups, idx):
        for r, g in enumerate(gs):
            for t in g["tasks"]:
                ax.barh(r, t["end"] - t["start"], left=t["start"], height=0.72, color=TASK_COLORS[kind(t["task"])],
                        edgecolor=CRITICAL, linewidth=0.8)
            end = g["tasks"][-1]["end"]
            dur = sum(t["end"] - t["start"] for t in g["tasks"])
            ax.text(end + xmax * 0.008, r, f"{dur:.1f} s", va="center", ha="left", fontsize=8)
        ax.set_yticks(range(len(gs)), [short(g["module"]) for g in gs])
        ax.set_ylim(len(gs) - 0.4, -0.6)
        ax.tick_params(axis="y", length=0)
        ax.set_xlim(0, xmax)
        ax.grid(axis="x", color="#E5E5E5", linewidth=0.6, zorder=0)
        ax.set_axisbelow(True)
        ax.set_title(f"{name(d['config'])}: critical path through {len(gs)} modules, {d['wall']:.1f} s",
                     color=config_color(d["config"], i))
    axes[-1].set_xlabel("Time since the build command started (s)")
    handles = [Patch(color=TASK_COLORS[k], label=TASK_LABELS[k]) for k in ("compileKotlin", "compileJava", "kosabi")]
    fig.legend(handles=handles, loc="lower center", bbox_to_anchor=(0.5, 0.0), ncol=3, frameon=False)
    fig.tight_layout(rect=(0, 0.045, 1, 1))
    titles_at_left_edge(fig)
    fig.savefig(path, dpi=DPI)
    plt.close(fig)


def wall(out: Path, configs, path: Path):
    rows = timeline.runs(out).values()
    vals = [[r["wall_ms"] / 1000 for r in rows if r["config"] == c and r["kind"] == "timed" and r["rc"] == 0]
            for c in configs]
    med = [statistics.median(v) for v in vals]
    fig, ax = plt.subplots(figsize=(WIDTH_IN, 3.0))
    x = list(range(len(configs)))
    ax.bar(x, med, color=[config_color(c, i) for i, c in enumerate(configs)], width=0.55, zorder=2)
    ax.errorbar(x, med, yerr=[[m - min(v) for m, v in zip(med, vals)], [max(v) - m for m, v in zip(med, vals)]],
                fmt="none", ecolor="black", capsize=5, linewidth=1, zorder=3)
    for i, (m, v) in enumerate(zip(med, vals)):
        ax.text(i, max(v) + max(med) * 0.03, f"{m:.1f} s  ({med[0] / m:.2f}×)", ha="center", va="bottom")
    ax.set_xticks(x, [name(c) for c in configs])
    ax.set_ylabel("Clean-build wall time (s)")
    ax.set_ylim(0, max(max(v) for v in vals) * 1.18)
    ax.grid(axis="y", color="#E5E5E5", linewidth=0.6, zorder=0)
    ax.set_title(f"Median of {min(len(v) for v in vals)} clean builds per configuration (error bars: min–max)")
    fig.tight_layout()
    titles_at_left_edge(fig)
    fig.savefig(path, dpi=DPI)
    plt.close(fig)


def main():
    out, dest, configs = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3:]
    dest.mkdir(parents=True, exist_ok=True)
    data = [load(out, c) for c in configs]
    timelines(data, dest / "timelines.png")
    critical(data, dest / "critical_path.png")
    wall(out, configs, dest / "wall_time.png")
    (dest / "charts.json").write_text(json.dumps(
        [{"config": d["config"], "run": d["id"], "wall_s": d["wall"],
          "critical_path": [{"task": t["path"], "start": t["start"], "end": t["end"]} for t in d["cp"]]} for d in data],
        indent=1))
    print("charts in", dest)


if __name__ == "__main__":
    main()
