# -*- coding: utf-8 -*-
"""
Interactive 2D Battlefield Canvas Widget for the WarGame Level Editor.
Supports Bases, Base Regions (N-gons), Obstacles, multiple Impassable Blocked Regions,
and unrestricted dragging of objects/vertices even outside the 350x600 battlefield bounds.
"""

import copy
import math
from typing import List, Optional, Tuple

from PyQt6.QtCore import QPointF, QRectF, Qt, pyqtSignal
from PyQt6.QtGui import (
    QBrush,
    QColor,
    QFont,
    QPainter,
    QPen,
    QPolygonF,
    QRadialGradient,
)
from PyQt6.QtWidgets import QSizePolicy, QWidget

from .config import (
    ATTRACTOR_INFLUENCE_RADIUS,
    BASE_AVOIDANCE_RADIUS,
    BASE_RADII,
    DESTRUCTIBLE_BLOCK_GAP,
    DESTRUCTIBLE_BLOCK_SIZE,
    FACTIONS,
    GRID_STEP,
    LOGICAL_HALF_HEIGHT,
    LOGICAL_HALF_WIDTH,
    LOGICAL_HEIGHT,
    LOGICAL_WIDTH,
    OBSTACLE_AVOIDANCE_RADIUS,
    OBSTACLE_RING_SPACING,
    OBSTACLE_RING_STROKE_WIDTH,
    point_to_segment_dist,
)


def _point_in_polygon(px: float, py: float, pts: List[dict]) -> bool:
    n = len(pts)
    if n < 3:
        return False
    inside = False
    j = n - 1
    for i in range(n):
        xi = float(pts[i].get("x", 0.0))
        yi = float(pts[i].get("y", 0.0))
        xj = float(pts[j].get("x", 0.0))
        yj = float(pts[j].get("y", 0.0))
        if ((yi > py) != (yj > py)) and (px < (xj - xi) * (py - yi) / (yj - yi) + xi):
            inside = not inside
        j = i
    return inside


def compute_destructible_blocks(pts: List[dict]) -> List[Tuple[float, float]]:
    """Computes the exact square centers that will spawn in-game for a destructible polygon."""
    if len(pts) < 3 or DESTRUCTIBLE_BLOCK_SIZE <= 0:
        return []
    xs = [float(p.get("x", 0.0)) for p in pts]
    ys = [float(p.get("y", 0.0)) for p in pts]
    min_x, max_x = min(xs), max(xs)
    min_y, max_y = min(ys), max(ys)

    step = max(1.0, DESTRUCTIBLE_BLOCK_SIZE + DESTRUCTIBLE_BLOCK_GAP)
    start_x = math.floor(min_x / step) * step
    start_y = math.floor(min_y / step) * step

    blocks: List[Tuple[float, float]] = []
    y = start_y
    while y <= max_y + 1e-6:
        x = start_x
        while x <= max_x + 1e-6:
            if _point_in_polygon(x, y, pts):
                blocks.append((x, y))
            x += step
        y += step
    return blocks


class BattlefieldCanvas(QWidget):
    selectionChanged = pyqtSignal()
    dataModified = pyqtSignal()
    cursorMoved = pyqtSignal(float, float)

    def __init__(self, parent: Optional[QWidget] = None) -> None:
        super().__init__(parent)
        self.setMinimumSize(320, 360)
        self.setSizePolicy(QSizePolicy.Policy.Expanding, QSizePolicy.Policy.Expanding)
        self.setMouseTracking(True)
        self.setFocusPolicy(Qt.FocusPolicy.StrongFocus)

        self.level_data: dict = {
            "name": "New Level",
            "bases": [],
            "obstacles": [],
            "blockedRegions": [],
            "destructibleRegions": [],
        }
        self.selected_kind: Optional[str] = None  # "base", "obstacle", "blocked", or "destructible"
        self.selected_index: int = -1
        self.selected_region_vertex: int = -1

        self.dragging: bool = False
        self.dragging_region_vertex: bool = False
        self.drag_offset_x: float = 0.0
        self.drag_offset_y: float = 0.0
        self.drag_last_lx: float = 0.0
        self.drag_last_ly: float = 0.0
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
        # Extra outer margin so vertices/objects dragged outside the 350x600 border remain visible
        margin = 52.0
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
        elif self.selected_kind == "blocked":
            blks = self.level_data.get("blockedRegions", [])
            if 0 <= self.selected_index < len(blks):
                return blks[self.selected_index]
        elif self.selected_kind == "destructible":
            dsts = self.level_data.get("destructibleRegions", [])
            if 0 <= self.selected_index < len(dsts):
                return dsts[self.selected_index]
        return None

    def _get_selected_polygon_points(self) -> Optional[List[dict]]:
        item = self.get_selected_item()
        if item is None:
            return None
        if self.selected_kind == "base":
            return item.get("region", [])
        if self.selected_kind in ("blocked", "destructible"):
            return item.get("points", [])
        return None

    def clear_selection(self) -> None:
        self.selected_kind = None
        self.selected_index = -1
        self.selected_region_vertex = -1
        self.selectionChanged.emit()
        self.update()

    # --- Hit testing ---
    def hit_test_region_vertex(self, lx: float, ly: float) -> int:
        """Checks if (lx, ly) hits a polygon vertex handle of the currently selected base or blocked region."""
        pts = self._get_selected_polygon_points()
        if not pts:
            return -1
        for idx, pt in enumerate(pts):
            vx = float(pt.get("x", 0.0))
            vy = float(pt.get("y", 0.0))
            if math.hypot(lx - vx, ly - vy) <= 9.0:
                return idx
        return -1

    def hit_test(self, lx: float, ly: float) -> Tuple[Optional[str], int]:
        # 1. Bases (top priority)
        bases = self.level_data.get("bases", [])
        for i in range(len(bases) - 1, -1, -1):
            b = bases[i]
            r = BASE_RADII.get(str(b.get("type", "medium")).lower(), 18.0)
            if math.hypot(lx - float(b["x"]), ly - float(b["y"])) <= r + 3.0:
                return "base", i

        # 2. Obstacles
        obs = self.level_data.get("obstacles", [])
        for i in range(len(obs) - 1, -1, -1):
            o = obs[i]
            r = float(o.get("radius", 13.0))
            if math.hypot(lx - float(o["x"]), ly - float(o["y"])) <= r + 3.0:
                return "obstacle", i

        # 3. Blocked Regions (inside polygon or near any edge)
        blks = self.level_data.get("blockedRegions", [])
        for i in range(len(blks) - 1, -1, -1):
            pts = blks[i].get("points", [])
            if _point_in_polygon(lx, ly, pts):
                return "blocked", i
            for k in range(len(pts)):
                p1 = pts[k]
                p2 = pts[(k + 1) % len(pts)]
                if point_to_segment_dist(lx, ly, float(p1["x"]), float(p1["y"]), float(p2["x"]), float(p2["y"])) <= 6.0:
                    return "blocked", i

        # 4. Destructible Block Regions (inside polygon or near any edge)
        dsts = self.level_data.get("destructibleRegions", [])
        for i in range(len(dsts) - 1, -1, -1):
            pts = dsts[i].get("points", [])
            if _point_in_polygon(lx, ly, pts):
                return "destructible", i
            for k in range(len(pts)):
                p1 = pts[k]
                p2 = pts[(k + 1) % len(pts)]
                if point_to_segment_dist(lx, ly, float(p1["x"]), float(p1["y"]), float(p2["x"]), float(p2["y"])) <= 6.0:
                    return "destructible", i

        return None, -1

    # --- Region manipulation helpers ---
    def generate_ngon_region(self, n_sides: int = 6, radius: float = 60.0) -> None:
        item = self.get_selected_item()
        if item is None:
            return
        if self.selected_kind == "base":
            self.parent_window_push_undo()
            cx = float(item.get("x", 0.0))
            cy = float(item.get("y", 0.0))
            pts = []
            for i in range(n_sides):
                ang = (2.0 * math.pi * i) / n_sides - math.pi / 2.0
                vx = self.snap_value(cx + math.cos(ang) * radius)
                vy = self.snap_value(cy + math.sin(ang) * radius)
                pts.append({"x": vx, "y": vy})
            item["region"] = pts
            self.selected_region_vertex = -1
            self.dataModified.emit()
            self.update()
        elif self.selected_kind in ("blocked", "destructible"):
            self.parent_window_push_undo()
            old_pts = item.get("points", [])
            if old_pts:
                cx = sum(float(p["x"]) for p in old_pts) / len(old_pts)
                cy = sum(float(p["y"]) for p in old_pts) / len(old_pts)
            else:
                cx, cy = 0.0, 0.0
            pts = []
            for i in range(n_sides):
                ang = (2.0 * math.pi * i) / n_sides - math.pi / 2.0
                vx = self.snap_value(cx + math.cos(ang) * radius)
                vy = self.snap_value(cy + math.sin(ang) * radius)
                pts.append({"x": vx, "y": vy})
            item["points"] = pts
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
        item = self.get_selected_item()
        if item is None or self.selected_kind not in ("base", "blocked", "destructible"):
            return
        self.parent_window_push_undo()
        sx = self.snap_value(lx)
        sy = self.snap_value(ly)
        key = "region" if self.selected_kind == "base" else "points"
        reg: List[dict] = item.setdefault(key, [])
        if len(reg) < 3:
            reg.append({"x": sx, "y": sy})
            self.selected_region_vertex = len(reg) - 1
        else:
            best_idx = len(reg)
            best_dist = float("inf")
            for i in range(len(reg)):
                p1 = reg[i]
                p2 = reg[(i + 1) % len(reg)]
                d = point_to_segment_dist(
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
            # 1. Check if user clicked on a polygon vertex handle of the currently selected base or blocked region
            v_idx = self.hit_test_region_vertex(lx, ly)
            if v_idx >= 0:
                self.selected_region_vertex = v_idx
                self.dragging_region_vertex = True
                self.drag_snapshot_saved = False
                self.selectionChanged.emit()
                self.update()
                return

            # 2. If in region_edit_mode and a base, blocked, or destructible region is selected, clicking inserts a vertex
            if self.region_edit_mode and self.selected_kind in ("base", "blocked", "destructible"):
                kind, idx = self.hit_test(lx, ly)
                if not (kind == self.selected_kind and idx == self.selected_index):
                    self.insert_region_vertex_at(lx, ly)
                    return

            # 3. Standard base / obstacle / blocked region selection & dragging
            kind, idx = self.hit_test(lx, ly)
            self.selected_kind = kind
            self.selected_index = idx
            self.selected_region_vertex = -1
            self.selectionChanged.emit()

            item = self.get_selected_item()
            if item is not None:
                self.dragging = True
                self.drag_snapshot_saved = False
                self.drag_last_lx = self.snap_value(lx)
                self.drag_last_ly = self.snap_value(ly)
                if self.selected_kind in ("base", "obstacle"):
                    self.drag_offset_x = float(item["x"]) - lx
                    self.drag_offset_y = float(item["y"]) - ly
            self.update()

        elif event.button() == Qt.MouseButton.RightButton:
            # Right-clicking a polygon vertex deletes that vertex
            v_idx = self.hit_test_region_vertex(lx, ly)
            if v_idx >= 0 and self.selected_kind in ("base", "blocked", "destructible"):
                item = self.get_selected_item()
                key = "region" if self.selected_kind == "base" else "points"
                if item is not None and key in item:
                    self.parent_window_push_undo()
                    item[key].pop(v_idx)
                    if not item[key] and self.selected_kind == "base":
                        item.pop(key, None)
                    self.selected_region_vertex = -1
                    self.dataModified.emit()
                    self.update()
                return

            kind, idx = self.hit_test(lx, ly)
            if kind is None:
                sx = self.snap_value(lx)
                sy = self.snap_value(ly)
                if self.region_edit_mode and self.selected_kind in ("base", "blocked", "destructible"):
                    self.insert_region_vertex_at(sx, sy)
                else:
                    self.add_base_at(sx, sy)

    def mouseMoveEvent(self, event) -> None:
        lx, ly = self.to_logical(event.position().x(), event.position().y())
        self.hover_logical_x = lx
        self.hover_logical_y = ly
        self.cursorMoved.emit(lx, ly)

        if self.dragging_region_vertex and self.selected_kind in ("base", "blocked", "destructible"):
            pts = self._get_selected_polygon_points()
            if pts is not None and 0 <= self.selected_region_vertex < len(pts):
                if not self.drag_snapshot_saved:
                    self.parent_window_push_undo()
                    self.drag_snapshot_saved = True
                # Unrestricted movement — points can be dragged outside the 350x600 battlefield
                pts[self.selected_region_vertex]["x"] = self.snap_value(lx)
                pts[self.selected_region_vertex]["y"] = self.snap_value(ly)
                self.dataModified.emit()
                self.update()
            return

        if self.dragging:
            item = self.get_selected_item()
            if item is not None:
                if not self.drag_snapshot_saved:
                    self.parent_window_push_undo()
                    self.drag_snapshot_saved = True

                if self.selected_kind in ("blocked", "destructible"):
                    cur_x = self.snap_value(lx)
                    cur_y = self.snap_value(ly)
                    dx = cur_x - self.drag_last_lx
                    dy = cur_y - self.drag_last_ly
                    if dx != 0.0 or dy != 0.0:
                        self.drag_last_lx = cur_x
                        self.drag_last_ly = cur_y
                        for pt in item.get("points", []):
                            pt["x"] = round(float(pt["x"]) + dx, 1)
                            pt["y"] = round(float(pt["y"]) + dy, 1)
                        self.dataModified.emit()
                        self.update()
                else:
                    # Unrestricted movement for bases & obstacles (even outside 350x600)
                    old_x = float(item["x"])
                    old_y = float(item["y"])
                    nx = self.snap_value(lx + self.drag_offset_x)
                    ny = self.snap_value(ly + self.drag_offset_y)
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
            if self.selected_kind in ("base", "blocked", "destructible") and self.selected_region_vertex >= 0:
                item = self.get_selected_item()
                key = "region" if self.selected_kind == "base" else "points"
                if item and key in item and 0 <= self.selected_region_vertex < len(item[key]):
                    self.parent_window_push_undo()
                    item[key].pop(self.selected_region_vertex)
                    if not item[key] and self.selected_kind == "base":
                        item.pop(key, None)
                    self.selected_region_vertex = -1
                    self.dataModified.emit()
                    self.update()
                    return
            self.delete_selected()
        elif event.key() == Qt.Key.Key_B:
            self.add_base_at(self.snap_value(self.hover_logical_x), self.snap_value(self.hover_logical_y))
        elif event.key() == Qt.Key.Key_O:
            self.add_obstacle_at(self.snap_value(self.hover_logical_x), self.snap_value(self.hover_logical_y))
        elif event.key() == Qt.Key.Key_R:
            self.add_blocked_region_at(self.snap_value(self.hover_logical_x), self.snap_value(self.hover_logical_y))
        elif event.key() == Qt.Key.Key_D:
            self.add_destructible_region_at(self.snap_value(self.hover_logical_x), self.snap_value(self.hover_logical_y))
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

    def add_blocked_region_at(self, x: float = 0.0, y: float = 0.0, width: float = 80.0, height: float = 40.0) -> None:
        self.parent_window_push_undo()
        blks = self.level_data.setdefault("blockedRegions", [])
        new_id = self._next_id("blk", blks)
        hw = width / 2.0
        hh = height / 2.0
        blks.append(
            {
                "id": new_id,
                "points": [
                    {"x": self.snap_value(x - hw), "y": self.snap_value(y - hh)},
                    {"x": self.snap_value(x + hw), "y": self.snap_value(y - hh)},
                    {"x": self.snap_value(x + hw), "y": self.snap_value(y + hh)},
                    {"x": self.snap_value(x - hw), "y": self.snap_value(y + hh)},
                ],
            }
        )
        self.selected_kind = "blocked"
        self.selected_index = len(blks) - 1
        self.selected_region_vertex = -1
        self.selectionChanged.emit()
        self.dataModified.emit()
        self.update()

    def add_destructible_region_at(self, x: float = 0.0, y: float = 0.0, width: float = 80.0, height: float = 40.0) -> None:
        self.parent_window_push_undo()
        dsts = self.level_data.setdefault("destructibleRegions", [])
        new_id = self._next_id("dst", dsts)
        hw = width / 2.0
        hh = height / 2.0
        dsts.append(
            {
                "id": new_id,
                "points": [
                    {"x": self.snap_value(x - hw), "y": self.snap_value(y - hh)},
                    {"x": self.snap_value(x + hw), "y": self.snap_value(y - hh)},
                    {"x": self.snap_value(x + hw), "y": self.snap_value(y + hh)},
                    {"x": self.snap_value(x - hw), "y": self.snap_value(y + hh)},
                ],
            }
        )
        self.selected_kind = "destructible"
        self.selected_index = len(dsts) - 1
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
        elif self.selected_kind == "blocked":
            blks = self.level_data.get("blockedRegions", [])
            if 0 <= self.selected_index < len(blks):
                self.parent_window_push_undo()
                blks.pop(self.selected_index)
                self.clear_selection()
                self.dataModified.emit()
        elif self.selected_kind == "destructible":
            dsts = self.level_data.get("destructibleRegions", [])
            if 0 <= self.selected_index < len(dsts):
                self.parent_window_push_undo()
                dsts.pop(self.selected_index)
                self.clear_selection()
                self.dataModified.emit()

    def mirror_selected(self, flip_x: bool, flip_y: bool) -> None:
        item = self.get_selected_item()
        if item is None:
            return
        self.parent_window_push_undo()

        if self.selected_kind == "base":
            bases = self.level_data.setdefault("bases", [])
            cloned = copy.deepcopy(item)
            cloned["id"] = self._next_id("b", bases)
            cloned["x"] = -float(item["x"]) if flip_x else float(item["x"])
            cloned["y"] = -float(item["y"]) if flip_y else float(item["y"])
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
            cloned["x"] = -float(item["x"]) if flip_x else float(item["x"])
            cloned["y"] = -float(item["y"]) if flip_y else float(item["y"])
            obs.append(cloned)
            self.selected_index = len(obs) - 1
        elif self.selected_kind == "blocked":
            blks = self.level_data.setdefault("blockedRegions", [])
            cloned = copy.deepcopy(item)
            cloned["id"] = self._next_id("blk", blks)
            for pt in cloned.get("points", []):
                if flip_x:
                    pt["x"] = -float(pt.get("x", 0.0))
                if flip_y:
                    pt["y"] = -float(pt.get("y", 0.0))
            blks.append(cloned)
            self.selected_index = len(blks) - 1
        elif self.selected_kind == "destructible":
            dsts = self.level_data.setdefault("destructibleRegions", [])
            cloned = copy.deepcopy(item)
            cloned["id"] = self._next_id("dst", dsts)
            for pt in cloned.get("points", []):
                if flip_x:
                    pt["x"] = -float(pt.get("x", 0.0))
                if flip_y:
                    pt["y"] = -float(pt.get("y", 0.0))
            dsts.append(cloned)
            self.selected_index = len(dsts) - 1

        self.selectionChanged.emit()
        self.dataModified.emit()
        self.update()

    # --- Painting ---
    def paintEvent(self, event) -> None:
        painter = QPainter(self)
        painter.setRenderHint(QPainter.RenderHint.Antialiasing, True)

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
        step = GRID_STEP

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

        # 4.6 Draw Impassable Blocked Regions (crimson red no-go zones)
        blocked_regions = self.level_data.get("blockedRegions", [])
        for i, br in enumerate(blocked_regions):
            pts = br.get("points", [])
            if len(pts) >= 2:
                is_sel = self.selected_kind == "blocked" and self.selected_index == i
                poly = QPolygonF()
                sum_x = 0.0
                sum_y = 0.0
                for pt in pts:
                    px = float(pt.get("x", 0.0))
                    py = float(pt.get("y", 0.0))
                    sp = self.to_screen(px, py)
                    poly.append(sp)
                    sum_x += sp.x()
                    sum_y += sp.y()

                fill_col = QColor("#FF3366")
                fill_col.setAlpha(80 if is_sel else 45)
                stroke_col = QColor("#FFC629") if is_sel else QColor("#FF3366")
                stroke_col.setAlpha(235 if is_sel else 190)

                painter.setBrush(QBrush(fill_col) if len(pts) >= 3 else Qt.BrushStyle.NoBrush)
                painter.setPen(QPen(stroke_col, 2.4 if is_sel else 1.8))
                painter.drawPolygon(poly)

                if len(pts) > 0:
                    cx_s = sum_x / len(pts)
                    cy_s = sum_y / len(pts)
                    painter.setFont(QFont("Consolas", 8, QFont.Weight.Bold))
                    painter.setPen(QColor("#FDA4AF"))
                    painter.drawText(QPointF(cx_s - 20, cy_s + 4), f"🚫 {br.get('id', '')}")

                # Draw interactive vertex handles if selected
                if is_sel:
                    for v_idx, pt in enumerate(pts):
                        vp = self.to_screen(float(pt.get("x", 0.0)), float(pt.get("y", 0.0)))
                        is_v_sel = v_idx == self.selected_region_vertex
                        painter.setBrush(QBrush(QColor("#FFC629") if is_v_sel else QColor("#FF3366")))
                        painter.setPen(QPen(QColor("#FFFFFF"), 1.5))
                        painter.drawEllipse(vp, 6.0 if is_v_sel else 5.0, 6.0 if is_v_sel else 5.0)
                        painter.setFont(QFont("Consolas", 7, QFont.Weight.Bold))
                        painter.setPen(QColor("#FFC629"))
                        painter.drawText(QPointF(vp.x() + 7, vp.y() - 5), f"v{v_idx}")

        # 4.7 Draw Destructible Block Regions (dashed editor outline + live preview of spawned squares)
        destructible_regions = self.level_data.get("destructibleRegions", [])
        half_sq_screen = (DESTRUCTIBLE_BLOCK_SIZE * 0.5) * scale
        for i, dr in enumerate(destructible_regions):
            pts = dr.get("points", [])
            if len(pts) >= 2:
                is_sel = self.selected_kind == "destructible" and self.selected_index == i
                poly = QPolygonF()
                sum_x = 0.0
                sum_y = 0.0
                for pt in pts:
                    sp = self.to_screen(float(pt.get("x", 0.0)), float(pt.get("y", 0.0)))
                    poly.append(sp)
                    sum_x += sp.x()
                    sum_y += sp.y()

                # Live preview of the exact square tiles that will spawn in-game
                if len(pts) >= 3:
                    blocks = compute_destructible_blocks(pts)
                    painter.setBrush(QBrush(QColor(51, 65, 85, 220)))
                    painter.setPen(QPen(QColor("#94A3B8"), 1.0))
                    for bx, by in blocks:
                        sp_b = self.to_screen(bx, by)
                        sq_rect = QRectF(
                            sp_b.x() - half_sq_screen,
                            sp_b.y() - half_sq_screen,
                            half_sq_screen * 2.0,
                            half_sq_screen * 2.0,
                        )
                        painter.drawRoundedRect(sq_rect, 1.5 * scale, 1.5 * scale)

                # Editor-only dashed polygon outline so designer can edit region bounds
                outline_col = QColor("#FFC629") if is_sel else QColor("#F59E0B")
                outline_col.setAlpha(235 if is_sel else 145)
                painter.setBrush(Qt.BrushStyle.NoBrush)
                painter.setPen(QPen(outline_col, 2.0 if is_sel else 1.3, Qt.PenStyle.DashLine))
                painter.drawPolygon(poly)

                if len(pts) > 0:
                    cx_s = sum_x / len(pts)
                    cy_s = sum_y / len(pts)
                    painter.setFont(QFont("Consolas", 8, QFont.Weight.Bold))
                    painter.setPen(QColor("#FCD34D"))
                    painter.drawText(QPointF(cx_s - 20, cy_s + 4), f"🧱 {dr.get('id', '')}")

                if is_sel:
                    for v_idx, pt in enumerate(pts):
                        vp = self.to_screen(float(pt.get("x", 0.0)), float(pt.get("y", 0.0)))
                        is_v_sel = v_idx == self.selected_region_vertex
                        painter.setBrush(QBrush(QColor("#FFC629") if is_v_sel else QColor("#F59E0B")))
                        painter.setPen(QPen(QColor("#090D16"), 1.5))
                        painter.drawEllipse(vp, 6.0 if is_v_sel else 5.0, 6.0 if is_v_sel else 5.0)
                        painter.setFont(QFont("Consolas", 7, QFont.Weight.Bold))
                        painter.setPen(QColor("#FFC629"))
                        painter.drawText(QPointF(vp.x() + 7, vp.y() - 5), f"v{v_idx}")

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

        # 5. Draw Obstacles (concentric rings: red = repulsor, green = attractor)
        obstacles = self.level_data.get("obstacles", [])
        ring_spacing_px = max(3.0, OBSTACLE_RING_SPACING * scale)
        ring_stroke_px = max(1.0, OBSTACLE_RING_STROKE_WIDTH * scale)
        for i, obs in enumerate(obstacles):
            ox = float(obs.get("x", 0.0))
            oy = float(obs.get("y", 0.0))
            orad = float(obs.get("radius", 13.0))
            is_attr = str(obs.get("type", "rock")).lower() == "attractor"
            sp = self.to_screen(ox, oy)
            srad = orad * scale
            is_sel = self.selected_kind == "obstacle" and self.selected_index == i

            if self.show_avoidance:
                extra = ATTRACTOR_INFLUENCE_RADIUS if is_attr else OBSTACLE_AVOIDANCE_RADIUS
                av_rad = (orad + extra) * scale
                av_col = QColor(34, 197, 94, 80) if is_attr else QColor(244, 63, 94, 65)
                painter.setPen(QPen(av_col, 1.1, Qt.PenStyle.DotLine))
                painter.setBrush(Qt.BrushStyle.NoBrush)
                painter.drawEllipse(sp, av_rad, av_rad)

            painter.setBrush(QBrush(QColor("#0A0A0A")))
            painter.setPen(Qt.PenStyle.NoPen)
            painter.drawEllipse(sp, srad, srad)

            inner_r = max(1.0, srad - ring_stroke_px * 0.5)
            ring_col = QColor(34, 197, 94, 140) if is_attr else QColor(255, 51, 102, 140)
            painter.setBrush(Qt.BrushStyle.NoBrush)
            painter.setPen(QPen(ring_col, ring_stroke_px))
            rr = ring_spacing_px * 0.6
            while rr <= inner_r:
                painter.drawEllipse(sp, rr, rr)
                rr += ring_spacing_px

            border_col = QColor("#FFC629") if is_sel else (QColor(34, 197, 94, 165) if is_attr else QColor(255, 51, 102, 140))
            painter.setPen(QPen(border_col, 2.4 if is_sel else 1.2))
            painter.drawEllipse(sp, srad, srad)

            if self.show_coords_on_nodes:
                painter.setFont(QFont("Consolas", 8))
                painter.setPen(QColor("#86EFAC") if is_attr else QColor("#94A3B8"))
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

            if is_sel:
                painter.setBrush(Qt.BrushStyle.NoBrush)
                painter.setPen(QPen(QColor("#FFC629"), 2.5, Qt.PenStyle.DashLine))
                painter.drawEllipse(sp, srad + 6.0, srad + 6.0)

            painter.setBrush(QBrush(dark_col))
            painter.setPen(QPen(primary_col, 2.5))
            painter.drawEllipse(sp, srad, srad)

            inner_col = QColor(glow_col)
            inner_col.setAlpha(140)
            painter.setBrush(Qt.BrushStyle.NoBrush)
            painter.setPen(QPen(inner_col, 1.2))
            painter.drawEllipse(sp, srad * 0.76, srad * 0.76)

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
