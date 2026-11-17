#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
WarGame Tactical Level Editor — Entry Point
-------------------------------------------
Run via:
  python tools/level_editor.py
or double-click:
  tools/run_editor.bat
"""

import sys
from pathlib import Path

_TOOLS_DIR = str(Path(__file__).resolve().parent)
if _TOOLS_DIR not in sys.path:
    sys.path.insert(0, _TOOLS_DIR)

from PyQt6.QtWidgets import QApplication

from editor.canvas import BattlefieldCanvas
from editor.config import (
    BASE_AVOIDANCE_RADIUS,
    BASE_MAX_UNITS,
    BASE_RADII,
    DEFAULT_LEVEL_WEIGHT,
    FACTIONS,
    GRID_DIVISIONS_X,
    GRID_STEP,
    LOGICAL_HALF_HEIGHT,
    LOGICAL_HALF_WIDTH,
    LOGICAL_HEIGHT,
    LOGICAL_WIDTH,
    OBSTACLE_AVOIDANCE_RADIUS,
    REGION_ENEMY_SPEED_MULTIPLIER,
)
from editor.main_window import LevelEditorWindow


def main() -> None:
    app = QApplication(sys.argv)
    win = LevelEditorWindow()
    win.show()
    sys.exit(app.exec())


if __name__ == "__main__":
    main()
