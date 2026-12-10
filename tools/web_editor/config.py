# -*- coding: utf-8 -*-
"""
Configuration and constants for the WarGame Level Editor.
Automatically syncs gameplay parameters from app/src/main/java/cdev/wargame/core/GameConfig.kt.
"""

import math
import re
from pathlib import Path
from typing import Dict, Tuple

LOGICAL_WIDTH = 350.0
LOGICAL_HALF_WIDTH = 175.0
LOGICAL_HEIGHT = 600.0
LOGICAL_HALF_HEIGHT = 300.0
GRID_DIVISIONS_X = 7
GRID_STEP = LOGICAL_WIDTH / GRID_DIVISIONS_X  # 350 / 7 = 50.0

BASE_AVOIDANCE_RADIUS = 35.0
OBSTACLE_AVOIDANCE_RADIUS = 30.0
ATTRACTOR_INFLUENCE_RADIUS = 45.0
OBSTACLE_RING_SPACING = 5.5
OBSTACLE_RING_STROKE_WIDTH = 2.0
REGION_ENEMY_SPEED_MULTIPLIER = 0.5
DEFAULT_LEVEL_WEIGHT = 100
DEFAULT_STAR_TIME_2_SEC = 60.0
DEFAULT_STAR_TIME_3_SEC = 35.0
DEFAULT_SHIELD_MOVES_1 = 28
DEFAULT_SHIELD_MOVES_2 = 18
DEFAULT_SHIELD_MOVES_3 = 10
DESTRUCTIBLE_BLOCK_SIZE = 6.0
DESTRUCTIBLE_BLOCK_GAP = 2.0
DESTRUCTIBLE_BLOCK_DEFAULT_HP = 1
DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_X = "block"
DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_Y = "block"
DESTRUCTIBLE_BLOCK_DEFAULT_ORIGIN_MODE = "physical"
DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_AXIS = "none"
DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_PARITY = "odd"

BASE_RADII: Dict[str, float] = {
    "small": 14.0,
    "medium": 18.0,
    "large": 23.0,
}

BASE_MAX_UNITS: Dict[str, int] = {
    "small": 25,
    "medium": 50,
    "large": 100,
}

FACTIONS: Dict[int, Tuple[str, str, str, str]] = {
    # ownerId: (Label, primaryHex, glowHex, darkHex)
    0: ("0 - Neutral ( Sivá | Krúžok )", "#64748B", "#94A3B8", "#334155"),
    1: ("1 - Player ( Cyan | Štvorec )", "#00D2FF", "#38BDF8", "#0284C7"),
    2: ("2 - Enemy Red ( Trojuholník )", "#FF3366", "#FB7185", "#E11D48"),
    3: ("3 - Enemy Green ( Šípka )", "#10B981", "#34D399", "#059669"),
    4: ("4 - Enemy Orange ( Kosoštvorec )", "#F59E0B", "#FBBF24", "#D97706"),
    5: ("5 - Enemy Purple ( Krížik )", "#A855F7", "#C084FC", "#7E22CE"),
    6: ("6 - Enemy Yellow ( Obdĺžnik )", "#EAB308", "#FDE047", "#CA8A04"),
}


def sync_constants_from_game_config() -> None:
    """Reads base properties, avoidance radii, region speed multiplier, default level weight, and destructible block metrics from GameConfig.kt."""
    global BASE_AVOIDANCE_RADIUS, OBSTACLE_AVOIDANCE_RADIUS, ATTRACTOR_INFLUENCE_RADIUS
    global OBSTACLE_RING_SPACING, OBSTACLE_RING_STROKE_WIDTH
    global REGION_ENEMY_SPEED_MULTIPLIER, DEFAULT_LEVEL_WEIGHT
    global DEFAULT_STAR_TIME_2_SEC, DEFAULT_STAR_TIME_3_SEC, DEFAULT_SHIELD_MOVES_1, DEFAULT_SHIELD_MOVES_2, DEFAULT_SHIELD_MOVES_3
    global DESTRUCTIBLE_BLOCK_SIZE, DESTRUCTIBLE_BLOCK_GAP, DESTRUCTIBLE_BLOCK_DEFAULT_HP
    global DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_X, DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_Y, DESTRUCTIBLE_BLOCK_DEFAULT_ORIGIN_MODE
    global DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_AXIS, DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_PARITY
    tools_dir = Path(__file__).resolve().parent.parent
    cfg_path = tools_dir.parent / "app" / "src" / "main" / "java" / "cdev" / "wargame" / "core" / "GameConfig.kt"
    if not cfg_path.exists():
        return
    try:
        text = cfg_path.read_text(encoding="utf-8")
        m_base = re.search(r"BASE_AVOIDANCE_RADIUS\s*=\s*([0-9.]+)f?", text)
        if m_base:
            BASE_AVOIDANCE_RADIUS = float(m_base.group(1))
        m_obs = re.search(r"OBSTACLE_AVOIDANCE_RADIUS\s*=\s*([0-9.]+)f?", text)
        if m_obs:
            OBSTACLE_AVOIDANCE_RADIUS = float(m_obs.group(1))
        m_att = re.search(r"ATTRACTOR_INFLUENCE_RADIUS\s*=\s*([0-9.]+)f?", text)
        if m_att:
            ATTRACTOR_INFLUENCE_RADIUS = float(m_att.group(1))
        m_ors = re.search(r"OBSTACLE_RING_SPACING\s*=\s*([0-9.]+)f?", text)
        if m_ors:
            OBSTACLE_RING_SPACING = float(m_ors.group(1))
        m_orw = re.search(r"OBSTACLE_RING_STROKE_WIDTH\s*=\s*([0-9.]+)f?", text)
        if m_orw:
            OBSTACLE_RING_STROKE_WIDTH = float(m_orw.group(1))
        m_reg = re.search(r"REGION_ENEMY_SPEED_MULTIPLIER\s*=\s*([0-9.]+)f?", text)
        if m_reg:
            REGION_ENEMY_SPEED_MULTIPLIER = float(m_reg.group(1))
        m_w = re.search(r"DEFAULT_LEVEL_WEIGHT\s*=\s*(\d+)", text)
        if m_w:
            DEFAULT_LEVEL_WEIGHT = int(m_w.group(1))
        m_bs = re.search(r"DESTRUCTIBLE_BLOCK_SIZE\s*=\s*([0-9.]+)f?", text)
        if m_bs:
            DESTRUCTIBLE_BLOCK_SIZE = float(m_bs.group(1))
        m_bg = re.search(r"DESTRUCTIBLE_BLOCK_GAP\s*=\s*([0-9.]+)f?", text)
        if m_bg:
            DESTRUCTIBLE_BLOCK_GAP = float(m_bg.group(1))
        m_bhp = re.search(r"DESTRUCTIBLE_BLOCK_DEFAULT_HP\s*=\s*(\d+)", text)
        if m_bhp:
            DESTRUCTIBLE_BLOCK_DEFAULT_HP = int(m_bhp.group(1))
        m_ax = re.search(r'DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_X\s*=\s*"([^"]+)"', text)
        if m_ax:
            DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_X = m_ax.group(1)
        m_ay = re.search(r'DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_Y\s*=\s*"([^"]+)"', text)
        if m_ay:
            DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_Y = m_ay.group(1)
        m_om = re.search(r'DESTRUCTIBLE_BLOCK_DEFAULT_ORIGIN_MODE\s*=\s*"([^"]+)"', text)
        if m_om:
            DESTRUCTIBLE_BLOCK_DEFAULT_ORIGIN_MODE = m_om.group(1)
        m_sa = re.search(r'DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_AXIS\s*=\s*"([^"]+)"', text)
        if m_sa:
            DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_AXIS = m_sa.group(1)
        m_sp = re.search(r'DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_PARITY\s*=\s*"([^"]+)"', text)
        if m_sp:
            DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_PARITY = m_sp.group(1)

        m_st2 = re.search(r"DEFAULT_STAR_TIME_2_SEC\s*=\s*([0-9.]+)f?", text)
        if m_st2:
            DEFAULT_STAR_TIME_2_SEC = float(m_st2.group(1))
        m_st3 = re.search(r"DEFAULT_STAR_TIME_3_SEC\s*=\s*([0-9.]+)f?", text)
        if m_st3:
            DEFAULT_STAR_TIME_3_SEC = float(m_st3.group(1))
        m_sm1 = re.search(r"DEFAULT_SHIELD_MOVES_1\s*=\s*(\d+)", text)
        if m_sm1:
            DEFAULT_SHIELD_MOVES_1 = int(m_sm1.group(1))
        m_sm2 = re.search(r"DEFAULT_SHIELD_MOVES_2\s*=\s*(\d+)", text)
        if m_sm2:
            DEFAULT_SHIELD_MOVES_2 = int(m_sm2.group(1))
        m_sm3 = re.search(r"DEFAULT_SHIELD_MOVES_3\s*=\s*(\d+)", text)
        if m_sm3:
            DEFAULT_SHIELD_MOVES_3 = int(m_sm3.group(1))

        for btype, key_prefix in [("small", "BASE_SMALL"), ("medium", "BASE_MEDIUM"), ("large", "BASE_LARGE")]:
            m_rad = re.search(rf"{key_prefix}_RADIUS\s*=\s*([0-9.]+)f?", text)
            if m_rad:
                BASE_RADII[btype] = float(m_rad.group(1))
            m_max = re.search(rf"{key_prefix}_MAX_UNITS\s*=\s*(\d+)", text)
            if m_max:
                BASE_MAX_UNITS[btype] = int(m_max.group(1))
    except Exception:
        pass


sync_constants_from_game_config()


def find_levels_dir() -> Path:
    """Finds app/src/main/assets/levels relative to tools/ or current working dir."""
    tools_dir = Path(__file__).resolve().parent.parent
    candidates = [
        tools_dir.parent / "app" / "src" / "main" / "assets" / "levels",
        Path.cwd() / "app" / "src" / "main" / "assets" / "levels",
    ]
    for c in candidates:
        if c.exists():
            return c
    target = candidates[0]
    target.mkdir(parents=True, exist_ok=True)
    return target


def point_to_segment_dist(px: float, py: float, x1: float, y1: float, x2: float, y2: float) -> float:
    dx = x2 - x1
    dy = y2 - y1
    if dx == 0.0 and dy == 0.0:
        return math.hypot(px - x1, py - y1)
    t = ((px - x1) * dx + (py - y1) * dy) / (dx * dx + dy * dy)
    t = max(0.0, min(1.0, t))
    proj_x = x1 + t * dx
    proj_y = y1 + t * dy
    return math.hypot(px - proj_x, py - proj_y)

