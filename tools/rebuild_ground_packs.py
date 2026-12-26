#!/usr/bin/env python3
"""Rebuilds the three Phase-6 ground packs for P6-11 batch 16.

The user-owned source packs live in ``载具包/`` (git-ignored). This tool reads the newest
``<base_name>_v<version>.zip`` source, installs the freshly prepared models/textures, rewrites the
exact lamp anchors (bone local = world lamp - bone origin), scales/hitbox/seat/camera/ground
numbers, installs the new content-addressed engine OGGs (including optional ``rev``), and writes
versioned archives named ``<base_name>_v<version>.zip`` to an output directory (optionally
installing them). Both modes write the configured version into ``manifest.json``; installing also
removes stale same-prefix archives and refreshes ``SHA256SUMS.txt``.

Usage:
    python tools/rebuild_ground_packs.py --source-dir 载具包 \
        --work-dir .arts/ground-pack-work-b11 --audio-dir .arts/ground-pack-work-b11/audio \
        --out-dir build/ground-pack-out [--install-dir 载具包] [--run-packs-dir <dir>]
        [--definition-only]

``--definition-only`` keeps every existing model/texture/sound/light entry untouched and only
rewrites ``vehicle.jsonc`` plus the manifest version; use it for idempotent config/schema backfills
such as drivetrain.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import re
import shutil
import zipfile
from pathlib import Path

PACKS = [
    {
        "base_name": "福特野马65",
        "version": "1.1.1",
        "model_dir": "mustang",
        "model": "mustang_65.bbmodel",
        "prefix": "mustang",
        "scale": 1.06,
        "origin_offset": [0.0, -0.02, 0.0],
        "seat": {"x": 0.51, "y": 0.30, "z": -0.13},
        "eye_height": 1.86,
        "hitbox": {"width": 2.53, "height": 1.86},
        "third_person_distance": 6.4,
        "third_person_y_offset": 1.0,
        "ground": {
            "wheel_radius": 0.4803,
            "wheelbase": 3.0475,
            "track_width": 1.6099,
            "launch_control_enabled": True,
            "launch_charge_seconds": 1.5,
            "launch_speed_ratio": 0.38,
            # Classic rear-drive muscle car: lock a little faster under power than on coast.
            "tire_type": "ROAD",
            "drivetrain": {"layout": "RWD", "lsd_accel": 0.25, "lsd_coast": 0.10},
            "wheel_positions": [
                [-0.8050, 0.4803, 1.6891],
                [0.8050, 0.4803, 1.6891],
                [-0.8050, 0.4803, -1.3581],
                [0.8050, 0.4803, -1.3581],
            ],
        },
        "lights": {
            "file": "lights/mustang_65.json",
            "bone": "mustang2",
            "headlight": {"world": [(-0.844, 0.719, 2.46), (0.844, 0.719, 2.46)],
                          "axis": (0.0, -0.12, 1.0), "flare": 0.36, "beam": (3.2, 11.0),
                          "color": "FFF2D6"},
            # Real three-bar Mustang tail lamps: the authored lens cubes sit at
            # x=+/-0.625/0.750/0.875, y=0.875, cube z=-2.344. The lamp group centre is the
            # middle bar, not the old boot-latch cubes at (+/-0.919, 0.672, -2.439).
            "tail": {"world": [(-0.75, 0.875, -2.344), (0.75, 0.875, -2.344)],
                     "axis": (0.0, 0.0, -1.0), "flare": 0.28, "beam": (0.0, 0.0),
                     "color": "CC1818"},
            "brake": {"world": [(-0.75, 0.875, -2.344), (0.75, 0.875, -2.344)],
                      "axis": (0.0, 0.0, -1.0), "flare": 0.36, "beam": (0.0, 0.0),
                      "color": "FF1A1A"},
            # Inner reverse lamp of the tail panel (authored inner bar at +/-0.500).
            "reverse": {"world": [(-0.50, 0.875, -2.375), (0.50, 0.875, -2.375)],
                        "axis": (0.0, 0.0, -1.0), "flare": 0.18, "beam": (0.0, 0.0),
                        "color": "E8F6FF"},
            # Batch 14: the outer three-bar lens carries the amber indicators, the inner bar
            # keeps reverse/brake. Left is +X, right is -X (front faces +Z).
            "turn_left_rear": {"world": [(0.875, 0.875, -2.42)],
                               "axis": (0.0, 0.0, -1.0), "flare": 0.24, "beam": (0.0, 0.0),
                               "color": "FF9900"},
            "turn_right_rear": {"world": [(-0.875, 0.875, -2.42)],
                                "axis": (0.0, 0.0, -1.0), "flare": 0.24, "beam": (0.0, 0.0),
                                "color": "FF9900"},
            # Below the main headlight lens, on the front valance.
            "turn_left_front": {"world": [(0.84, 0.50, 2.47)],
                                "axis": (0.0, -0.15, 1.0), "flare": 0.24, "beam": (0.0, 0.0),
                                "color": "FF9900"},
            "turn_right_front": {"world": [(-0.84, 0.50, 2.47)],
                                 "axis": (0.0, -0.15, 1.0), "flare": 0.24, "beam": (0.0, 0.0),
                                 "color": "FF9900"},
        },
        "rev": True,
        "audio_source": "rally_car",
        "thirds": None,
        # Explicit vanilla fuel list (P6-9 batch 15): the GUI cannot resolve the
        # "vanilla_furnace_fuel" preset into an item icon, so street cars declare
        # exactly what they burn.
        "fuel": [
            {"item": "minecraft:coal", "count": 1, "fuel_value": 1.0},
            {"item": "minecraft:charcoal", "count": 1, "fuel_value": 1.0},
            {"item": "minecraft:coal_block", "count": 1, "fuel_value": 9.0},
        ],
        "attribution": {
            "pack_display": "Ford Mustang '65 / 福特野马 65",
            "model_title": "Ford Mustang '65 - '69",
            "source_file": "ford-mustang-65-69.bbmodel",
            "author": "@9greenworks",
            "source_url": "https://blockbenchworkshop.com/model/9greenworks/ford-mustang-65-69",
            "changes": (
                "Removed baked driver NPC geometry, aligned +Z forward and y=0 wheel ground plane, "
                "split two-level steering rig, bound Fly Me to the Mcoo ground animation variables, "
                "and added bone-local vehicle lights and MIT Polaris-Vehicle engine audio."
            ),
        },
    },
    {
        "base_name": "福特野马65赛道版",
        "version": "1.1.1",
        "model_dir": "mustang_race",
        "model": "mustang_65_race.bbmodel",
        "prefix": "mustang_race",
        "scale": 1.06,
        "origin_offset": [0.0, -0.02, 0.0],
        "seat": {"x": 0.51, "y": 0.23, "z": -0.15},
        "eye_height": 1.79,
        "hitbox": {"width": 2.53, "height": 1.79},
        "third_person_distance": 6.4,
        "third_person_y_offset": 0.9,
        "ground": {
            "wheel_radius": 0.4803,
            "wheelbase": 3.0475,
            "track_width": 1.5970,
            "launch_control_enabled": True,
            "launch_charge_seconds": 1.5,
            "launch_speed_ratio": 0.48,
            # Track rear-drive setup: a much tighter LSD for clean corner exits.
            "tire_type": "RACE",
            "drivetrain": {"layout": "RWD", "lsd_accel": 0.55, "lsd_coast": 0.25},
            "wheel_positions": [
                [-0.7985, 0.4803, 1.6667],
                [0.7985, 0.4803, 1.6667],
                [-0.7985, 0.4803, -1.3803],
                [0.7985, 0.4803, -1.3803],
            ],
        },
        "lights": {
            "file": "lights/mustang_65_race.json",
            "bone": "mustang",
            "headlight": {"world": [(-0.844, 0.656, 2.44), (0.844, 0.656, 2.44)],
                          "axis": (0.0, -0.12, 1.0), "flare": 0.36, "beam": (3.4, 13.0),
                          "color": "E8F4FF"},
            # Track body: the tail panel sits 0.047 lower; the three-bar lamp groups are at
            # x=+/-0.625/0.750/0.875, y=0.812, cube z=-2.365.
            "tail": {"world": [(-0.75, 0.812, -2.365), (0.75, 0.812, -2.365)],
                     "axis": (0.0, 0.0, -1.0), "flare": 0.28, "beam": (0.0, 0.0),
                     "color": "CC1818"},
            "brake": {"world": [(-0.75, 0.812, -2.365), (0.75, 0.812, -2.365)],
                      "axis": (0.0, 0.0, -1.0), "flare": 0.36, "beam": (0.0, 0.0),
                      "color": "FF1A1A"},
            "reverse": {"world": [(-0.50, 0.812, -2.396), (0.50, 0.812, -2.396)],
                        "axis": (0.0, 0.0, -1.0), "flare": 0.18, "beam": (0.0, 0.0),
                        "color": "E8F6FF"},
            "turn_left_rear": {"world": [(0.875, 0.812, -2.44)],
                               "axis": (0.0, 0.0, -1.0), "flare": 0.24, "beam": (0.0, 0.0),
                               "color": "FF9900"},
            "turn_right_rear": {"world": [(-0.875, 0.812, -2.44)],
                                "axis": (0.0, 0.0, -1.0), "flare": 0.24, "beam": (0.0, 0.0),
                                "color": "FF9900"},
            "turn_left_front": {"world": [(0.84, 0.50, 2.46)],
                                "axis": (0.0, -0.15, 1.0), "flare": 0.24, "beam": (0.0, 0.0),
                                "color": "FF9900"},
            "turn_right_front": {"world": [(-0.84, 0.50, 2.46)],
                                 "axis": (0.0, -0.15, 1.0), "flare": 0.24, "beam": (0.0, 0.0),
                                 "color": "FF9900"},
        },
        "rev": True,
        "audio_source": "formula_car",
        # The authored track splitter (front_fender) sits only 0.0159 blocks above the tyre
        # contact plane; at scale 1.06 minus the -0.02 grip trim that is -0.003 (clipping the
        # ground). Raise the bone's elements by 0.07 so the rendered splitter keeps > 0.05.
        "splitter": {"bone": "front_fender", "lift": 0.07},
        # Track fuel burns hotter: coal blocks and blaze items only (no charcoal).
        "fuel": [
            {"item": "minecraft:coal", "count": 1, "fuel_value": 1.0},
            {"item": "minecraft:coal_block", "count": 1, "fuel_value": 9.0},
            {"item": "minecraft:blaze_rod", "count": 1, "fuel_value": 4.0},
            {"item": "minecraft:blaze_powder", "count": 1, "fuel_value": 2.0},
        ],
        "thirds": {
            "zh": "福特野马 65 赛道版",
            "en": "Ford Mustang '65 Track",
            "zh_description": "宽体套件、前铲与尾翼齐全的赛道版野马，极速 36 m/s，仅适合平地竞速。",
            "en_description": "Widebody track Mustang with splitter and wing, 36 m/s top speed, flat ground only.",
        },
        "attribution": {
            "pack_display": "Ford Mustang '65 Track / 福特野马 65 赛道版",
            "model_title": "Ford Mustang '65 - '69 (Modified)",
            "source_file": "ford-mustang-65-69-modified.bbmodel",
            "author": "@9greenworks",
            "source_url": "https://blockbenchworkshop.com/model/9greenworks/ford-mustang-65-69-modified",
            "changes": (
                "Removed baked driver NPC geometry, aligned +Z forward and y=0 wheel ground plane, "
                "raised front splitter for ground clearance, split two-level steering rig, bound "
                "Fly Me to the Mcoo ground animation variables, and added bone-local vehicle lights "
                "and MIT Polaris-Vehicle engine audio."
            ),
        },
    },
    {
        "base_name": "侏罗纪公园吉普",
        "version": "1.1.1",
        "model_dir": "jeep",
        "model": "jurassic_park_jeep.bbmodel",
        "prefix": "jeep",
        "scale": 1.95,
        "origin_offset": [0.0, -0.02, 0.0],
        "seat": {"x": 0.44, "y": 0.94, "z": -0.49},
        "eye_height": 2.44,
        "hitbox": {"width": 2.26, "height": 2.44},
        "third_person_distance": 7.2,
        "third_person_y_offset": 1.2,
        "ground": {
            "wheel_radius": 0.4875,
            "wheelbase": 3.0472,
            "track_width": 1.0359,
            "launch_control_enabled": True,
            "launch_charge_seconds": 1.5,
            "launch_speed_ratio": 0.30,
            # Off-road 4WD: slightly rear-biased torque split plus a locked-ish LSD.
            "tire_type": "OFFROAD",
            "drivetrain": {"layout": "AWD", "front_torque_ratio": 0.45,
                           "lsd_accel": 0.40, "lsd_coast": 0.20},
            "wheel_positions": [
                [-0.5174, 0.4875, 1.5236],
                [0.5174, 0.4875, 1.5236],
                [-0.5174, 0.4875, -1.5236],
                [0.5174, 0.4875, -1.5236],
            ],
        },
        "lights": {
            "file": "lights/jp_jeep.json",
            "bone": "jeep-body",
            "headlight": {"world": [(-0.438, 0.347, 1.17), (0.438, 0.347, 1.17)],
                          "axis": (0.0, -0.18, 1.0), "flare": 0.36, "beam": (4.4, 12.0),
                          "color": "FFE9B8"},
            # Batch 14: the upper amber lens (the old reverse lamp position) becomes the amber
            # indicator, while the reverse lamp moves to the lower outer corners of the beige
            # rear bumper (x=+/-0.44, y=0.30 on the z=-1.125 tail face, +0.015 proud).
            "tail": {"file_bone": "jeep-taillights",
                     "world": [(-0.389, 0.570, -1.142), (0.389, 0.570, -1.142)],
                     "axis": (0.0, 0.0, -1.0), "flare": 0.28, "beam": (0.0, 0.0),
                     "color": "CC1818"},
            "brake": {"file_bone": "jeep-taillights",
                      "world": [(-0.389, 0.570, -1.142), (0.389, 0.570, -1.142)],
                      "axis": (0.0, 0.0, -1.0), "flare": 0.36, "beam": (0.0, 0.0),
                      "color": "FF1A1A"},
            "reverse": {"file_bone": "jeep-body",
                        "world": [(-0.44, 0.30, -1.14), (0.44, 0.30, -1.14)],
                        "axis": (0.0, 0.0, -1.0), "flare": 0.20, "beam": (0.0, 0.0),
                        "color": "E8F6FF"},
            "turn_left_rear": {"file_bone": "jeep-taillights",
                               "world": [(0.389, 0.692, -1.142)],
                               "axis": (0.0, 0.0, -1.0), "flare": 0.24, "beam": (0.0, 0.0),
                               "color": "FF9900"},
            "turn_right_rear": {"file_bone": "jeep-taillights",
                                "world": [(-0.389, 0.692, -1.142)],
                                "axis": (0.0, 0.0, -1.0), "flare": 0.24, "beam": (0.0, 0.0),
                                "color": "FF9900"},
            # The front bumper face is z=1.219; mount below/outboard of the round headlights.
            "turn_left_front": {"file_bone": "jeep-body",
                                "world": [(0.47, 0.30, 1.225)],
                                "axis": (0.0, -0.15, 1.0), "flare": 0.24, "beam": (0.0, 0.0),
                                "color": "FF9900"},
            "turn_right_front": {"file_bone": "jeep-body",
                                 "world": [(-0.47, 0.30, 1.225)],
                                 "axis": (0.0, -0.15, 1.0), "flare": 0.24, "beam": (0.0, 0.0),
                                 "color": "FF9900"},
        },
        "rev": False,
        "audio_source": "suv",
        "thirds": None,
        # Off-road jeep accepts the classic coal pair plus coal blocks and blaze rods.
        "fuel": [
            {"item": "minecraft:coal", "count": 1, "fuel_value": 1.0},
            {"item": "minecraft:charcoal", "count": 1, "fuel_value": 1.0},
            {"item": "minecraft:coal_block", "count": 1, "fuel_value": 9.0},
            {"item": "minecraft:blaze_rod", "count": 1, "fuel_value": 4.0},
        ],
        "attribution": {
            "pack_display": "Jurassic Park Jeep / 侏罗纪公园吉普",
            "model_title": "Jurassic Park Jeep",
            "source_file": "jurassic-park-jeep.bbmodel",
            "author": "@9greenworks",
            "source_url": "https://blockbenchworkshop.com/model/9greenworks/jurassic-park-jeep",
            "changes": (
                "Aligned +Z forward and y=0 wheel ground plane, made windshield glass panes "
                "transparent for first-person driving visibility, split two-level PCA steering "
                "rig, bound Fly Me to the Mcoo ground animation variables, and added bone-local "
                "vehicle lights and MIT Polaris-Vehicle engine audio."
            ),
        },
    },
]


def output_name(pack: dict) -> str:
    """Canonical versioned archive name: ``<base_name>_v<version>.zip``."""
    return f"{pack['base_name']}_v{pack['version']}.zip"


def version_key(version: str) -> tuple[int, ...]:
    return tuple(int(part) for part in version.split("."))


def resolve_source_pack(source_dir: Path, pack: dict) -> Path:
    """Finds the newest versioned source, falling back to the legacy unversioned name.

    The exact configured version wins so re-running the tool is idempotent; otherwise the highest
    existing ``<base_name>_v<version>.zip`` is upgraded, which is what happens after a version bump.
    """
    exact = source_dir / output_name(pack)
    if exact.is_file():
        return exact
    pattern = re.compile(
        "^" + re.escape(pack["base_name"]) + r"_v([0-9]+(?:\.[0-9]+)*)\.zip$")
    candidates = []
    for path in source_dir.glob(pack["base_name"] + "_v*.zip"):
        match = pattern.match(path.name)
        if match and path.is_file():
            candidates.append((version_key(match.group(1)), path))
    if candidates:
        return max(candidates, key=lambda row: row[0])[1]
    legacy = source_dir / f"{pack['base_name']}.zip"
    if legacy.is_file():
        return legacy
    raise SystemExit(
        f"missing source pack: {exact} (or legacy {legacy})")


def cleanup_old_versions(directory: Path, pack: dict) -> None:
    """Removes same-prefix versioned archives other than the configured output plus legacy names."""
    if not directory.is_dir():
        return
    keep = output_name(pack)
    pattern = re.compile(
        "^" + re.escape(pack["base_name"]) + r"_v[0-9]+(?:\.[0-9]+)*\.zip$")
    for path in directory.glob(pack["base_name"] + "_v*.zip"):
        if path.is_file() and path.name != keep and pattern.match(path.name):
            path.unlink()
            print(f"removed old pack {path.name}")
    legacy = directory / f"{pack['base_name']}.zip"
    if legacy.is_file():
        legacy.unlink()
        print(f"removed legacy unversioned pack {legacy.name}")


def refresh_sha256sums(directory: Path) -> None:
    """Rewrites ``SHA256SUMS.txt`` for every top-level pack in the install directory."""
    if not directory.is_dir():
        return
    lines = []
    for path in sorted(directory.glob("*.zip")):
        if path.is_file():
            digest = hashlib.sha256(path.read_bytes()).hexdigest()
            lines.append(f"{digest}  {path.name}")
    target = directory / "SHA256SUMS.txt"
    target.write_text("\n".join(lines) + ("\n" if lines else ""), encoding="utf-8")
    print(f"refreshed {target} ({len(lines)} packs)")


def sound_section(prefix: str, rev: bool) -> dict:
    bands = []
    for name, centre, width, pitch_min, pitch_max, volume in (
            ("idle", 0.16, 0.30, 0.94, 1.02, 0.50),
            ("low", 0.42, 0.30, 0.98, 1.06, 0.54),
            ("mid", 0.70, 0.28, 1.02, 1.12, 0.58),
            ("high", 0.92, 0.24, 1.06, 1.16, 0.62)):
        bands.append({
            "center": centre,
            "width": width,
            "exterior": f"{prefix}_{name}",
            "pitch_min": pitch_min,
            "pitch_max": pitch_max,
            "volume": volume,
        })
    profile = {
        "start_key": f"{prefix}_start",
        "bands": bands,
        "max_distance": 96.0,
        "interior_mix": 0.85,
        "exterior_mix": 1.0,
    }
    assets = [{"key": f"{prefix}_{name}", "file": f"sounds/{prefix}_{name}.ogg"}
              for name in ("start", "idle", "low", "mid", "high")]
    if rev:
        profile["rev"] = f"{prefix}_rev"
        profile["rev_volume"] = 0.95
        profile["rev_cooldown_ticks"] = 24
        assets.append({"key": f"{prefix}_rev", "file": f"sounds/{prefix}_rev.ogg"})
    return {
        "volume": 0.62,
        "pitch": 1.0,
        "loop_profile": profile,
        "assets": assets,
    }


def rotation_matrix(rotation):
    rx, ry, rz = (math.radians(float(v)) for v in (list(rotation) + [0, 0, 0])[:3])
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    mx = [[1, 0, 0], [0, cx, -sx], [0, sx, cx]]
    my = [[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]
    mz = [[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]
    return [[sum(mz[r][k] * sum(my[k][j] * mx[j][c] for j in range(3)) for k in range(3))
             for c in range(3)] for r in range(3)]


def bone_local(world, bone):
    """Converts a model-space lamp centre into the bone-local frame used by onBone."""
    origin = bone["world"]
    rotation = bone.get("rotation") or [0, 0, 0]
    matrix = rotation_matrix(rotation)
    dx = [world[i] - origin[i] for i in range(3)]
    # local = R^T * (world - origin)
    return [sum(matrix[r][c] * dx[r] for r in range(3)) for c in range(3)]


def lamp_entry(bone_name, lamp, variable, independent=False, cycle=None):
    components = []
    for world in lamp["world"]:
        local = bone_local(world, lamp["_bone"])
        components.append({
            "pos": [round(local[0], 4), round(local[1], 4), round(local[2], 4)],
            "axis": list(lamp["axis"]),
            "flareWidth": lamp["flare"],
            "flareHeight": lamp["flare"],
            "beamDiameter": lamp["beam"][0],
            "beamLength": lamp["beam"][1],
        })
    animations = [{"variable": variable, "animationType": "visibility"}]
    if cycle:
        # A second visibility gate multiplies the signal bit by the 50% duty cycle, so left and
        # right (and both hazard sides) share one phase and blink exactly together.
        animations.append({"variable": cycle, "animationType": "visibility"})
    return {
        "objectName": bone_name,
        "color": lamp["color"],
        "emissive": False,
        "independent": independent,
        "brightnessAnimations": animations,
        "blendableComponents": components,
    }


def build_lights(pack: dict, report: dict) -> list[dict]:
    bones = {str(row["name"]): row for row in report["bone_origins"]}
    spec = pack["lights"]
    default_bone = bones[spec["bone"]]
    lights = []
    for key, variable, independent, cycle in (
            ("headlight", "headlight", False, None),
            ("tail", "headlight", False, None),
            ("brake", "brake_light", True, None),
            ("reverse", "reverse_light", True, None),
            ("turn_left_rear", "turn_left_light", True, "8_8_0_cycle"),
            ("turn_right_rear", "turn_right_light", True, "8_8_0_cycle"),
            ("turn_left_front", "turn_left_light", True, "8_8_0_cycle"),
            ("turn_right_front", "turn_right_light", True, "8_8_0_cycle")):
        if key not in spec:
            continue
        lamp = dict(spec[key])
        bone_name = lamp.pop("file_bone", spec["bone"])
        lamp["_bone"] = bones[bone_name] if bone_name != spec["bone"] else default_bone
        lights.append(lamp_entry(bone_name, lamp, variable, independent, cycle))
    return lights


POLARIS_MIT = """MIT License

Copyright (c) 2026 Flechazo

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE."""

AUDIO_MARKER = chr(10) * 2 + "Engine audio (Polaris-Vehicle, MIT):"


def iter_bone_element_ids(node: dict, groups: dict, out: list[str]) -> None:
    """Collects the element UUIDs owned by one outliner node subtree."""
    for child in node.get("children", []) or []:
        if isinstance(child, str):
            out.append(child)
        elif isinstance(child, dict):
            uuid = child.get("uuid")
            group = groups.get(uuid)
            name = group.get("name") if group else child.get("name")
            if group is not None or child.get("name"):
                out.append(child.get("uuid", ""))
            iter_bone_element_ids(child, groups, out)


def lift_bone_elements(model: dict, bone_name: str, dy_blocks: float) -> None:
    """Raises every element of one bone so a low splitter keeps ground clearance.

    Element origins are model-space pivots (Blockbench keeps ``from``/``to`` absolute and mesh
    vertices relative to the element origin), so adding ``dy`` to the origin and to a cube's
    ``from``/``to`` moves the whole mesh without touching its vertices.
    """
    groups = {g["uuid"]: g for g in model.get("groups", []) if isinstance(g, dict)}
    elements = {e["uuid"]: e for e in model.get("elements", []) if isinstance(e, dict)}
    target = None

    def find(nodes: list) -> None:
        nonlocal target
        for node in nodes:
            if not isinstance(node, dict):
                continue
            uuid = node.get("uuid")
            group = groups.get(uuid)
            if group is not None and group.get("name") == bone_name:
                target = node
                return
            find(node.get("children", []) or [])

    find(model.get("outliner", []) or [])
    if target is None:
        raise SystemExit(f"splitter bone not found: {bone_name}")
    element_ids: list[str] = []
    iter_bone_element_ids(target, groups, element_ids)
    dy_px = dy_blocks * 16.0
    moved = 0
    for element_id in element_ids:
        element = elements.get(element_id)
        if element is None:
            continue
        origin = list(element.get("origin") or [0, 0, 0])
        origin[1] = float(origin[1]) + dy_px
        element["origin"] = origin
        if element.get("type") == "cube" and element.get("from") and element.get("to"):
            element["from"] = [float(element["from"][0]), float(element["from"][1]) + dy_px,
                               float(element["from"][2])]
            element["to"] = [float(element["to"][0]), float(element["to"][1]) + dy_px,
                             float(element["to"][2])]
        moved += 1
    if moved == 0:
        raise SystemExit(f"splitter bone has no elements: {bone_name}")
    print(f"lifted {moved} splitter elements of {bone_name} by {dy_blocks:+.3f} blocks")


def patch_credits(entries: dict[str, bytes], pack: dict) -> None:
    """Writes complete CC-BY-4.0 model attribution and MIT Polaris-Vehicle audio attribution."""
    attr = pack["attribution"]
    source = pack["audio_source"]
    credits_text = f"""Fly Me to the Mcoo ground vehicle pack: {attr['pack_display']}

Model & Textures (CC-BY-4.0):
Title: {attr['model_title']}
Author: {attr['author']} (Blockbench Workshop)
Source: {attr['source_url']}
Source file: {attr['source_file']}
License: Creative Commons Attribution 4.0 International (CC-BY-4.0)
License URL: https://creativecommons.org/licenses/by/4.0/
Modifications: {attr['changes']}

This vehicle pack is distributed independently as a ZIP under the server's
config/flymetothemcoo/packs/ directory and is never bundled inside the Fly Me to the Mcoo jar.
Model and texture copyrights remain with their original author ({attr['author']}).{AUDIO_MARKER}
Source recordings: {source}_low.ogg / {source}_mid.ogg / {source}_high.ogg
Polaris-Vehicle (https://github.com/Flechazo098/Polaris-Vehicle)
Copyright (c) 2026 Flechazo

The idle/low/mid/high loops, the start clip and (for Mustang packs) the rev clip are
resampled, pitch-shifted and crossfaded derivatives of those real engine recordings.
The MIT license below applies to this engine audio:

{POLARIS_MIT}
"""
    entries["CREDITS.txt"] = credits_text.encode("utf-8")


def read_zip(path: Path) -> dict[str, bytes]:
    with zipfile.ZipFile(path) as archive:
        return {name: archive.read(name) for name in archive.namelist() if not name.endswith("/")}


def write_zip(path: Path, entries: dict[str, bytes]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        for name, data in entries.items():
            archive.writestr(name, data)


def patch_definition(definition: dict, pack: dict, body_length: float) -> None:
    model = definition.setdefault("model", {})
    model["scale"] = pack["scale"]
    model["origin_offset"] = pack["origin_offset"]
    definition["hitbox"] = dict(pack["hitbox"])

    seat = definition["passengerPositions"][0][0]
    seat["x"] = pack["seat"]["x"]
    seat["y"] = pack["seat"]["y"]
    seat["z"] = pack["seat"]["z"]

    camera = definition.setdefault("camera", {})
    first_person = camera.setdefault("first_person", {})
    # seat_y already lifts the rider (and the first-person eye anchor) by the requested amount.
    first_person["y"] = 0.0
    first_person["eye_height"] = pack["eye_height"]
    third_person = camera.setdefault("third_person", {})
    third_person["distance"] = pack["third_person_distance"]
    third_person["y_offset"] = pack["third_person_y_offset"]

    ground = definition.setdefault("ground", {})
    ground.update(pack["ground"])
    # P6-11 batch 16: exact rendered body length from the prepared model's world bbox, scaled to
    # world units. Ground collision uses this for the oriented multi-box footprint so the nose and
    # bumpers can never sink into a wall before the proxy body reacts.
    ground["body_length"] = body_length

    # P6-9 batch 15: replace the opaque "vanilla_furnace_fuel" preset with the exact vanilla
    # items each car burns, matching the flying packs and giving the GUI a real item icon.
    fuel_system = definition.setdefault("fuel_system", {})
    fuel_system["accepted"] = [dict(entry) for entry in pack["fuel"]]

    definition["sound"] = sound_section(pack["prefix"], pack["rev"])
    if pack["thirds"]:
        display = definition.setdefault("display", {})
        display["name"] = f"{pack['thirds']['en']} / {pack['thirds']['zh']}"
        display["description"] = pack["thirds"]["zh_description"]
    attr = pack["attribution"]
    definition["author"] = f"{attr['author']} (adapted for Fly Me to the Mcoo)"
    definition["license"] = "CC-BY-4.0"


def patch_lang(entries: dict[str, bytes], pack: dict) -> None:
    if not pack["thirds"]:
        return
    for name, key in (("lang/zh_cn.json", "zh"), ("lang/en_us.json", "en")):
        data = json.loads(entries[name].decode("utf-8"))
        for field, value in list(data.items()):
            if field.endswith(".name"):
                data[field] = pack["thirds"][key]
            elif field.endswith(".description"):
                data[field] = pack["thirds"][f"{key}_description"]
        entries[name] = json.dumps(data, ensure_ascii=False, indent=2).encode("utf-8")


def patch_manifest(entries: dict[str, bytes], pack: dict) -> None:
    manifest = json.loads(entries["manifest.json"].decode("utf-8"))
    attr = pack["attribution"]
    manifest["version"] = pack["version"]
    if pack["thirds"]:
        manifest["name"] = f"{pack['thirds']['en']} / {pack['thirds']['zh']}"
        manifest["description"] = pack["thirds"]["zh_description"]
    manifest["author"] = f"{attr['author']} (adapted for Fly Me to the Mcoo)"
    manifest["license"] = "CC-BY-4.0"
    manifest["credits"] = (
        f"Model '{attr['model_title']}' by {attr['author']} ({attr['source_url']}, CC-BY-4.0); "
        "Engine audio derived from Polaris-Vehicle by Flechazo (MIT)."
    )
    entries["manifest.json"] = json.dumps(manifest, ensure_ascii=False, indent=2).encode("utf-8")


def patch_manifest_version(entries: dict[str, bytes], pack: dict) -> None:
    """Definition-only backfills still pin the manifest version to the archive name."""
    manifest = json.loads(entries["manifest.json"].decode("utf-8"))
    manifest["version"] = pack["version"]
    entries["manifest.json"] = json.dumps(manifest, ensure_ascii=False, indent=2).encode("utf-8")


def install_output(output: Path, pack: dict, install_dir: Path | None,
                   run_packs_dir: Path | None) -> None:
    """Copies the built archive to the optional install/run dirs and prunes stale versions."""
    if install_dir is not None:
        install_dir.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(output, install_dir / output_name(pack))
        cleanup_old_versions(install_dir, pack)
    if run_packs_dir is not None:
        run_packs_dir.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(output, run_packs_dir / output_name(pack))
        cleanup_old_versions(run_packs_dir, pack)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-dir", type=Path, required=True)
    parser.add_argument("--work-dir", type=Path, required=True)
    parser.add_argument("--audio-dir", type=Path, required=True)
    parser.add_argument("--out-dir", type=Path, required=True)
    parser.add_argument("--install-dir", type=Path, default=None)
    parser.add_argument("--run-packs-dir", type=Path, default=None)
    parser.add_argument(
        "--definition-only",
        action="store_true",
        help="keep the existing model/textures/sounds/lights exactly as shipped and only rewrite "
             "vehicle.jsonc plus the manifest version (used for idempotent schema/config backfills)",
    )
    args = parser.parse_args(argv)

    installed_dirs: set[Path] = set()
    for pack in PACKS:
        source = resolve_source_pack(args.source_dir, pack)
        archive_name = output_name(pack)
        entries = read_zip(source)
        if args.definition_only:
            definition = json.loads(entries["vehicle.jsonc"].decode("utf-8"))
            body_length = float(definition.get("ground", {}).get("body_length", 0.0) or 0.0)
            if body_length <= 0.0:
                raise SystemExit(f"missing ground.body_length in {source}")
            patch_definition(definition, pack, body_length)
            entries["vehicle.jsonc"] = json.dumps(definition, ensure_ascii=False,
                                                  indent=2).encode("utf-8")
            patch_manifest_version(entries, pack)
            output = args.out_dir / archive_name
            write_zip(output, entries)
            print(f"patched {archive_name} definition-only ({output.stat().st_size} bytes)")
            install_output(output, pack, args.install_dir, args.run_packs_dir)
            if args.install_dir is not None:
                installed_dirs.add(args.install_dir)
            continue
        model_dir = args.work_dir / pack["model_dir"]
        report = json.loads((model_dir / "report.json").read_text(encoding="utf-8"))
        bones_by_name = {str(row["name"]): row for row in report["bone_origins"]}
        front_name = report["bind_ground_vars"]["front_wheels"][0]
        rear_name = report["bind_ground_vars"]["rear_wheels"][0]
        front_z = float(bones_by_name[front_name]["world"][2])
        rear_z = float(bones_by_name[rear_name]["world"][2])
        if front_z <= rear_z:
            raise SystemExit(
                f"model {pack['model']} faces -Z (front {front_name} z={front_z} <= rear {rear_name} z={rear_z}); "
                "re-run prepare_ground_bbmodel.py with --rotate-y-180"
            )
        model_name = next(name for name in entries if name.startswith("models/"))
        model = json.loads((model_dir / pack["model"]).read_text(encoding="utf-8"))
        if pack.get("splitter"):
            lift_bone_elements(model, pack["splitter"]["bone"], pack["splitter"]["lift"])
        entries[model_name] = json.dumps(
            model, ensure_ascii=False, separators=(",", ":")).encode("utf-8")

        for name in list(entries):
            if name.startswith("textures/"):
                del entries[name]
        for texture in (model_dir / "textures").glob("*.png"):
            entries[f"textures/{texture.name}"] = texture.read_bytes()

        for name in list(entries):
            if name.startswith("sounds/") or name.startswith("lights/"):
                del entries[name]
        required = ("start", "idle", "low", "mid", "high") + (("rev",) if pack["rev"] else ())
        for sound in required:
            ogg = args.audio_dir / "sounds" / f"{pack['prefix']}_{sound}.ogg"
            if not ogg.is_file():
                raise SystemExit(f"missing audio: {ogg}")
            entries[f"sounds/{ogg.name}"] = ogg.read_bytes()
        lights = build_lights(pack, report)
        entries[pack["lights"]["file"]] = json.dumps(lights, ensure_ascii=False,
                                                      indent=2).encode("utf-8")

        body_length = round(float(report["world_bbox"]["size"][2]) * pack["scale"], 2)
        print(f"{archive_name}: body_length={body_length}")
        definition = json.loads(entries["vehicle.jsonc"].decode("utf-8"))
        patch_definition(definition, pack, body_length)
        entries["vehicle.jsonc"] = json.dumps(definition, ensure_ascii=False,
                                                indent=2).encode("utf-8")
        patch_lang(entries, pack)
        patch_manifest(entries, pack)
        patch_credits(entries, pack)

        output = args.out_dir / archive_name
        write_zip(output, entries)
        print(f"built {archive_name} ({output.stat().st_size} bytes, {len(entries)} entries)")
        install_output(output, pack, args.install_dir, args.run_packs_dir)
        if args.install_dir is not None:
            installed_dirs.add(args.install_dir)
    for directory in installed_dirs:
        refresh_sha256sums(directory)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())