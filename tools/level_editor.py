#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
WarGame Tactical Level Editor (PyQt6)
-------------------------------------
Standalone development tool for creating and editing JSON levels in:
  app/src/main/assets/levels/level*.json

Coordinate System:
  Logical Width:  350  -> X in [-175, +175]
  Logical Height: 600  -> Y in [-300, +300]
  Center Origin:  (0, 0)
  Grid:           Starts from center (0, 0), 1 division = 1/7 width = 50.0
"""

import copy
import json
import math
import re
import sys
from pathlib import Path
from typing import Dict, List, Optional, Tuple

from PyQt6.QtCore import QPointF, QRectF, Qt, pyqtSignal
from PyQt6.QtGui import (
    QAction,
    QBrush,
    QColor,
    QFont,
    QKeySequence,
    QPainter,
    QPen,
    QPolygonF,
    QRadialGradient,
)
from PyQt6.QtWidgets import (
    QApplication,
    QCheckBox,
    QComboBox,
    QDoubleSpinBox,
    QFormLayout,
    QGroupBox,
    QHBoxLayout,
    QInputDialog,
    QLabel,
    QLineEdit,
    QListWidget,
    QListWidgetItem,
    QMainWindow,
    QMessageBox,
    QPushButton,
    QSpinBox,
    QSplitter,
    QStatusBar,
    QToolBar,
    QVBoxLayout,
    QWidget,
)

# ---------------------------------------------------------------------------
# Constants matching GameConfig.kt & Base.kt (auto-synced from GameConfig.kt)
# ---------------------------------------------------------------------------
LOGICAL_WIDTH = 350.0
LOGICAL_HALF_WIDTH = 175.0
LOGICAL_HEIGHT = 600.0
LOGICAL_HALF_HEIGHT = 300.0
GRID_DIVISIONS_X = 7
GRID_STEP = LOGICAL_WIDTH / GRID_DIVISIONS_X  # 350 / 7 = 50.0

BASE_AVOIDANCE_RADIUS = 35.0
OBSTACLE_AVOIDANCE_RADIUS = 30.0
REGION_ENEMY_SPEED_MULTIPLIER = 0.5
DEFAULT_LEVEL_WEIGHT = 100


def _sync_constants_from_game_config() -> None:
    """Reads avoidance radii, region speed multiplier, and default level weight from GameConfig.kt."""
    global BASE_AVOIDANCE_RADIUS, OBSTACLE_AVOIDANCE_RADIUS, REGION_ENEMY_SPEED_MULTIPLIER, DEFAULT_LEVEL_WEIGHT
    script_dir = Path(__file__).resolve().parent
    cfg_path = script_dir.parent / "app" / "src" / "main" / "java" / "cdev" / "wargame" / "core" / "GameConfig.kt"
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
        m_reg = re.search(r"REGION_ENEMY_SPEED_MULTIPLIER\s*=\s*([0-9.]+)f?", text)
        if m_reg:
            REGION_ENEMY_SPEED_MULTIPLIER = float(m_reg.group(1))
        m_w = re.search(r"DEFAULT_LEVEL_WEIGHT\s*=\s*(\d+)", text)
        if m_w:
            DEFAULT_LEVEL_WEIGHT = int(m_w.group(1))
    except Exception:
        pass


_sync_constants_from_game_config()

BASE_RADII = {
    "small": 14.0,
    "medium": 18.0,
    "large": 23.0,
}

BASE_MAX_UNITS = {
    "small": 25,
    "medium": 50,
    "large": 100,
}

FACTIONS: Dict[int, Tuple[str, str, str, str]] = {
    # ownerId: (Label, primaryHex, glowHex, darkHex)
    0: ("0 - Neutral ( Sivá )", "#64748B", "#94A3B8", "#334155"),
    1: ("1 - Player ( Cyan )", "#00D2FF", "#38BDF8", "#0284C7"),
    2: ("2 - Enemy Red", "#FF3366", "#FB7185", "#E11D48"),
    3: ("3 - Enemy Green", "#10B981", "#34D399", "#059669"),
    4: ("4 - Enemy Orange", "#F59E0B", "#FBBF24", "#D97706"),
    5: ("5 - Enemy Purple", "#A855F7", "#C084FC", "#7E22CE"),
    6: ("6 - Enemy Yellow", "#EAB308", "#FDE047", "#CA8A04"),
}


def find_levels_dir() -> Path:
    """Finds app/src/main/assets/levels relative to this script or working dir."""
    script_dir = Path(__file__).resolve().parent
    candidates = [
        script_dir.parent / "app" / "src" / "main" / "assets" / "levels",
        Path.cwd() / "app" / "src" / "main" / "assets" / "levels",
    ]
    for c in candidates:
        if c.exists():
            return c
    target = candidates[0]
    target.mkdir(parents=True, exist_ok=True)
    return target


def _point_to_segment_dist(px: float, py: float, x1: float, y1: float, x2: float, y2: float) -> float:
    dx = x2 - x1
    dy = y2 - y1
    if dx == 0.0 and dy == 0.0:
        return math.hypot(px - x1, py - y1)
    t = ((px - x1) * dx + (py - y1) * dy) / (dx * dx + dy * dy)
    t = max(0.0, min(1.0, t))
    proj_x = x1 + t * dx
    proj_y = y1 + t * dy
    return math.hypot(px - proj_x, py - proj_y)


# ---------------------------------------------------------------------------
# Interactive Battlefield Canvas Widget
# ---------------------------------------------------------------------------
class BattlefieldCanvas(QWidget):
    selectionChanged = pyqtSignal()
    dataModified = pyqtSignal()
    cursorMoved = pyqtSignal(float, float)

    def __init__(self, parent: Optional[QWidget] = None) -> None:
        super().__init__(parent)
        self.setMinimumSize(420, 700)
        self.setMouseTracking(True)
        self.setFocusPolicy(Qt.FocusPolicy.StrongFocus)

        self.level_data: dict = {"name": "New Level", "bases": [], "obstacles": []}
        self.selected_kind: Optional[str] = None  # "base" or "obstacle"
        self.selected_index: int = -1
        self.selected_region_vertex: int = -1

        self.dragging: bool = False
        self.dragging_region_vertex: bool = False
        self.drag_offset_x: float = 0.0
        self.drag_offset_y: float = 0.0
        self.drag_snapshot_saved: bool = False

        self.region_edit_mode: bool = False
        self.move_region_with_base: bool = True

        self.snap_to_grid: bool = True
        self.snap_step: float = 5.0
        self.show_avoidance: bool = False
        self.show_hud_zone: bool = True
        self.show_coords_on_nodes: bool = True

        self.hover_logical_x: float = 0.0
        self.hover_logical_y: float = 0.0

    # --- Coordinate conversions ---
    def _compute_transform(self) -> Tuple[float, float, float]:
        margin = 28.0
        avail_w = max(10.0, self.width() - margin * 2)
        avail_h = max(10.0, self.height() - margin * 2)
        scale = min(avail_w / LOGICAL_WIDTH, avail_h / LOGICAL_HEIGHT)
        cx = self.width() / 2.0
        cy = self.height() / 2.0
        return scale, cx, cy

    def to_screen(self, lx: float, ly: float) -> QPointF:
        scale, cx, cy = self._compute_transform()
        return QPointF(cx + lx * scale, cy + ly * scale)

    def to_logical(self, sx: float, sy: float) -> Tuple[float, float]:
        scale, cx, cy = self._compute_transform()
        return (sx - cx) / scale, (sy - cy) / scale

    def snap_value(self, val: float) -> float:
        if not self.snap_to_grid or self.snap_step <= 0:
            return round(val, 1)
        return round(round(val / self.snap_step) * self.snap_step, 1)

    # --- Selection helpers ---
    def get_selected_item(self) -> Optional[dict]:
        if self.selected_kind == "base":
            bases = self.level_data.get("bases", [])
            if 0 <= self.selected_index < len(bases):
                return bases[self.selected_index]
        elif self.selected_kind == "obstacle":
            obs = self.level_data.get("obstacles", [])
            if 0 <= self.selected_index < len(obs):
                return obs[self.selected_index]
        return None

    def clear_selection(self) -> None:
        self.selected_kind = None
        self.selected_index = -1
        self.selected_region_vertex = -1
        self.selectionChanged.emit()
        self.update()

    # --- Hit testing ---
    def hit_test_region_vertex(self, lx: float, ly: float) -> int:
        """Checks if (lx, ly) hits a region vertex handle of the currently selected base."""
        if self.selected_kind != "base":
            return -1
        base = self.get_selected_item()
        if base is None:
            return -1
        reg = base.get("region", [])
        for idx, pt in enumerate(reg):
            vx = float(pt.get("x", 0.0))
            vy = float(pt.get("y", 0.0))
            if math.hypot(lx - vx, ly - vy) <= 8.0:
                return idx
        return -1

    def hit_test(self, lx: float, ly: float) -> Tuple[Optional[str], int]:
        bases = self.level_data.get("bases", [])
        for i in range(len(bases) - 1, -1, -1):
            b = bases[i]
            r = BASE_RADII.get(str(b.get("type", "medium")).lower(), 18.0)
            if math.hypot(lx - float(b["x"]), ly - float(b["y"])) <= r + 3.0:
                return "base", i

        obs = self.level_data.get("obstacles", [])
        for i in range(len(obs) - 1, -1, -1):
            o = obs[i]
            r = float(o.get("radius", 13.0))
            if math.hypot(lx - float(o["x"]), ly - float(o["y"])) <= r + 3.0:
                return "obstacle", i

        return None, -1

    # --- Region manipulation helpers ---
    def generate_ngon_region(self, n_sides: int = 6, radius: float = 60.0) -> None:
        if self.selected_kind != "base":
            return
        base = self.get_selected_item()
        if base is None:
            return
        self.parent_window_push_undo()
        bx = float(base.get("x", 0.0))
        by = float(base.get("y", 0.0))
        pts = []
        for i in range(n_sides):
            ang = (2.0 * math.pi * i) / n_sides - math.pi / 2.0
            vx = max(-LOGICAL_HALF_WIDTH, min(LOGICAL_HALF_WIDTH, self.snap_value(bx + math.cos(ang) * radius)))
            vy = max(-LOGICAL_HALF_HEIGHT, min(LOGICAL_HALF_HEIGHT, self.snap_value(by + math.sin(ang) * radius)))
            pts.append({"x": vx, "y": vy})
        base["region"] = pts
        self.selected_region_vertex = -1
        self.dataModified.emit()
        self.update()

    def clear_selected_base_region(self) -> None:
        if self.selected_kind != "base":
            return
        base = self.get_selected_item()
        if base is None:
            return
        if "region" in base and base["region"]:
            self.parent_window_push_undo()
            base.pop("region", None)
            self.selected_region_vertex = -1
            self.dataModified.emit()
            self.update()

    def insert_region_vertex_at(self, lx: float, ly: float) -> None:
        if self.selected_kind != "base":
            return
        base = self.get_selected_item()
        if base is None:
            return
        self.parent_window_push_undo()
        sx = max(-LOGICAL_HALF_WIDTH, min(LOGICAL_HALF_WIDTH, self.snap_value(lx)))
        sy = max(-LOGICAL_HALF_HEIGHT, min(LOGICAL_HALF_HEIGHT, self.snap_value(ly)))
        reg: List[dict] = base.setdefault("region", [])
        if len(reg) < 3:
            reg.append({"x": sx, "y": sy})
            self.selected_region_vertex = len(reg) - 1
        else:
            # Find closest edge to insert into
            best_idx = len(reg)
            best_dist = float("inf")
            for i in range(len(reg)):
                p1 = reg[i]
                p2 = reg[(i + 1) % len(reg)]
                d = _point_to_segment_dist(
                    sx, sy, float(p1["x"]), float(p1["y"]), float(p2["x"]), float(p2["y"])
                )
                if d < best_dist:
                    best_dist = d
                    best_idx = i + 1
            reg.insert(best_idx, {"x": sx, "y": sy})
            self.selected_region_vertex = best_idx
        self.dataModified.emit()
        self.update()

    # --- Mouse & Keyboard Events ---
    def mousePressEvent(self, event) -> None:
        lx, ly = self.to_logical(event.position().x(), event.position().y())

        if event.button() == Qt.MouseButton.LeftButton:
            # 1. Check if user clicked on a region vertex handle of the currently selected base
            v_idx = self.hit_test_region_vertex(lx, ly)
            if v_idx >= 0:
                self.selected_region_vertex = v_idx
                self.dragging_region_vertex = True
                self.drag_snapshot_saved = False
                self.update()
                return

            # 2. If in region_edit_mode and a base is selected, clicking empty space inserts a region vertex
            if self.region_edit_mode and self.selected_kind == "base":
                kind, idx = self.hit_test(lx, ly)
                if not (kind == "base" and idx == self.selected_index):
                    self.insert_region_vertex_at(lx, ly)
                    return

            # 3. Standard base / obstacle selection & dragging
            kind, idx = self.hit_test(lx, ly)
            self.selected_kind = kind
            self.selected_index = idx
            self.selected_region_vertex = -1
            self.selectionChanged.emit()

            item = self.get_selected_item()
            if item is not None:
                self.dragging = True
                self.drag_snapshot_saved = False
                self.drag_offset_x = float(item["x"]) - lx
                self.drag_offset_y = float(item["y"]) - ly
            self.update()

        elif event.button() == Qt.MouseButton.RightButton:
            # Right-clicking a region vertex deletes that vertex
            v_idx = self.hit_test_region_vertex(lx, ly)
            if v_idx >= 0 and self.selected_kind == "base":
                base = self.get_selected_item()
                if base is not None and "region" in base:
                    self.parent_window_push_undo()
                    base["region"].pop(v_idx)
                    if not base["region"]:
                        base.pop("region", None)
                    self.selected_region_vertex = -1
                    self.dataModified.emit()
                    self.update()
                return

            kind, idx = self.hit_test(lx, ly)
            if kind is None:
                sx = max(-LOGICAL_HALF_WIDTH, min(LOGICAL_HALF_WIDTH, self.snap_value(lx)))
                sy = max(-LOGICAL_HALF_HEIGHT, min(LOGICAL_HALF_HEIGHT, self.snap_value(ly)))
                if self.region_edit_mode and self.selected_kind == "base":
                    self.insert_region_vertex_at(sx, sy)
                else:
                    self.add_base_at(sx, sy)

    def mouseMoveEvent(self, event) -> None:
        lx, ly = self.to_logical(event.position().x(), event.position().y())
        self.hover_logical_x = lx
        self.hover_logical_y = ly
        self.cursorMoved.emit(lx, ly)

        if self.dragging_region_vertex and self.selected_kind == "base":
            base = self.get_selected_item()
            if base is not None:
                reg = base.get("region", [])
                if 0 <= self.selected_region_vertex < len(reg):
                    if not self.drag_snapshot_saved:
                        self.parent_window_push_undo()
                        self.drag_snapshot_saved = True
                    nx = max(-LOGICAL_HALF_WIDTH, min(LOGICAL_HALF_WIDTH, self.snap_value(lx)))
                    ny = max(-LOGICAL_HALF_HEIGHT, min(LOGICAL_HALF_HEIGHT, self.snap_value(ly)))
                    reg[self.selected_region_vertex]["x"] = nx
                    reg[self.selected_region_vertex]["y"] = ny
                    self.dataModified.emit()
                    self.update()
            return

        if self.dragging:
            item = self.get_selected_item()
            if item is not None:
                if not self.drag_snapshot_saved:
                    self.parent_window_push_undo()
                    self.drag_snapshot_saved = True
                old_x = float(item["x"])
                old_y = float(item["y"])
                nx = self.snap_value(lx + self.drag_offset_x)
                ny = self.snap_value(ly + self.drag_offset_y)
                nx = max(-LOGICAL_HALF_WIDTH, min(LOGICAL_HALF_WIDTH, nx))
                ny = max(-LOGICAL_HALF_HEIGHT, min(LOGICAL_HALF_HEIGHT, ny))
                dx = nx - old_x
                dy = ny - old_y
                item["x"] = nx
                item["y"] = ny

                if self.selected_kind == "base" and self.move_region_with_base and "region" in item:
                    for pt in item["region"]:
                        pt["x"] = round(float(pt["x"]) + dx, 1)
                        pt["y"] = round(float(pt["y"]) + dy, 1)

                self.dataModified.emit()
                self.update()

    def mouseReleaseEvent(self, event) -> None:
        if event.button() == Qt.MouseButton.LeftButton:
            self.dragging = False
            self.dragging_region_vertex = False
            self.drag_snapshot_saved = False

    def keyPressEvent(self, event) -> None:
        if event.key() in (Qt.Key.Key_Delete, Qt.Key.Key_Backspace):
            if self.selected_kind == "base" and self.selected_region_vertex >= 0:
                base = self.get_selected_item()
                if base and "region" in base and 0 <= self.selected_region_vertex < len(base["region"]):
                    self.parent_window_push_undo()
                    base["region"].pop(self.selected_region_vertex)
                    if not base["region"]:
                        base.pop("region", None)
                    self.selected_region_vertex = -1
                    self.dataModified.emit()
                    self.update()
                    return
            self.delete_selected()
        elif event.key() == Qt.Key.Key_B:
            sx = max(-LOGICAL_HALF_WIDTH, min(LOGICAL_HALF_WIDTH, self.snap_value(self.hover_logical_x)))
            sy = max(-LOGICAL_HALF_HEIGHT, min(LOGICAL_HALF_HEIGHT, self.snap_value(self.hover_logical_y)))
            self.add_base_at(sx, sy)
        elif event.key() == Qt.Key.Key_O:
            sx = max(-LOGICAL_HALF_WIDTH, min(LOGICAL_HALF_WIDTH, self.snap_value(self.hover_logical_x)))
            sy = max(-LOGICAL_HALF_HEIGHT, min(LOGICAL_HALF_HEIGHT, self.snap_value(self.hover_logical_y)))
            self.add_obstacle_at(sx, sy)
        else:
            super().keyPressEvent(event)

    def parent_window_push_undo(self) -> None:
        win = self.window()
        if hasattr(win, "push_undo"):
            win.push_undo()

    # --- Entity manipulation ---
    def _next_id(self, prefix: str, items: List[dict]) -> str:
        used = {str(it.get("id", "")) for it in items}
        idx = 1
        while f"{prefix}{idx}" in used:
            idx += 1
        return f"{prefix}{idx}"

    def add_base_at(self, x: float = 0.0, y: float = 0.0) -> None:
        self.parent_window_push_undo()
        bases = self.level_data.setdefault("bases", [])
        new_id = self._next_id("b", bases)
        bases.append(
            {
                "id": new_id,
                "x": float(x),
                "y": float(y),
                "ownerId": 0,
                "initialUnits": 10,
                "type": "medium",
            }
        )
        self.selected_kind = "base"
        self.selected_index = len(bases) - 1
        self.selected_region_vertex = -1
        self.selectionChanged.emit()
        self.dataModified.emit()
        self.update()

    def add_obstacle_at(self, x: float = 0.0, y: float = 0.0) -> None:
        self.parent_window_push_undo()
        obs = self.level_data.setdefault("obstacles", [])
        new_id = self._next_id("obs", obs)
        obs.append(
            {
                "id": new_id,
                "x": float(x),
                "y": float(y),
                "radius": 14.0,
                "type": "rock",
            }
        )
        self.selected_kind = "obstacle"
        self.selected_index = len(obs) - 1
        self.selected_region_vertex = -1
        self.selectionChanged.emit()
        self.dataModified.emit()
        self.update()

    def delete_selected(self) -> None:
        if self.selected_kind == "base":
            bases = self.level_data.get("bases", [])
            if 0 <= self.selected_index < len(bases):
                self.parent_window_push_undo()
                bases.pop(self.selected_index)
                self.clear_selection()
                self.dataModified.emit()
        elif self.selected_kind == "obstacle":
            obs = self.level_data.get("obstacles", [])
            if 0 <= self.selected_index < len(obs):
                self.parent_window_push_undo()
                obs.pop(self.selected_index)
                self.clear_selection()
                self.dataModified.emit()

    def mirror_selected(self, flip_x: bool, flip_y: bool) -> None:
        item = self.get_selected_item()
        if item is None:
            return
        self.parent_window_push_undo()
        mx = -float(item["x"]) if flip_x else float(item["x"])
        my = -float(item["y"]) if flip_y else float(item["y"])

        if self.selected_kind == "base":
            bases = self.level_data.setdefault("bases", [])
            cloned = copy.deepcopy(item)
            cloned["id"] = self._next_id("b", bases)
            cloned["x"] = mx
            cloned["y"] = my
            if "region" in cloned and isinstance(cloned["region"], list):
                for pt in cloned["region"]:
                    if flip_x:
                        pt["x"] = -float(pt.get("x", 0.0))
                    if flip_y:
                        pt["y"] = -float(pt.get("y", 0.0))
            bases.append(cloned)
            self.selected_index = len(bases) - 1
        elif self.selected_kind == "obstacle":
            obs = self.level_data.setdefault("obstacles", [])
            cloned = copy.deepcopy(item)
            cloned["id"] = self._next_id("obs", obs)
            cloned["x"] = mx
            cloned["y"] = my
            obs.append(cloned)
            self.selected_index = len(obs) - 1

        self.selectionChanged.emit()
        self.dataModified.emit()
        self.update()

    # --- Painting ---
    def paintEvent(self, event) -> None:
        painter = QPainter(self)
        painter.setRenderHint(QPainter.RenderHint.Antialiasing, True)

        # Outer workspace background
        painter.fillRect(self.rect(), QColor("#05070C"))

        scale, cx, cy = self._compute_transform()
        top_left = self.to_screen(-LOGICAL_HALF_WIDTH, -LOGICAL_HALF_HEIGHT)
        bot_right = self.to_screen(LOGICAL_HALF_WIDTH, LOGICAL_HALF_HEIGHT)
        field_rect = QRectF(top_left, bot_right)

        # 1. Battlefield Background (#090D16)
        painter.fillRect(field_rect, QColor("#090D16"))

        # 2. Top HUD Safe Zone indicator (y from -300 to -255)
        if self.show_hud_zone:
            hud_bot = self.to_screen(LOGICAL_HALF_WIDTH, -255.0)
            hud_rect = QRectF(top_left, hud_bot)
            painter.fillRect(hud_rect, QColor(255, 198, 41, 18))
            hud_pen = QPen(QColor(255, 198, 41, 70), 1.0, Qt.PenStyle.DashLine)
            painter.setPen(hud_pen)
            painter.drawLine(
                QPointF(field_rect.left(), hud_rect.bottom()),
                QPointF(field_rect.right(), hud_rect.bottom()),
            )
            painter.setFont(QFont("Segoe UI", 8, QFont.Weight.Bold))
            painter.setPen(QColor(255, 198, 41, 130))
            painter.drawText(
                hud_rect.adjusted(8, 4, -8, -4),
                Qt.AlignmentFlag.AlignLeft | Qt.AlignmentFlag.AlignTop,
                "TOP HUD ZONE (Y: -300 .. -255)",
            )

        # 3. Tactical Grid: starts at center (0, 0), 1 division = 1/7 of width (50 logical points)
        grid_pen = QPen(QColor(255, 255, 255, 18), 1.0)
        painter.setPen(grid_pen)
        step = GRID_STEP  # 350 / 7 = 50.0

        dx = step
        while dx <= LOGICAL_HALF_WIDTH + 0.01:
            painter.drawLine(
                self.to_screen(dx, -LOGICAL_HALF_HEIGHT),
                self.to_screen(dx, LOGICAL_HALF_HEIGHT),
            )
            painter.drawLine(
                self.to_screen(-dx, -LOGICAL_HALF_HEIGHT),
                self.to_screen(-dx, LOGICAL_HALF_HEIGHT),
            )
            dx += step

        dy = step
        while dy <= LOGICAL_HALF_HEIGHT + 0.01:
            painter.drawLine(
                self.to_screen(-LOGICAL_HALF_WIDTH, dy),
                self.to_screen(LOGICAL_HALF_WIDTH, dy),
            )
            painter.drawLine(
                self.to_screen(-LOGICAL_HALF_WIDTH, -dy),
                self.to_screen(LOGICAL_HALF_WIDTH, -dy),
            )
            dy += step

        # 4. Center Axes X=0, Y=0
        axis_pen = QPen(QColor(0, 210, 255, 70), 1.2, Qt.PenStyle.DashDotLine)
        painter.setPen(axis_pen)
        painter.drawLine(
            self.to_screen(-LOGICAL_HALF_WIDTH, 0),
            self.to_screen(LOGICAL_HALF_WIDTH, 0),
        )
        painter.drawLine(
            self.to_screen(0, -LOGICAL_HALF_HEIGHT),
            self.to_screen(0, LOGICAL_HALF_HEIGHT),
        )

        # 4.5 Draw Base Territory Regions (visual n-gon colored by base owner faction)
        bases = self.level_data.get("bases", [])
        for i, b in enumerate(bases):
            reg = b.get("region", [])
            if len(reg) >= 2:
                owner = int(b.get("ownerId", 0))
                _, primary_hex, _, _ = FACTIONS.get(owner, FACTIONS[0])
                is_sel = self.selected_kind == "base" and self.selected_index == i

                poly = QPolygonF()
                for pt in reg:
                    poly.append(self.to_screen(float(pt.get("x", 0.0)), float(pt.get("y", 0.0))))

                fill_col = QColor(primary_hex)
                fill_col.setAlpha(55 if is_sel else (20 if owner == 0 else 30))
                stroke_col = QColor(primary_hex)
                stroke_col.setAlpha(200 if is_sel else (60 if owner == 0 else 120))

                painter.setBrush(QBrush(fill_col) if len(reg) >= 3 else Qt.BrushStyle.NoBrush)
                painter.setPen(QPen(stroke_col, 2.2 if is_sel else 1.6))
                painter.drawPolygon(poly)

        # Battlefield Border (-175..+175, -300..+300)
        border_pen = QPen(QColor("#334155"), 1.8)
        painter.setBrush(Qt.BrushStyle.NoBrush)
        painter.setPen(border_pen)
        painter.drawRect(field_rect)

        # Edge coordinate labels
        painter.setFont(QFont("Consolas", 8))
        painter.setPen(QColor("#64748B"))
        painter.drawText(QPointF(field_rect.left() + 4, cy - 4), "-175")
        painter.drawText(QPointF(field_rect.right() - 28, cy - 4), "+175")
        painter.drawText(QPointF(cx + 4, field_rect.top() + 12), "Y = -300")
        painter.drawText(QPointF(cx + 4, field_rect.bottom() - 6), "Y = +300")

        # 5. Draw Obstacles
        obstacles = self.level_data.get("obstacles", [])
        for i, obs in enumerate(obstacles):
            ox = float(obs.get("x", 0.0))
            oy = float(obs.get("y", 0.0))
            orad = float(obs.get("radius", 13.0))
            sp = self.to_screen(ox, oy)
            srad = orad * scale
            is_sel = self.selected_kind == "obstacle" and self.selected_index == i

            if self.show_avoidance:
                av_rad = (orad + OBSTACLE_AVOIDANCE_RADIUS) * scale
                painter.setPen(QPen(QColor(244, 63, 94, 65), 1.1, Qt.PenStyle.DotLine))
                painter.setBrush(Qt.BrushStyle.NoBrush)
                painter.drawEllipse(sp, av_rad, av_rad)

            poly = QPolygonF()
            for k in range(8):
                ang = k * math.pi / 4.0
                mod = 0.88 if k % 2 == 0 else 1.0
                poly.append(
                    QPointF(
                        sp.x() + math.cos(ang) * srad * mod,
                        sp.y() + math.sin(ang) * srad * mod,
                    )
                )
            painter.setBrush(QBrush(QColor("#1E293B")))
            painter.setPen(
                QPen(
                    QColor("#FFC629") if is_sel else QColor("#475569"),
                    2.4 if is_sel else 1.8,
                )
            )
            painter.drawPolygon(poly)

            if self.show_coords_on_nodes:
                painter.setFont(QFont("Consolas", 8))
                painter.setPen(QColor("#94A3B8"))
                painter.drawText(
                    QPointF(sp.x() - 24, sp.y() + srad + 12),
                    f"{obs.get('id', '')} ({ox:.0f},{oy:.0f})",
                )

        # 6. Draw Bases
        for i, b in enumerate(bases):
            bx = float(b.get("x", 0.0))
            by = float(b.get("y", 0.0))
            btype = str(b.get("type", "medium")).lower()
            owner = int(b.get("ownerId", 0))
            units = int(b.get("initialUnits", 10))
            brad = BASE_RADII.get(btype, 18.0)

            sp = self.to_screen(bx, by)
            srad = brad * scale
            is_sel = self.selected_kind == "base" and self.selected_index == i

            _, primary_hex, glow_hex, dark_hex = FACTIONS.get(owner, FACTIONS[0])
            primary_col = QColor(primary_hex)
            glow_col = QColor(glow_hex)
            dark_col = QColor(dark_hex)

            if self.show_avoidance:
                av_rad = (brad + BASE_AVOIDANCE_RADIUS) * scale
                painter.setPen(QPen(QColor(0, 210, 255, 55), 1.1, Qt.PenStyle.DotLine))
                painter.setBrush(Qt.BrushStyle.NoBrush)
                painter.drawEllipse(sp, av_rad, av_rad)

            # Soft outer glow
            grad = QRadialGradient(sp, srad * 1.45)
            c_glow = QColor(primary_col)
            c_glow.setAlpha(95 if is_sel else 55)
            c_zero = QColor(primary_col)
            c_zero.setAlpha(0)
            grad.setColorAt(0.0, c_glow)
            grad.setColorAt(1.0, c_zero)
            painter.setBrush(QBrush(grad))
            painter.setPen(Qt.PenStyle.NoPen)
            painter.drawEllipse(sp, srad * 1.45, srad * 1.45)

            # Selection highlight ring
            if is_sel:
                painter.setBrush(Qt.BrushStyle.NoBrush)
                painter.setPen(QPen(QColor("#FFC629"), 2.5, Qt.PenStyle.DashLine))
                painter.drawEllipse(sp, srad + 6.0, srad + 6.0)

            # Base core fill + ring
            painter.setBrush(QBrush(dark_col))
            painter.setPen(QPen(primary_col, 2.5))
            painter.drawEllipse(sp, srad, srad)

            # Inner glow ring
            inner_col = QColor(glow_col)
            inner_col.setAlpha(140)
            painter.setBrush(Qt.BrushStyle.NoBrush)
            painter.setPen(QPen(inner_col, 1.2))
            painter.drawEllipse(sp, srad * 0.76, srad * 0.76)

            # Unit count text
            painter.setFont(QFont("Segoe UI", max(8, int(srad * 0.42)), QFont.Weight.Black))
            painter.setPen(QColor("#FFFFFF"))
            text_rect = QRectF(sp.x() - srad, sp.y() - srad, srad * 2, srad * 2)
            painter.drawText(text_rect, Qt.AlignmentFlag.AlignCenter, str(units))

            if self.show_coords_on_nodes:
                painter.setFont(QFont("Consolas", 8))
                painter.setPen(QColor("#CBD5E1"))
                painter.drawText(
                    QPointF(sp.x() - 28, sp.y() + srad + 13),
                    f"{b.get('id', '')} ({bx:.0f},{by:.0f})",
                )

            # 7. Draw interactive vertex handles for the selected base's region
            if is_sel and "region" in b:
                reg = b["region"]
                for v_idx, pt in enumerate(reg):
                    vx = float(pt.get("x", 0.0))
                    vy = float(pt.get("y", 0.0))
                    vp = self.to_screen(vx, vy)
                    is_v_sel = v_idx == self.selected_region_vertex
                    painter.setBrush(QBrush(QColor("#FFC629") if is_v_sel else QColor("#00D2FF")))
                    painter.setPen(QPen(QColor("#090D16"), 1.5))
                    painter.drawEllipse(vp, 6.0 if is_v_sel else 5.0, 6.0 if is_v_sel else 5.0)
                    painter.setFont(QFont("Consolas", 7, QFont.Weight.Bold))
                    painter.setPen(QColor("#FFC629"))
                    painter.drawText(QPointF(vp.x() + 7, vp.y() - 5), f"v{v_idx}")


# ---------------------------------------------------------------------------
# Main Editor Window
# ---------------------------------------------------------------------------
class LevelEditorWindow(QMainWindow):
    def __init__(self) -> None:
        super().__init__()
        self.levels_dir: Path = find_levels_dir()
        self.current_file: Optional[Path] = None
        self.undo_stack: List[dict] = []
        self.redo_stack: List[dict] = []
        self._updating_ui: bool = False

        self.setWindowTitle("WarGame.io — Tactical Level Editor (350 × 600 | Center 0,0)")
        self.resize(1260, 860)
        self._apply_dark_theme()

        self.canvas = BattlefieldCanvas(self)
        self._build_ui()
        self._build_toolbar()

        self.canvas.selectionChanged.connect(self._sync_inspector_from_selection)
        self.canvas.dataModified.connect(self._on_canvas_data_modified)
        self.canvas.cursorMoved.connect(self._on_cursor_moved)

        self.refresh_level_list()
        if self.level_list.count() > 0:
            self.level_list.setCurrentRow(0)

    def _apply_dark_theme(self) -> None:
        self.setStyleSheet(
            """
            QMainWindow, QWidget {
                background-color: #0F141C;
                color: #E2E8F0;
                font-family: 'Segoe UI', sans-serif;
                font-size: 12px;
            }
            QGroupBox {
                border: 1px solid #1E293B;
                border-radius: 8px;
                margin-top: 10px;
                padding-top: 10px;
                font-weight: bold;
                color: #FFC629;
            }
            QGroupBox::title {
                subcontrol-origin: margin;
                left: 10px;
                padding: 0 4px;
            }
            QListWidget {
                background-color: #090D16;
                border: 1px solid #1E293B;
                border-radius: 6px;
                padding: 4px;
            }
            QListWidget::item {
                padding: 7px 8px;
                border-radius: 4px;
            }
            QListWidget::item:selected {
                background-color: #1E293B;
                color: #FFC629;
                font-weight: bold;
            }
            QLineEdit, QSpinBox, QDoubleSpinBox, QComboBox {
                background-color: #090D16;
                border: 1px solid #334155;
                border-radius: 5px;
                padding: 5px 8px;
                color: #F8FAFC;
            }
            QPushButton {
                background-color: #1E293B;
                border: 1px solid #334155;
                border-radius: 6px;
                padding: 7px 12px;
                font-weight: bold;
                color: #F8FAFC;
            }
            QPushButton:hover {
                background-color: #283548;
                border-color: #00D2FF;
            }
            QPushButton:checked {
                background-color: #0284C7;
                border-color: #38BDF8;
                color: #FFFFFF;
            }
            QPushButton#primaryBtn {
                background-color: #FFC629;
                color: #181200;
                border: none;
            }
            QPushButton#primaryBtn:hover {
                background-color: #FFD45E;
            }
            QPushButton#dangerBtn {
                background-color: #3B121D;
                border-color: #F43F5E;
                color: #FDA4AF;
            }
            QToolBar {
                background-color: #090D16;
                border-bottom: 1px solid #1E293B;
                spacing: 6px;
                padding: 4px;
            }
            """
        )

    def _build_toolbar(self) -> None:
        tb = QToolBar("Tools", self)
        tb.setMovable(False)
        self.addToolBar(tb)

        act_save = QAction("💾 Uložiť JSON (Ctrl+S)", self)
        act_save.setShortcut(QKeySequence.StandardKey.Save)
        act_save.triggered.connect(self.save_current_level)
        tb.addAction(act_save)

        tb.addSeparator()

        act_add_base = QAction("➕ Pridať Base (B)", self)
        act_add_base.triggered.connect(lambda: self.canvas.add_base_at(0.0, 0.0))
        tb.addAction(act_add_base)

        act_add_obs = QAction("🪨 Pridať Prekážku (O)", self)
        act_add_obs.triggered.connect(lambda: self.canvas.add_obstacle_at(0.0, 0.0))
        tb.addAction(act_add_obs)

        act_del = QAction("🗑 Zmazať vybrané (Del)", self)
        act_del.triggered.connect(self.canvas.delete_selected)
        tb.addAction(act_del)

        tb.addSeparator()

        act_mirror_x = QAction("↔ Zrkadliť X (-x, y)", self)
        act_mirror_x.triggered.connect(lambda: self.canvas.mirror_selected(True, False))
        tb.addAction(act_mirror_x)

        act_mirror_y = QAction("↕ Zrkadliť Y (x, -y)", self)
        act_mirror_y.triggered.connect(lambda: self.canvas.mirror_selected(False, True))
        tb.addAction(act_mirror_y)

        act_mirror_xy = QAction("✴ Zrkadliť Stred (-x, -y)", self)
        act_mirror_xy.triggered.connect(lambda: self.canvas.mirror_selected(True, True))
        tb.addAction(act_mirror_xy)

        tb.addSeparator()

        act_undo = QAction("↩ Späť (Ctrl+Z)", self)
        act_undo.setShortcut(QKeySequence.StandardKey.Undo)
        act_undo.triggered.connect(self.undo)
        tb.addAction(act_undo)

        act_redo = QAction("↪ Vpred (Ctrl+Y)", self)
        act_redo.setShortcut(QKeySequence.StandardKey.Redo)
        act_redo.triggered.connect(self.redo)
        tb.addAction(act_redo)

    def _build_ui(self) -> None:
        splitter = QSplitter(Qt.Orientation.Horizontal, self)
        self.setCentralWidget(splitter)

        # --- LEFT PANEL: Level files list ---
        left_widget = QWidget()
        left_layout = QVBoxLayout(left_widget)
        left_layout.setContentsMargins(10, 10, 6, 10)

        lbl_dir = QLabel(f"📂 {self.levels_dir.name}/")
        lbl_dir.setStyleSheet("color: #00D2FF; font-weight: bold;")
        left_layout.addWidget(lbl_dir)

        self.level_list = QListWidget()
        self.level_list.currentItemChanged.connect(self._on_level_selected)
        left_layout.addWidget(self.level_list, 1)

        btn_row1 = QHBoxLayout()
        btn_new = QPushButton("➕ Nový level")
        btn_new.clicked.connect(self.create_new_level)
        btn_dup = QPushButton("📋 Duplikovať")
        btn_dup.clicked.connect(self.duplicate_current_level)
        btn_row1.addWidget(btn_new)
        btn_row1.addWidget(btn_dup)
        left_layout.addLayout(btn_row1)

        btn_save = QPushButton("💾 ULOŽIŤ LEVEL (Ctrl+S)")
        btn_save.setObjectName("primaryBtn")
        btn_save.clicked.connect(self.save_current_level)
        left_layout.addWidget(btn_save)

        splitter.addWidget(left_widget)

        # --- CENTER PANEL: Interactive Battlefield Canvas ---
        splitter.addWidget(self.canvas)

        # --- RIGHT PANEL: Properties Inspector ---
        right_widget = QWidget()
        right_layout = QVBoxLayout(right_widget)
        right_layout.setContentsMargins(6, 10, 10, 10)

        # 1. Level Metadata Group
        grp_meta = QGroupBox("Nastavenia Levelu")
        meta_form = QFormLayout(grp_meta)
        self.ed_level_name = QLineEdit()
        self.ed_level_name.textEdited.connect(self._on_level_name_edited)
        meta_form.addRow("Názov:", self.ed_level_name)

        self.spn_level_weight = QSpinBox()
        self.spn_level_weight.setRange(0, 10000)
        self.spn_level_weight.setSingleStep(10)
        self.spn_level_weight.setValue(DEFAULT_LEVEL_WEIGHT)
        self.spn_level_weight.valueChanged.connect(self._on_level_weight_edited)
        meta_form.addRow("Váha výberu (weight):", self.spn_level_weight)

        self.lbl_counts = QLabel("0 základní | 0 prekážok")
        self.lbl_counts.setStyleSheet("color: #94A3B8;")
        meta_form.addRow("Objekty:", self.lbl_counts)
        right_layout.addWidget(grp_meta)

        # 2. Grid & View Options Group
        grp_view = QGroupBox("Mriežka a Pomôcky")
        view_layout = QVBoxLayout(grp_view)

        snap_row = QHBoxLayout()
        self.chk_snap = QCheckBox("Prichytávať (Snap):")
        self.chk_snap.setChecked(True)
        self.chk_snap.toggled.connect(self._on_view_options_changed)
        self.spn_snap = QDoubleSpinBox()
        self.spn_snap.setRange(1.0, 50.0)
        self.spn_snap.setSingleStep(5.0)
        self.spn_snap.setValue(5.0)
        self.spn_snap.valueChanged.connect(self._on_view_options_changed)
        snap_row.addWidget(self.chk_snap)
        snap_row.addWidget(self.spn_snap)
        view_layout.addLayout(snap_row)

        self.chk_avoidance = QCheckBox(
            f"Zobraziť polomer obchádzania (Base +{BASE_AVOIDANCE_RADIUS:g} / Obs +{OBSTACLE_AVOIDANCE_RADIUS:g})"
        )
        self.chk_avoidance.toggled.connect(self._on_view_options_changed)
        view_layout.addWidget(self.chk_avoidance)

        self.chk_hud = QCheckBox("Zobraziť hornú HUD zónu (-300..-255)")
        self.chk_hud.setChecked(True)
        self.chk_hud.toggled.connect(self._on_view_options_changed)
        view_layout.addWidget(self.chk_hud)

        self.chk_coords = QCheckBox("Zobraziť ID a (X, Y) pod objektmi")
        self.chk_coords.setChecked(True)
        self.chk_coords.toggled.connect(self._on_view_options_changed)
        view_layout.addWidget(self.chk_coords)

        right_layout.addWidget(grp_view)

        # 3. Base Inspector Group
        self.grp_base = QGroupBox("Vybraná Základňa (Base)")
        base_vbox = QVBoxLayout(self.grp_base)
        base_form = QFormLayout()

        self.ed_base_id = QLineEdit()
        self.ed_base_id.textEdited.connect(self._apply_inspector_to_selected)
        base_form.addRow("ID:", self.ed_base_id)

        self.spn_base_x = QDoubleSpinBox()
        self.spn_base_x.setRange(-LOGICAL_HALF_WIDTH, LOGICAL_HALF_WIDTH)
        self.spn_base_x.setDecimals(1)
        self.spn_base_x.setSingleStep(5.0)
        self.spn_base_x.valueChanged.connect(self._apply_inspector_to_selected)
        base_form.addRow("Pozícia X (-175..175):", self.spn_base_x)

        self.spn_base_y = QDoubleSpinBox()
        self.spn_base_y.setRange(-LOGICAL_HALF_HEIGHT, LOGICAL_HALF_HEIGHT)
        self.spn_base_y.setDecimals(1)
        self.spn_base_y.setSingleStep(5.0)
        self.spn_base_y.valueChanged.connect(self._apply_inspector_to_selected)
        base_form.addRow("Pozícia Y (-300..300):", self.spn_base_y)

        self.cmb_base_owner = QComboBox()
        for owner_id, (label, _, _, _) in sorted(FACTIONS.items()):
            self.cmb_base_owner.addItem(label, owner_id)
        self.cmb_base_owner.currentIndexChanged.connect(self._apply_inspector_to_selected)
        base_form.addRow("Frakcia (ownerId):", self.cmb_base_owner)

        self.spn_base_units = QSpinBox()
        self.spn_base_units.setRange(0, 500)
        self.spn_base_units.setSingleStep(1)
        self.spn_base_units.valueChanged.connect(self._apply_inspector_to_selected)
        base_form.addRow("Počiatočné jednotky:", self.spn_base_units)

        self.cmb_base_type = QComboBox()
        self.cmb_base_type.addItems(["small", "medium", "large"])
        self.cmb_base_type.currentTextChanged.connect(self._apply_inspector_to_selected)
        base_form.addRow("Veľkosť (type):", self.cmb_base_type)

        base_vbox.addLayout(base_form)

        # --- Sub-box: Region (N-gon) for Selected Base ---
        grp_reg = QGroupBox(f"Región Základne (Spomalenie nepriateľov: {REGION_ENEMY_SPEED_MULTIPLIER:g}x)")
        reg_layout = QVBoxLayout(grp_reg)

        self.lbl_reg_info = QLabel("Vrcholy: 0 (žiadny región)")
        self.lbl_reg_info.setStyleSheet("color: #38BDF8;")
        reg_layout.addWidget(self.lbl_reg_info)

        ngon_row = QHBoxLayout()
        ngon_row.addWidget(QLabel("N:"))
        self.spn_ngon_sides = QSpinBox()
        self.spn_ngon_sides.setRange(3, 24)
        self.spn_ngon_sides.setValue(6)
        ngon_row.addWidget(self.spn_ngon_sides)

        ngon_row.addWidget(QLabel("R:"))
        self.spn_ngon_radius = QDoubleSpinBox()
        self.spn_ngon_radius.setRange(20.0, 220.0)
        self.spn_ngon_radius.setSingleStep(5.0)
        self.spn_ngon_radius.setValue(60.0)
        ngon_row.addWidget(self.spn_ngon_radius)

        btn_gen_ngon = QPushButton("🔷 Vytvoriť N-uholník")
        btn_gen_ngon.clicked.connect(
            lambda: self.canvas.generate_ngon_region(
                self.spn_ngon_sides.value(), self.spn_ngon_radius.value()
            )
        )
        ngon_row.addWidget(btn_gen_ngon)
        reg_layout.addLayout(ngon_row)

        self.btn_edit_region_pts = QPushButton("✏️ Pridávať vrcholy klikom do mapy")
        self.btn_edit_region_pts.setCheckable(True)
        self.btn_edit_region_pts.toggled.connect(self._on_region_edit_toggled)
        reg_layout.addWidget(self.btn_edit_region_pts)

        self.chk_move_reg = QCheckBox("Posúvať región spolu so základňou")
        self.chk_move_reg.setChecked(True)
        self.chk_move_reg.toggled.connect(self._on_view_options_changed)
        reg_layout.addWidget(self.chk_move_reg)

        btn_clear_reg = QPushButton("🗑 Vymazať región základne")
        btn_clear_reg.clicked.connect(self.canvas.clear_selected_base_region)
        reg_layout.addWidget(btn_clear_reg)

        base_vbox.addWidget(grp_reg)
        right_layout.addWidget(self.grp_base)

        # 4. Obstacle Inspector Group
        self.grp_obs = QGroupBox("Vybraná Prekážka (Obstacle)")
        obs_form = QFormLayout(self.grp_obs)

        self.ed_obs_id = QLineEdit()
        self.ed_obs_id.textEdited.connect(self._apply_inspector_to_selected)
        obs_form.addRow("ID:", self.ed_obs_id)

        self.spn_obs_x = QDoubleSpinBox()
        self.spn_obs_x.setRange(-LOGICAL_HALF_WIDTH, LOGICAL_HALF_WIDTH)
        self.spn_obs_x.setDecimals(1)
        self.spn_obs_x.setSingleStep(5.0)
        self.spn_obs_x.valueChanged.connect(self._apply_inspector_to_selected)
        obs_form.addRow("Pozícia X (-175..175):", self.spn_obs_x)

        self.spn_obs_y = QDoubleSpinBox()
        self.spn_obs_y.setRange(-LOGICAL_HALF_HEIGHT, LOGICAL_HALF_HEIGHT)
        self.spn_obs_y.setDecimals(1)
        self.spn_obs_y.setSingleStep(5.0)
        self.spn_obs_y.valueChanged.connect(self._apply_inspector_to_selected)
        obs_form.addRow("Pozícia Y (-300..300):", self.spn_obs_y)

        self.spn_obs_radius = QDoubleSpinBox()
        self.spn_obs_radius.setRange(6.0, 45.0)
        self.spn_obs_radius.setDecimals(1)
        self.spn_obs_radius.setSingleStep(1.0)
        self.spn_obs_radius.valueChanged.connect(self._apply_inspector_to_selected)
        obs_form.addRow("Polomer (radius):", self.spn_obs_radius)

        right_layout.addWidget(self.grp_obs)

        # 5. Symmetry & Delete Buttons
        grp_actions = QGroupBox("Rýchle Akcie pre Vybraný Objekt")
        act_layout = QVBoxLayout(grp_actions)

        sym_row = QHBoxLayout()
        btn_mx = QPushButton("↔ Zrkadliť X")
        btn_mx.clicked.connect(lambda: self.canvas.mirror_selected(True, False))
        btn_my = QPushButton("↕ Zrkadliť Y")
        btn_my.clicked.connect(lambda: self.canvas.mirror_selected(False, True))
        btn_mxy = QPushButton("✴ Stred (0,0)")
        btn_mxy.clicked.connect(lambda: self.canvas.mirror_selected(True, True))
        sym_row.addWidget(btn_mx)
        sym_row.addWidget(btn_my)
        sym_row.addWidget(btn_mxy)
        act_layout.addLayout(sym_row)

        btn_delete_sel = QPushButton("🗑 Odstrániť vybraný objekt (Del)")
        btn_delete_sel.setObjectName("dangerBtn")
        btn_delete_sel.clicked.connect(self.canvas.delete_selected)
        act_layout.addWidget(btn_delete_sel)

        right_layout.addWidget(grp_actions)
        right_layout.addStretch(1)

        help_lbl = QLabel(
            "💡 Tip: Vrcholy regiónu (v0, v1...) môžeš kedykoľvek ťahať myšou.\n"
            "Pravý klik na vrchol regiónu = vymaže daný vrchol."
        )
        help_lbl.setStyleSheet("color: #64748B; font-size: 11px;")
        help_lbl.setWordWrap(True)
        right_layout.addWidget(help_lbl)

        splitter.addWidget(right_widget)
        splitter.setSizes([240, 620, 400])

        self.status_bar = QStatusBar(self)
        self.setStatusBar(self.status_bar)
        self._sync_inspector_from_selection()

    # --- Undo / Redo ---
    def push_undo(self) -> None:
        self.undo_stack.append(copy.deepcopy(self.canvas.level_data))
        if len(self.undo_stack) > 50:
            self.undo_stack.pop(0)
        self.redo_stack.clear()

    def undo(self) -> None:
        if not self.undo_stack:
            return
        self.redo_stack.append(copy.deepcopy(self.canvas.level_data))
        self.canvas.level_data = self.undo_stack.pop()
        self.canvas.clear_selection()
        self._update_header_fields()

    def redo(self) -> None:
        if not self.redo_stack:
            return
        self.undo_stack.append(copy.deepcopy(self.canvas.level_data))
        self.canvas.level_data = self.redo_stack.pop()
        self.canvas.clear_selection()
        self._update_header_fields()

    # --- File Management ---
    def _natural_key(self, p: Path) -> Tuple[int, str]:
        m = re.search(r"(\d+)", p.stem)
        return (int(m.group(1)) if m else 9999, p.name)

    def refresh_level_list(self) -> None:
        self.level_list.blockSignals(True)
        self.level_list.clear()
        files = sorted(self.levels_dir.glob("level*.json"), key=self._natural_key)
        for f in files:
            try:
                data = json.loads(f.read_text(encoding="utf-8"))
                title = data.get("name", f.stem)
                w = int(data.get("weight", DEFAULT_LEVEL_WEIGHT))
            except Exception:
                title = f.stem
                w = DEFAULT_LEVEL_WEIGHT
            item = QListWidgetItem(f"{f.name}  —  {title}  [w:{w}]")
            item.setData(Qt.ItemDataRole.UserRole, str(f))
            self.level_list.addItem(item)
        self.level_list.blockSignals(False)

    def _on_level_selected(self, current: Optional[QListWidgetItem], previous: Optional[QListWidgetItem]) -> None:
        if current is None:
            return
        path = Path(current.data(Qt.ItemDataRole.UserRole))
        self.load_level_file(path)

    def load_level_file(self, path: Path) -> None:
        try:
            raw = path.read_text(encoding="utf-8")
            data = json.loads(raw)
            self.current_file = path
            self.undo_stack.clear()
            self.redo_stack.clear()
            self.canvas.level_data = data
            self.canvas.clear_selection()
            self._update_header_fields()
            self.status_bar.showMessage(f"Načítaný súbor: {path}", 4000)
        except Exception as e:
            QMessageBox.critical(self, "Chyba načítania", f"Nepodarilo sa načítať {path}:\n{e}")

    def save_current_level(self) -> None:
        if self.current_file is None:
            return
        try:
            formatted = json.dumps(self.canvas.level_data, indent=2, ensure_ascii=False) + "\n"
            self.current_file.write_text(formatted, encoding="utf-8")
            self.status_bar.showMessage(f"✅ Uložené do {self.current_file.name}", 4000)
            cur_item = self.level_list.currentItem()
            if cur_item is not None:
                w = int(self.canvas.level_data.get("weight", DEFAULT_LEVEL_WEIGHT))
                cur_item.setText(f"{self.current_file.name}  —  {self.canvas.level_data.get('name', '')}  [w:{w}]")
        except Exception as e:
            QMessageBox.critical(self, "Chyba uloženia", f"Nepodarilo sa uložiť {self.current_file}:\n{e}")

    def _next_available_level_path(self) -> Path:
        idx = 1
        while (self.levels_dir / f"level{idx}.json").exists():
            idx += 1
        return self.levels_dir / f"level{idx}.json"

    def create_new_level(self) -> None:
        name, ok = QInputDialog.getText(self, "Nový Level", "Zadaj názov levelu (bez Mission X):")
        if not ok or not name.strip():
            return
        new_path = self._next_available_level_path()
        template = {
            "name": name.strip(),
            "weight": DEFAULT_LEVEL_WEIGHT,
            "bases": [
                {"id": "b1", "x": 0.0, "y": 240.0, "ownerId": 1, "initialUnits": 25, "type": "large"},
                {"id": "b2", "x": 0.0, "y": -230.0, "ownerId": 2, "initialUnits": 25, "type": "large"},
                {"id": "b3", "x": 0.0, "y": 0.0, "ownerId": 0, "initialUnits": 15, "type": "medium"},
            ],
            "obstacles": [],
        }
        new_path.write_text(json.dumps(template, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        self.refresh_level_list()
        self.level_list.setCurrentRow(self.level_list.count() - 1)

    def duplicate_current_level(self) -> None:
        if self.current_file is None:
            return
        new_path = self._next_available_level_path()
        cloned = copy.deepcopy(self.canvas.level_data)
        cloned["name"] = f"{cloned.get('name', 'Sector')} Copy"
        new_path.write_text(json.dumps(cloned, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        self.refresh_level_list()
        self.level_list.setCurrentRow(self.level_list.count() - 1)

    # --- UI Sync callbacks ---
    def _update_header_fields(self) -> None:
        self._updating_ui = True
        self.ed_level_name.setText(str(self.canvas.level_data.get("name", "")))
        self.spn_level_weight.setValue(int(self.canvas.level_data.get("weight", DEFAULT_LEVEL_WEIGHT)))
        nb = len(self.canvas.level_data.get("bases", []))
        no = len(self.canvas.level_data.get("obstacles", []))
        self.lbl_counts.setText(f"{nb} základní | {no} prekážok")
        self._updating_ui = False
        self.canvas.update()

    def _on_level_name_edited(self, text: str) -> None:
        if self._updating_ui:
            return
        self.canvas.level_data["name"] = text

    def _on_level_weight_edited(self, value: int) -> None:
        if self._updating_ui:
            return
        self.canvas.level_data["weight"] = int(value)

    def _on_region_edit_toggled(self, checked: bool) -> None:
        self.canvas.region_edit_mode = checked
        self.canvas.update()

    def _on_view_options_changed(self) -> None:
        self.canvas.snap_to_grid = self.chk_snap.isChecked()
        self.canvas.snap_step = self.spn_snap.value()
        self.canvas.show_avoidance = self.chk_avoidance.isChecked()
        self.canvas.show_hud_zone = self.chk_hud.isChecked()
        self.canvas.show_coords_on_nodes = self.chk_coords.isChecked()
        self.canvas.move_region_with_base = self.chk_move_reg.isChecked()
        self.canvas.update()

    def _on_cursor_moved(self, lx: float, ly: float) -> None:
        fname = self.current_file.name if self.current_file else "-"
        mode_str = " [REŽIM PRIDÁVANIA VRCHOLOV REGIÓNU]" if self.canvas.region_edit_mode else ""
        self.status_bar.showMessage(
            f"Súbor: {fname}   |   Kurzor: X = {lx:+.1f}, Y = {ly:+.1f}   |   Mriežka: 50b (1/7 šírky){mode_str}"
        )

    def _on_canvas_data_modified(self) -> None:
        self._update_header_fields()
        self._sync_inspector_from_selection()

    def _sync_inspector_from_selection(self) -> None:
        self._updating_ui = True
        item = self.canvas.get_selected_item()
        if self.canvas.selected_kind == "base" and item is not None:
            self.grp_base.setVisible(True)
            self.grp_obs.setVisible(False)
            self.ed_base_id.setText(str(item.get("id", "")))
            self.spn_base_x.setValue(float(item.get("x", 0.0)))
            self.spn_base_y.setValue(float(item.get("y", 0.0)))
            owner_id = int(item.get("ownerId", 0))
            idx = self.cmb_base_owner.findData(owner_id)
            if idx >= 0:
                self.cmb_base_owner.setCurrentIndex(idx)
            self.spn_base_units.setValue(int(item.get("initialUnits", 10)))
            btype = str(item.get("type", "medium")).lower()
            self.cmb_base_type.setCurrentText(btype)

            reg = item.get("region", [])
            self.lbl_reg_info.setText(
                f"Vrcholy regiónu: {len(reg)}" if reg else "Vrcholy: 0 (žiadny región)"
            )
        elif self.canvas.selected_kind == "obstacle" and item is not None:
            self.grp_base.setVisible(False)
            self.grp_obs.setVisible(True)
            self.ed_obs_id.setText(str(item.get("id", "")))
            self.spn_obs_x.setValue(float(item.get("x", 0.0)))
            self.spn_obs_y.setValue(float(item.get("y", 0.0)))
            self.spn_obs_radius.setValue(float(item.get("radius", 13.0)))
        else:
            self.grp_base.setVisible(False)
            self.grp_obs.setVisible(False)
        self._updating_ui = False

    def _apply_inspector_to_selected(self) -> None:
        if self._updating_ui:
            return
        item = self.canvas.get_selected_item()
        if item is None:
            return
        if self.canvas.selected_kind == "base":
            old_x = float(item.get("x", 0.0))
            old_y = float(item.get("y", 0.0))
            new_x = round(self.spn_base_x.value(), 1)
            new_y = round(self.spn_base_y.value(), 1)
            dx = new_x - old_x
            dy = new_y - old_y

            item["id"] = self.ed_base_id.text().strip() or "b"
            item["x"] = new_x
            item["y"] = new_y
            item["ownerId"] = int(self.cmb_base_owner.currentData())
            item["initialUnits"] = int(self.spn_base_units.value())
            item["type"] = self.cmb_base_type.currentText()

            if self.canvas.move_region_with_base and "region" in item and (dx != 0.0 or dy != 0.0):
                for pt in item["region"]:
                    pt["x"] = round(float(pt["x"]) + dx, 1)
                    pt["y"] = round(float(pt["y"]) + dy, 1)
        elif self.canvas.selected_kind == "obstacle":
            item["id"] = self.ed_obs_id.text().strip() or "obs"
            item["x"] = round(self.spn_obs_x.value(), 1)
            item["y"] = round(self.spn_obs_y.value(), 1)
            item["radius"] = round(self.spn_obs_radius.value(), 1)
        self.canvas.update()


def main() -> None:
    app = QApplication(sys.argv)
    win = LevelEditorWindow()
    win.show()
    sys.exit(app.exec())


if __name__ == "__main__":
    main()
