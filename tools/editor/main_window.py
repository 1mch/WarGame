# -*- coding: utf-8 -*-
"""
Compact Main Window of the WarGame Level Editor (Files, Outliner, BattlefieldCanvas, Inspector).
"""

import copy
import json
import re
from pathlib import Path
from typing import List, Optional, Tuple

from PyQt6.QtCore import Qt
from PyQt6.QtGui import QAction, QBrush, QColor, QKeySequence
from PyQt6.QtWidgets import (
    QCheckBox,
    QComboBox,
    QDoubleSpinBox,
    QFrame,
    QGridLayout,
    QGroupBox,
    QHBoxLayout,
    QHeaderView,
    QInputDialog,
    QLabel,
    QLineEdit,
    QListWidget,
    QListWidgetItem,
    QMainWindow,
    QMessageBox,
    QPushButton,
    QScrollArea,
    QSizePolicy,
    QSpinBox,
    QSplitter,
    QStatusBar,
    QToolBar,
    QTreeWidget,
    QTreeWidgetItem,
    QVBoxLayout,
    QWidget,
)

from .canvas import BattlefieldCanvas, compute_destructible_blocks
from .config import (
    BASE_AVOIDANCE_RADIUS,
    DEFAULT_LEVEL_WEIGHT,
    FACTIONS,
    OBSTACLE_AVOIDANCE_RADIUS,
    REGION_ENEMY_SPEED_MULTIPLIER,
    find_levels_dir,
)
from .theme import DARK_EDITOR_STYLESHEET


class LevelEditorWindow(QMainWindow):
    def __init__(self) -> None:
        super().__init__()
        self.levels_dir: Path = find_levels_dir()
        self.current_file: Optional[Path] = None
        self.undo_stack: List[dict] = []
        self.redo_stack: List[dict] = []
        self._updating_ui: bool = False

        self.setWindowTitle("WarGame.io — Level Editor (350 × 600)")
        self.resize(1120, 740)
        self.setStyleSheet(DARK_EDITOR_STYLESHEET)

        self.canvas = BattlefieldCanvas(self)
        self._build_ui()
        self._build_toolbar()

        self.canvas.selectionChanged.connect(self._sync_inspector_from_selection)
        self.canvas.dataModified.connect(self._on_canvas_data_modified)
        self.canvas.cursorMoved.connect(self._on_cursor_moved)

        self.refresh_level_list()
        if self.level_list.count() > 0:
            self.level_list.setCurrentRow(0)

    def _build_toolbar(self) -> None:
        tb = QToolBar("Tools", self)
        tb.setMovable(False)
        self.addToolBar(tb)

        act_save = QAction("💾 Uložiť (Ctrl+S)", self)
        act_save.setShortcut(QKeySequence.StandardKey.Save)
        act_save.triggered.connect(self.save_current_level)
        tb.addAction(act_save)

        tb.addSeparator()

        act_add_base = QAction("➕ Base (B)", self)
        act_add_base.triggered.connect(lambda: self.canvas.add_base_at(0.0, 0.0))
        tb.addAction(act_add_base)

        act_add_obs = QAction("🪨 Obs (O)", self)
        act_add_obs.triggered.connect(lambda: self.canvas.add_obstacle_at(0.0, 0.0))
        tb.addAction(act_add_obs)

        act_add_blk = QAction("🚫 Blocked (R)", self)
        act_add_blk.triggered.connect(lambda: self.canvas.add_blocked_region_at(0.0, 0.0))
        tb.addAction(act_add_blk)

        act_add_dst = QAction("🧱 Blocks (D)", self)
        act_add_dst.triggered.connect(lambda: self.canvas.add_destructible_region_at(0.0, 0.0))
        tb.addAction(act_add_dst)

        act_del = QAction("🗑 Del", self)
        act_del.triggered.connect(self.canvas.delete_selected)
        tb.addAction(act_del)

        tb.addSeparator()

        act_mirror_x = QAction("↔ X", self)
        act_mirror_x.setToolTip("Zrkadliť podľa osi X (-x, y)")
        act_mirror_x.triggered.connect(lambda: self.canvas.mirror_selected(True, False))
        tb.addAction(act_mirror_x)

        act_mirror_y = QAction("↕ Y", self)
        act_mirror_y.setToolTip("Zrkadliť podľa osi Y (x, -y)")
        act_mirror_y.triggered.connect(lambda: self.canvas.mirror_selected(False, True))
        tb.addAction(act_mirror_y)

        act_mirror_xy = QAction("✴ (0,0)", self)
        act_mirror_xy.setToolTip("Zrkadliť podľa stredu (-x, -y)")
        act_mirror_xy.triggered.connect(lambda: self.canvas.mirror_selected(True, True))
        tb.addAction(act_mirror_xy)

        tb.addSeparator()

        act_undo = QAction("↩ Späť", self)
        act_undo.setShortcut(QKeySequence.StandardKey.Undo)
        act_undo.triggered.connect(self.undo)
        tb.addAction(act_undo)

        act_redo = QAction("↪ Vpred", self)
        act_redo.setShortcut(QKeySequence.StandardKey.Redo)
        act_redo.triggered.connect(self.redo)
        tb.addAction(act_redo)

    def _build_ui(self) -> None:
        splitter = QSplitter(Qt.Orientation.Horizontal, self)
        self.setCentralWidget(splitter)

        # --- LEFT PANEL: Compact Vertical Splitter (Top: Level files, Bottom: Outliner) ---
        left_splitter = QSplitter(Qt.Orientation.Vertical)
        left_splitter.setMinimumHeight(200)
        left_splitter.setMinimumWidth(215)
        left_splitter.setSizePolicy(QSizePolicy.Policy.Preferred, QSizePolicy.Policy.Ignored)

        # 1) Level Files Box
        files_widget = QWidget()
        left_layout = QVBoxLayout(files_widget)
        left_layout.setContentsMargins(6, 6, 4, 4)
        left_layout.setSpacing(4)

        lbl_dir = QLabel(f"📂 {self.levels_dir.name}/")
        lbl_dir.setStyleSheet("color: #00D2FF; font-weight: bold;")
        left_layout.addWidget(lbl_dir)

        self.level_list = QListWidget()
        self.level_list.currentItemChanged.connect(self._on_level_selected)
        left_layout.addWidget(self.level_list, 1)

        btn_row1 = QHBoxLayout()
        btn_row1.setSpacing(4)
        btn_new = QPushButton("➕ Nový")
        btn_new.clicked.connect(self.create_new_level)
        btn_dup = QPushButton("📋 Kópia")
        btn_dup.clicked.connect(self.duplicate_current_level)
        btn_save = QPushButton("💾 Uložiť")
        btn_save.setObjectName("primaryBtn")
        btn_save.clicked.connect(self.save_current_level)
        btn_row1.addWidget(btn_new)
        btn_row1.addWidget(btn_dup)
        btn_row1.addWidget(btn_save)
        left_layout.addLayout(btn_row1)

        left_splitter.addWidget(files_widget)

        # 2) Scene Outliner Box
        outliner_widget = QWidget()
        outliner_layout = QVBoxLayout(outliner_widget)
        outliner_layout.setContentsMargins(6, 4, 4, 6)
        outliner_layout.setSpacing(4)

        lbl_outliner = QLabel("🗂 Outliner")
        lbl_outliner.setStyleSheet("color: #FFC629; font-weight: bold;")
        outliner_layout.addWidget(lbl_outliner)

        self.outliner_tree = QTreeWidget()
        self.outliner_tree.setColumnCount(3)
        self.outliner_tree.setHeaderLabels(["ID", "Info", "X, Y"])
        header = self.outliner_tree.header()
        header.setSectionResizeMode(0, QHeaderView.ResizeMode.ResizeToContents)
        header.setSectionResizeMode(1, QHeaderView.ResizeMode.Stretch)
        header.setSectionResizeMode(2, QHeaderView.ResizeMode.ResizeToContents)
        self.outliner_tree.currentItemChanged.connect(self._on_outliner_item_selected)
        outliner_layout.addWidget(self.outliner_tree, 1)

        outliner_btns = QHBoxLayout()
        outliner_btns.setSpacing(3)
        btn_out_base = QPushButton("+Base")
        btn_out_base.clicked.connect(lambda: self.canvas.add_base_at(0.0, 0.0))
        btn_out_obs = QPushButton("+Obs")
        btn_out_obs.clicked.connect(lambda: self.canvas.add_obstacle_at(0.0, 0.0))
        btn_out_blk = QPushButton("+Blk")
        btn_out_blk.clicked.connect(lambda: self.canvas.add_blocked_region_at(0.0, 0.0))
        btn_out_dst = QPushButton("+Dst")
        btn_out_dst.setToolTip("Pridať zničiteľný región štvorčekov")
        btn_out_dst.clicked.connect(lambda: self.canvas.add_destructible_region_at(0.0, 0.0))
        btn_out_del = QPushButton("🗑")
        btn_out_del.setObjectName("dangerBtn")
        btn_out_del.setToolTip("Zmazať vybraný objekt")
        btn_out_del.clicked.connect(self.canvas.delete_selected)
        outliner_btns.addWidget(btn_out_base)
        outliner_btns.addWidget(btn_out_obs)
        outliner_btns.addWidget(btn_out_blk)
        outliner_btns.addWidget(btn_out_dst)
        outliner_btns.addWidget(btn_out_del)
        outliner_layout.addLayout(outliner_btns)

        left_splitter.addWidget(outliner_widget)
        left_splitter.setSizes([260, 420])

        splitter.addWidget(left_splitter)

        # --- CENTER PANEL: Interactive Battlefield Canvas ---
        splitter.addWidget(self.canvas)

        # --- RIGHT PANEL: Compact Scrollable Inspector ---
        right_widget = QWidget()
        right_layout = QVBoxLayout(right_widget)
        right_layout.setContentsMargins(4, 6, 6, 6)
        right_layout.setSpacing(5)

        # 1. Level Metadata Group (compact 1-row grid)
        grp_meta = QGroupBox("Level")
        meta_grid = QGridLayout(grp_meta)
        meta_grid.setContentsMargins(6, 6, 6, 6)
        meta_grid.setSpacing(4)

        self.ed_level_name = QLineEdit()
        self.ed_level_name.textEdited.connect(self._on_level_name_edited)
        self.spn_level_weight = QSpinBox()
        self.spn_level_weight.setRange(0, 10000)
        self.spn_level_weight.setSingleStep(10)
        self.spn_level_weight.setValue(DEFAULT_LEVEL_WEIGHT)
        self.spn_level_weight.setFixedWidth(64)
        self.spn_level_weight.valueChanged.connect(self._on_level_weight_edited)

        meta_grid.addWidget(QLabel("Názov:"), 0, 0)
        meta_grid.addWidget(self.ed_level_name, 0, 1)
        meta_grid.addWidget(QLabel("Váha:"), 0, 2)
        meta_grid.addWidget(self.spn_level_weight, 0, 3)
        right_layout.addWidget(grp_meta)

        # 2. Grid & View Options Group (compact 2x2 grid)
        grp_view = QGroupBox("Zobrazenie & Snap")
        view_grid = QGridLayout(grp_view)
        view_grid.setContentsMargins(6, 6, 6, 6)
        view_grid.setSpacing(4)

        snap_box = QHBoxLayout()
        snap_box.setSpacing(3)
        self.chk_snap = QCheckBox("Snap:")
        self.chk_snap.setChecked(True)
        self.chk_snap.toggled.connect(self._on_view_options_changed)
        self.spn_snap = QDoubleSpinBox()
        self.spn_snap.setRange(1.0, 50.0)
        self.spn_snap.setSingleStep(5.0)
        self.spn_snap.setDecimals(0)
        self.spn_snap.setValue(5.0)
        self.spn_snap.setFixedWidth(48)
        self.spn_snap.valueChanged.connect(self._on_view_options_changed)
        snap_box.addWidget(self.chk_snap)
        snap_box.addWidget(self.spn_snap)
        snap_box.addStretch(1)

        self.chk_avoidance = QCheckBox(f"Avoid ({BASE_AVOIDANCE_RADIUS:g}/{OBSTACLE_AVOIDANCE_RADIUS:g})")
        self.chk_avoidance.toggled.connect(self._on_view_options_changed)
        self.chk_hud = QCheckBox("HUD zóna")
        self.chk_hud.setChecked(True)
        self.chk_hud.toggled.connect(self._on_view_options_changed)
        self.chk_coords = QCheckBox("ID & (X,Y)")
        self.chk_coords.setChecked(True)
        self.chk_coords.toggled.connect(self._on_view_options_changed)

        view_grid.addLayout(snap_box, 0, 0)
        view_grid.addWidget(self.chk_avoidance, 0, 1)
        view_grid.addWidget(self.chk_hud, 1, 0)
        view_grid.addWidget(self.chk_coords, 1, 1)
        right_layout.addWidget(grp_view)

        # 3. Base Inspector Group (compact paired grid)
        self.grp_base = QGroupBox("Základňa (Base)")
        base_vbox = QVBoxLayout(self.grp_base)
        base_vbox.setContentsMargins(6, 6, 6, 6)
        base_vbox.setSpacing(5)

        base_grid = QGridLayout()
        base_grid.setSpacing(4)

        self.ed_base_id = QLineEdit()
        self.ed_base_id.textEdited.connect(self._apply_inspector_to_selected)
        self.cmb_base_type = QComboBox()
        self.cmb_base_type.addItems(["small", "medium", "large"])
        self.cmb_base_type.currentTextChanged.connect(self._apply_inspector_to_selected)

        self.spn_base_x = QDoubleSpinBox()
        self.spn_base_x.setRange(-1000.0, 1000.0)
        self.spn_base_x.setDecimals(1)
        self.spn_base_x.setSingleStep(5.0)
        self.spn_base_x.valueChanged.connect(self._apply_inspector_to_selected)

        self.spn_base_y = QDoubleSpinBox()
        self.spn_base_y.setRange(-1000.0, 1000.0)
        self.spn_base_y.setDecimals(1)
        self.spn_base_y.setSingleStep(5.0)
        self.spn_base_y.valueChanged.connect(self._apply_inspector_to_selected)

        self.cmb_base_owner = QComboBox()
        for owner_id, (label, _, _, _) in sorted(FACTIONS.items()):
            self.cmb_base_owner.addItem(label, owner_id)
        self.cmb_base_owner.currentIndexChanged.connect(self._apply_inspector_to_selected)

        self.spn_base_units = QSpinBox()
        self.spn_base_units.setRange(0, 500)
        self.spn_base_units.setSingleStep(1)
        self.spn_base_units.setFixedWidth(60)
        self.spn_base_units.valueChanged.connect(self._apply_inspector_to_selected)

        base_grid.addWidget(QLabel("ID:"), 0, 0)
        base_grid.addWidget(self.ed_base_id, 0, 1)
        base_grid.addWidget(QLabel("Typ:"), 0, 2)
        base_grid.addWidget(self.cmb_base_type, 0, 3)

        base_grid.addWidget(QLabel("X:"), 1, 0)
        base_grid.addWidget(self.spn_base_x, 1, 1)
        base_grid.addWidget(QLabel("Y:"), 1, 2)
        base_grid.addWidget(self.spn_base_y, 1, 3)

        base_grid.addWidget(QLabel("Frakcia:"), 2, 0)
        base_grid.addWidget(self.cmb_base_owner, 2, 1, 1, 2)
        units_row = QHBoxLayout()
        units_row.setSpacing(3)
        units_row.addWidget(QLabel("U:"))
        units_row.addWidget(self.spn_base_units)
        base_grid.addLayout(units_row, 2, 3)

        base_vbox.addLayout(base_grid)

        # --- Sub-box: Region (N-gon) for Selected Base ---
        grp_reg = QGroupBox(f"Región ({REGION_ENEMY_SPEED_MULTIPLIER:g}x spomalenie)")
        reg_layout = QVBoxLayout(grp_reg)
        reg_layout.setContentsMargins(6, 6, 6, 6)
        reg_layout.setSpacing(4)

        ngon_row = QHBoxLayout()
        ngon_row.setSpacing(3)
        ngon_row.addWidget(QLabel("N:"))
        self.spn_ngon_sides = QSpinBox()
        self.spn_ngon_sides.setRange(3, 24)
        self.spn_ngon_sides.setValue(6)
        self.spn_ngon_sides.setFixedWidth(44)
        ngon_row.addWidget(self.spn_ngon_sides)

        ngon_row.addWidget(QLabel("R:"))
        self.spn_ngon_radius = QDoubleSpinBox()
        self.spn_ngon_radius.setRange(20.0, 220.0)
        self.spn_ngon_radius.setDecimals(0)
        self.spn_ngon_radius.setSingleStep(5.0)
        self.spn_ngon_radius.setValue(60.0)
        self.spn_ngon_radius.setFixedWidth(50)
        ngon_row.addWidget(self.spn_ngon_radius)

        btn_gen_ngon = QPushButton("🔷 N-uholník")
        btn_gen_ngon.clicked.connect(
            lambda: self.canvas.generate_ngon_region(
                self.spn_ngon_sides.value(), self.spn_ngon_radius.value()
            )
        )
        ngon_row.addWidget(btn_gen_ngon, 1)

        btn_clear_reg = QPushButton("🗑")
        btn_clear_reg.setToolTip("Vymazať región základne")
        btn_clear_reg.setFixedWidth(28)
        btn_clear_reg.clicked.connect(self.canvas.clear_selected_base_region)
        ngon_row.addWidget(btn_clear_reg)
        reg_layout.addLayout(ngon_row)

        reg_opts = QHBoxLayout()
        reg_opts.setSpacing(4)
        self.btn_edit_region_pts = QPushButton("✏️ Klik = vrchol")
        self.btn_edit_region_pts.setCheckable(True)
        self.btn_edit_region_pts.toggled.connect(self._on_region_edit_toggled)
        self.chk_move_reg = QCheckBox("Posúvať s base")
        self.chk_move_reg.setChecked(True)
        self.chk_move_reg.toggled.connect(self._on_view_options_changed)
        self.lbl_reg_info = QLabel("0b")
        self.lbl_reg_info.setStyleSheet("color: #38BDF8; font-weight: bold;")
        reg_opts.addWidget(self.btn_edit_region_pts)
        reg_opts.addWidget(self.chk_move_reg)
        reg_opts.addStretch(1)
        reg_opts.addWidget(self.lbl_reg_info)
        reg_layout.addLayout(reg_opts)

        base_vbox.addWidget(grp_reg)
        right_layout.addWidget(self.grp_base)

        # 4. Obstacle Inspector Group (compact 2-row grid)
        self.grp_obs = QGroupBox("Prekážka (Obstacle)")
        obs_grid = QGridLayout(self.grp_obs)
        obs_grid.setContentsMargins(6, 6, 6, 6)
        obs_grid.setSpacing(4)

        self.ed_obs_id = QLineEdit()
        self.ed_obs_id.textEdited.connect(self._apply_inspector_to_selected)
        self.cmb_obs_type = QComboBox()
        self.cmb_obs_type.addItem("Odpudzuje (Červená)", "rock")
        self.cmb_obs_type.addItem("Priťahuje (Zelená)", "attractor")
        self.cmb_obs_type.currentIndexChanged.connect(self._apply_inspector_to_selected)
        self.spn_obs_radius = QDoubleSpinBox()
        self.spn_obs_radius.setRange(6.0, 120.0)
        self.spn_obs_radius.setDecimals(1)
        self.spn_obs_radius.setSingleStep(1.0)
        self.spn_obs_radius.valueChanged.connect(self._apply_inspector_to_selected)

        self.spn_obs_x = QDoubleSpinBox()
        self.spn_obs_x.setRange(-1000.0, 1000.0)
        self.spn_obs_x.setDecimals(1)
        self.spn_obs_x.setSingleStep(5.0)
        self.spn_obs_x.valueChanged.connect(self._apply_inspector_to_selected)

        self.spn_obs_y = QDoubleSpinBox()
        self.spn_obs_y.setRange(-1000.0, 1000.0)
        self.spn_obs_y.setDecimals(1)
        self.spn_obs_y.setSingleStep(5.0)
        self.spn_obs_y.valueChanged.connect(self._apply_inspector_to_selected)

        obs_grid.addWidget(QLabel("ID:"), 0, 0)
        obs_grid.addWidget(self.ed_obs_id, 0, 1)
        obs_grid.addWidget(QLabel("R:"), 0, 2)
        obs_grid.addWidget(self.spn_obs_radius, 0, 3)

        obs_grid.addWidget(QLabel("Typ:"), 1, 0)
        obs_grid.addWidget(self.cmb_obs_type, 1, 1, 1, 3)

        obs_grid.addWidget(QLabel("X:"), 2, 0)
        obs_grid.addWidget(self.spn_obs_x, 2, 1)
        obs_grid.addWidget(QLabel("Y:"), 2, 2)
        obs_grid.addWidget(self.spn_obs_y, 2, 3)
        right_layout.addWidget(self.grp_obs)

        # 4.5 Blocked Region Inspector Group (compact 2-row layout)
        self.grp_blocked = QGroupBox("Zakázaný Región (Nepriechodný)")
        blk_vbox = QVBoxLayout(self.grp_blocked)
        blk_vbox.setContentsMargins(6, 6, 6, 6)
        blk_vbox.setSpacing(4)

        blk_top = QHBoxLayout()
        blk_top.setSpacing(4)
        blk_top.addWidget(QLabel("ID:"))
        self.ed_blk_id = QLineEdit()
        self.ed_blk_id.textEdited.connect(self._apply_inspector_to_selected)
        blk_top.addWidget(self.ed_blk_id, 1)
        self.lbl_blk_info = QLabel("0b")
        self.lbl_blk_info.setStyleSheet("color: #FDA4AF; font-weight: bold;")
        blk_top.addWidget(self.lbl_blk_info)
        blk_vbox.addLayout(blk_top)

        blk_ngon_row = QHBoxLayout()
        blk_ngon_row.setSpacing(3)
        blk_ngon_row.addWidget(QLabel("N:"))
        self.spn_blk_sides = QSpinBox()
        self.spn_blk_sides.setRange(3, 24)
        self.spn_blk_sides.setValue(4)
        self.spn_blk_sides.setFixedWidth(44)
        blk_ngon_row.addWidget(self.spn_blk_sides)

        blk_ngon_row.addWidget(QLabel("R:"))
        self.spn_blk_radius = QDoubleSpinBox()
        self.spn_blk_radius.setRange(15.0, 300.0)
        self.spn_blk_radius.setDecimals(0)
        self.spn_blk_radius.setSingleStep(5.0)
        self.spn_blk_radius.setValue(50.0)
        self.spn_blk_radius.setFixedWidth(50)
        blk_ngon_row.addWidget(self.spn_blk_radius)

        btn_blk_ngon = QPushButton("🔷 N-uholník")
        btn_blk_ngon.clicked.connect(
            lambda: self.canvas.generate_ngon_region(
                self.spn_blk_sides.value(), self.spn_blk_radius.value()
            )
        )
        blk_ngon_row.addWidget(btn_blk_ngon, 1)
        blk_vbox.addLayout(blk_ngon_row)

        self.btn_edit_blk_pts = QPushButton("✏️ Pridávať vrcholy klikom do mapy")
        self.btn_edit_blk_pts.setCheckable(True)
        self.btn_edit_blk_pts.toggled.connect(self._on_region_edit_toggled)
        blk_vbox.addWidget(self.btn_edit_blk_pts)

        right_layout.addWidget(self.grp_blocked)

        # 4.6 Destructible Block Region Inspector Group (compact layout)
        self.grp_destructible = QGroupBox("Zničiteľný Región (Štvorčeky)")
        dst_vbox = QVBoxLayout(self.grp_destructible)
        dst_vbox.setContentsMargins(6, 6, 6, 6)
        dst_vbox.setSpacing(4)

        dst_top = QHBoxLayout()
        dst_top.setSpacing(4)
        dst_top.addWidget(QLabel("ID:"))
        self.ed_dst_id = QLineEdit()
        self.ed_dst_id.textEdited.connect(self._apply_inspector_to_selected)
        dst_top.addWidget(self.ed_dst_id, 1)
        self.lbl_dst_info = QLabel("0b • 0☐")
        self.lbl_dst_info.setStyleSheet("color: #FCD34D; font-weight: bold;")
        dst_top.addWidget(self.lbl_dst_info)
        dst_vbox.addLayout(dst_top)

        dst_ngon_row = QHBoxLayout()
        dst_ngon_row.setSpacing(3)
        dst_ngon_row.addWidget(QLabel("N:"))
        self.spn_dst_sides = QSpinBox()
        self.spn_dst_sides.setRange(3, 24)
        self.spn_dst_sides.setValue(4)
        self.spn_dst_sides.setFixedWidth(44)
        dst_ngon_row.addWidget(self.spn_dst_sides)

        dst_ngon_row.addWidget(QLabel("R:"))
        self.spn_dst_radius = QDoubleSpinBox()
        self.spn_dst_radius.setRange(15.0, 300.0)
        self.spn_dst_radius.setDecimals(0)
        self.spn_dst_radius.setSingleStep(5.0)
        self.spn_dst_radius.setValue(50.0)
        self.spn_dst_radius.setFixedWidth(50)
        dst_ngon_row.addWidget(self.spn_dst_radius)

        btn_dst_ngon = QPushButton("🔷 N-uholník")
        btn_dst_ngon.clicked.connect(
            lambda: self.canvas.generate_ngon_region(
                self.spn_dst_sides.value(), self.spn_dst_radius.value()
            )
        )
        dst_ngon_row.addWidget(btn_dst_ngon, 1)
        dst_vbox.addLayout(dst_ngon_row)

        self.btn_edit_dst_pts = QPushButton("✏️ Pridávať vrcholy klikom do mapy")
        self.btn_edit_dst_pts.setCheckable(True)
        self.btn_edit_dst_pts.toggled.connect(self._on_region_edit_toggled)
        dst_vbox.addWidget(self.btn_edit_dst_pts)

        right_layout.addWidget(self.grp_destructible)

        # 5. Symmetry & Delete Row (single compact row)
        grp_actions = QGroupBox("Akcie")
        act_row = QHBoxLayout(grp_actions)
        act_row.setContentsMargins(6, 6, 6, 6)
        act_row.setSpacing(4)

        btn_mx = QPushButton("↔ X")
        btn_mx.setToolTip("Zrkadliť X (-x, y)")
        btn_mx.clicked.connect(lambda: self.canvas.mirror_selected(True, False))
        btn_my = QPushButton("↕ Y")
        btn_my.setToolTip("Zrkadliť Y (x, -y)")
        btn_my.clicked.connect(lambda: self.canvas.mirror_selected(False, True))
        btn_mxy = QPushButton("✴ 0,0")
        btn_mxy.setToolTip("Zrkadliť stred (-x, -y)")
        btn_mxy.clicked.connect(lambda: self.canvas.mirror_selected(True, True))
        btn_delete_sel = QPushButton("🗑 Del")
        btn_delete_sel.setObjectName("dangerBtn")
        btn_delete_sel.clicked.connect(self.canvas.delete_selected)

        act_row.addWidget(btn_mx)
        act_row.addWidget(btn_my)
        act_row.addWidget(btn_mxy)
        act_row.addWidget(btn_delete_sel)
        right_layout.addWidget(grp_actions)

        right_layout.addStretch(1)

        help_lbl = QLabel("Tip: B=Base, O=Obs, R=Blocked, D=Blocks, Pravý klik na vrchol=Zmaž vrchol.")
        help_lbl.setStyleSheet("color: #64748B; font-size: 10px;")
        help_lbl.setWordWrap(True)
        right_layout.addWidget(help_lbl)

        right_scroll = QScrollArea()
        right_scroll.setWidgetResizable(True)
        right_scroll.setFrameShape(QFrame.Shape.NoFrame)
        right_scroll.setHorizontalScrollBarPolicy(Qt.ScrollBarPolicy.ScrollBarAlwaysOff)
        right_scroll.setMinimumWidth(280)
        right_scroll.setMinimumHeight(200)
        right_scroll.setSizePolicy(QSizePolicy.Policy.Preferred, QSizePolicy.Policy.Ignored)
        right_scroll.setWidget(right_widget)

        splitter.addWidget(right_scroll)
        splitter.setStretchFactor(0, 0)
        splitter.setStretchFactor(1, 1)
        splitter.setStretchFactor(2, 0)
        splitter.setSizes([235, 585, 300])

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
            item = QListWidgetItem(f"{f.stem}: {title} [w:{w}]")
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
            self.status_bar.showMessage(f"Načítaný: {path.name}", 3000)
        except Exception as e:
            QMessageBox.critical(self, "Chyba načítania", f"Nepodarilo sa načítať {path}:\n{e}")

    def save_current_level(self) -> None:
        if self.current_file is None:
            return
        try:
            formatted = json.dumps(self.canvas.level_data, indent=2, ensure_ascii=False) + "\n"
            self.current_file.write_text(formatted, encoding="utf-8")
            self.status_bar.showMessage(f"✅ Uložené: {self.current_file.name}", 3000)
            cur_item = self.level_list.currentItem()
            if cur_item is not None:
                w = int(self.canvas.level_data.get("weight", DEFAULT_LEVEL_WEIGHT))
                cur_item.setText(f"{self.current_file.stem}: {self.canvas.level_data.get('name', '')} [w:{w}]")
        except Exception as e:
            QMessageBox.critical(self, "Chyba uloženia", f"Nepodarilo sa uložiť {self.current_file}:\n{e}")

    def _next_available_level_path(self) -> Path:
        idx = 1
        while (self.levels_dir / f"level{idx}.json").exists():
            idx += 1
        return self.levels_dir / f"level{idx}.json"

    def create_new_level(self) -> None:
        name, ok = QInputDialog.getText(self, "Nový Level", "Zadaj názov levelu:")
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

    # --- Outliner Tree Management ---
    def _refresh_outliner(self) -> None:
        if not hasattr(self, "outliner_tree"):
            return
        self.outliner_tree.blockSignals(True)
        self.outliner_tree.clear()

        bases = self.canvas.level_data.get("bases", [])
        obstacles = self.canvas.level_data.get("obstacles", [])
        blocked_regions = self.canvas.level_data.get("blockedRegions", [])
        destructible_regions = self.canvas.level_data.get("destructibleRegions", [])

        # 1. Bases Root
        bases_root = QTreeWidgetItem(self.outliner_tree, [f"🏰 Bases ({len(bases)})", "", ""])
        bases_root.setForeground(0, QBrush(QColor("#FFC629")))
        bases_root.setExpanded(True)

        item_to_select: Optional[QTreeWidgetItem] = None

        for i, b in enumerate(bases):
            bid = str(b.get("id", f"b{i+1}"))
            bx = float(b.get("x", 0.0))
            by = float(b.get("y", 0.0))
            owner = int(b.get("ownerId", 0))
            units = int(b.get("initialUnits", 10))
            btype = str(b.get("type", "medium")).lower()
            _, primary_hex, _, _ = FACTIONS.get(owner, FACTIONS[0])

            b_item = QTreeWidgetItem(
                bases_root,
                [bid, f"F{owner}•{btype[0].upper()}•{units}u", f"{bx:.0f},{by:.0f}"],
            )
            b_item.setForeground(0, QBrush(QColor(primary_hex)))
            b_item.setForeground(1, QBrush(QColor("#CBD5E1")))
            b_item.setForeground(2, QBrush(QColor("#94A3B8")))
            b_item.setData(0, Qt.ItemDataRole.UserRole, ("base", i, -1))

            if self.canvas.selected_kind == "base" and self.canvas.selected_index == i and self.canvas.selected_region_vertex < 0:
                item_to_select = b_item

            reg = b.get("region", [])
            if reg:
                reg_node = QTreeWidgetItem(b_item, ["🔷 Reg", f"{len(reg)}b", ""])
                reg_node.setForeground(0, QBrush(QColor("#38BDF8")))
                reg_node.setData(0, Qt.ItemDataRole.UserRole, ("base", i, -1))
                reg_node.setExpanded(self.canvas.selected_kind == "base" and self.canvas.selected_index == i)

                for v_idx, pt in enumerate(reg):
                    vx = float(pt.get("x", 0.0))
                    vy = float(pt.get("y", 0.0))
                    v_item = QTreeWidgetItem(reg_node, [f"v{v_idx}", "", f"{vx:.0f},{vy:.0f}"])
                    v_item.setForeground(0, QBrush(QColor("#38BDF8")))
                    v_item.setForeground(2, QBrush(QColor("#94A3B8")))
                    v_item.setData(0, Qt.ItemDataRole.UserRole, ("region_vertex", i, v_idx))
                    if (
                        self.canvas.selected_kind == "base"
                        and self.canvas.selected_index == i
                        and self.canvas.selected_region_vertex == v_idx
                    ):
                        item_to_select = v_item
                        b_item.setExpanded(True)
                        reg_node.setExpanded(True)

        # 2. Obstacles Root
        obs_root = QTreeWidgetItem(self.outliner_tree, [f"🪨 Obs ({len(obstacles)})", "", ""])
        obs_root.setForeground(0, QBrush(QColor("#94A3B8")))
        obs_root.setExpanded(True)

        for i, o in enumerate(obstacles):
            oid = str(o.get("id", f"obs{i+1}"))
            ox = float(o.get("x", 0.0))
            oy = float(o.get("y", 0.0))
            orad = float(o.get("radius", 13.0))

            o_item = QTreeWidgetItem(obs_root, [oid, f"r={orad:g}", f"{ox:.0f},{oy:.0f}"])
            o_item.setForeground(0, QBrush(QColor("#E2E8F0")))
            o_item.setForeground(1, QBrush(QColor("#94A3B8")))
            o_item.setForeground(2, QBrush(QColor("#64748B")))
            o_item.setData(0, Qt.ItemDataRole.UserRole, ("obstacle", i, -1))

            if self.canvas.selected_kind == "obstacle" and self.canvas.selected_index == i:
                item_to_select = o_item

        # 3. Blocked Regions Root
        blk_root = QTreeWidgetItem(self.outliner_tree, [f"🚫 Blocked ({len(blocked_regions)})", "", ""])
        blk_root.setForeground(0, QBrush(QColor("#FF3366")))
        blk_root.setExpanded(True)

        for i, br in enumerate(blocked_regions):
            brid = str(br.get("id", f"blk{i+1}"))
            pts = br.get("points", [])
            cx_str = ""
            if pts:
                avg_x = sum(float(p.get("x", 0.0)) for p in pts) / len(pts)
                avg_y = sum(float(p.get("y", 0.0)) for p in pts) / len(pts)
                cx_str = f"{avg_x:.0f},{avg_y:.0f}"

            br_item = QTreeWidgetItem(blk_root, [brid, f"{len(pts)}b", cx_str])
            br_item.setForeground(0, QBrush(QColor("#FB7185")))
            br_item.setForeground(1, QBrush(QColor("#CBD5E1")))
            br_item.setForeground(2, QBrush(QColor("#94A3B8")))
            br_item.setData(0, Qt.ItemDataRole.UserRole, ("blocked", i, -1))

            if self.canvas.selected_kind == "blocked" and self.canvas.selected_index == i and self.canvas.selected_region_vertex < 0:
                item_to_select = br_item

            for v_idx, pt in enumerate(pts):
                vx = float(pt.get("x", 0.0))
                vy = float(pt.get("y", 0.0))
                v_item = QTreeWidgetItem(br_item, [f"v{v_idx}", "", f"{vx:.0f},{vy:.0f}"])
                v_item.setForeground(0, QBrush(QColor("#FDA4AF")))
                v_item.setForeground(2, QBrush(QColor("#94A3B8")))
                v_item.setData(0, Qt.ItemDataRole.UserRole, ("blocked_vertex", i, v_idx))
                if (
                    self.canvas.selected_kind == "blocked"
                    and self.canvas.selected_index == i
                    and self.canvas.selected_region_vertex == v_idx
                ):
                    item_to_select = v_item
                    br_item.setExpanded(True)

        # 4. Destructible Block Regions Root
        dst_root = QTreeWidgetItem(self.outliner_tree, [f"🧱 Blocks ({len(destructible_regions)})", "", ""])
        dst_root.setForeground(0, QBrush(QColor("#F59E0B")))
        dst_root.setExpanded(True)

        for i, dr in enumerate(destructible_regions):
            drid = str(dr.get("id", f"dst{i+1}"))
            pts = dr.get("points", [])
            tile_cnt = len(compute_destructible_blocks(pts))
            cx_str = ""
            if pts:
                avg_x = sum(float(p.get("x", 0.0)) for p in pts) / len(pts)
                avg_y = sum(float(p.get("y", 0.0)) for p in pts) / len(pts)
                cx_str = f"{avg_x:.0f},{avg_y:.0f}"

            dr_item = QTreeWidgetItem(dst_root, [drid, f"{len(pts)}b•{tile_cnt}☐", cx_str])
            dr_item.setForeground(0, QBrush(QColor("#FCD34D")))
            dr_item.setForeground(1, QBrush(QColor("#CBD5E1")))
            dr_item.setForeground(2, QBrush(QColor("#94A3B8")))
            dr_item.setData(0, Qt.ItemDataRole.UserRole, ("destructible", i, -1))

            if self.canvas.selected_kind == "destructible" and self.canvas.selected_index == i and self.canvas.selected_region_vertex < 0:
                item_to_select = dr_item

            for v_idx, pt in enumerate(pts):
                vx = float(pt.get("x", 0.0))
                vy = float(pt.get("y", 0.0))
                v_item = QTreeWidgetItem(dr_item, [f"v{v_idx}", "", f"{vx:.0f},{vy:.0f}"])
                v_item.setForeground(0, QBrush(QColor("#FDE68A")))
                v_item.setForeground(2, QBrush(QColor("#94A3B8")))
                v_item.setData(0, Qt.ItemDataRole.UserRole, ("destructible_vertex", i, v_idx))
                if (
                    self.canvas.selected_kind == "destructible"
                    and self.canvas.selected_index == i
                    and self.canvas.selected_region_vertex == v_idx
                ):
                    item_to_select = v_item
                    dr_item.setExpanded(True)

        if item_to_select is not None:
            self.outliner_tree.setCurrentItem(item_to_select)

        self.outliner_tree.blockSignals(False)

    def _on_outliner_item_selected(
        self, current: Optional[QTreeWidgetItem], previous: Optional[QTreeWidgetItem]
    ) -> None:
        if current is None or self._updating_ui:
            return
        role_data = current.data(0, Qt.ItemDataRole.UserRole)
        if not role_data:
            return
        kind, idx, v_idx = role_data
        if kind == "base":
            self.canvas.selected_kind = "base"
            self.canvas.selected_index = int(idx)
            self.canvas.selected_region_vertex = -1
        elif kind == "region_vertex":
            self.canvas.selected_kind = "base"
            self.canvas.selected_index = int(idx)
            self.canvas.selected_region_vertex = int(v_idx)
        elif kind == "obstacle":
            self.canvas.selected_kind = "obstacle"
            self.canvas.selected_index = int(idx)
            self.canvas.selected_region_vertex = -1
        elif kind == "blocked":
            self.canvas.selected_kind = "blocked"
            self.canvas.selected_index = int(idx)
            self.canvas.selected_region_vertex = -1
        elif kind == "blocked_vertex":
            self.canvas.selected_kind = "blocked"
            self.canvas.selected_index = int(idx)
            self.canvas.selected_region_vertex = int(v_idx)
        elif kind == "destructible":
            self.canvas.selected_kind = "destructible"
            self.canvas.selected_index = int(idx)
            self.canvas.selected_region_vertex = -1
        elif kind == "destructible_vertex":
            self.canvas.selected_kind = "destructible"
            self.canvas.selected_index = int(idx)
            self.canvas.selected_region_vertex = int(v_idx)
        self._sync_inspector_from_selection(refresh_outliner=False)
        self.canvas.update()

    # --- UI Sync callbacks ---
    def _update_header_fields(self) -> None:
        self._updating_ui = True
        self.ed_level_name.setText(str(self.canvas.level_data.get("name", "")))
        self.spn_level_weight.setValue(int(self.canvas.level_data.get("weight", DEFAULT_LEVEL_WEIGHT)))
        self._updating_ui = False
        self._refresh_outliner()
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
        for btn in (self.btn_edit_region_pts, self.btn_edit_blk_pts, self.btn_edit_dst_pts):
            if btn.isChecked() != checked:
                btn.blockSignals(True)
                btn.setChecked(checked)
                btn.blockSignals(False)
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
        mode_str = " [KLIK = PRIDAJ VRCHOL]" if self.canvas.region_edit_mode else ""
        self.status_bar.showMessage(f"{fname}  |  X: {lx:+.1f}  Y: {ly:+.1f}  |  Grid: 50b{mode_str}")

    def _on_canvas_data_modified(self) -> None:
        self._update_header_fields()
        self._sync_inspector_from_selection()

    def _sync_inspector_from_selection(self, refresh_outliner: bool = True) -> None:
        self._updating_ui = True
        item = self.canvas.get_selected_item()
        if self.canvas.selected_kind == "base" and item is not None:
            self.grp_base.setVisible(True)
            self.grp_obs.setVisible(False)
            self.grp_blocked.setVisible(False)
            self.grp_destructible.setVisible(False)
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
            self.lbl_reg_info.setText(f"{len(reg)}b")
        elif self.canvas.selected_kind == "obstacle" and item is not None:
            self.grp_base.setVisible(False)
            self.grp_obs.setVisible(True)
            self.grp_blocked.setVisible(False)
            self.grp_destructible.setVisible(False)
            self.ed_obs_id.setText(str(item.get("id", "")))
            obs_type = "attractor" if str(item.get("type", "rock")).lower() == "attractor" else "rock"
            t_idx = self.cmb_obs_type.findData(obs_type)
            if t_idx >= 0:
                self.cmb_obs_type.setCurrentIndex(t_idx)
            self.spn_obs_x.setValue(float(item.get("x", 0.0)))
            self.spn_obs_y.setValue(float(item.get("y", 0.0)))
            self.spn_obs_radius.setValue(float(item.get("radius", 13.0)))
        elif self.canvas.selected_kind == "blocked" and item is not None:
            self.grp_base.setVisible(False)
            self.grp_obs.setVisible(False)
            self.grp_blocked.setVisible(True)
            self.grp_destructible.setVisible(False)
            self.ed_blk_id.setText(str(item.get("id", "")))
            pts = item.get("points", [])
            self.lbl_blk_info.setText(f"{len(pts)}b")
        elif self.canvas.selected_kind == "destructible" and item is not None:
            self.grp_base.setVisible(False)
            self.grp_obs.setVisible(False)
            self.grp_blocked.setVisible(False)
            self.grp_destructible.setVisible(True)
            self.ed_dst_id.setText(str(item.get("id", "")))
            pts = item.get("points", [])
            tile_cnt = len(compute_destructible_blocks(pts))
            self.lbl_dst_info.setText(f"{len(pts)}b • {tile_cnt}☐")
        else:
            self.grp_base.setVisible(False)
            self.grp_obs.setVisible(False)
            self.grp_blocked.setVisible(False)
            self.grp_destructible.setVisible(False)
        self._updating_ui = False
        if refresh_outliner:
            self._refresh_outliner()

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
            item["type"] = str(self.cmb_obs_type.currentData() or "rock")
            item["x"] = round(self.spn_obs_x.value(), 1)
            item["y"] = round(self.spn_obs_y.value(), 1)
            item["radius"] = round(self.spn_obs_radius.value(), 1)
        elif self.canvas.selected_kind == "blocked":
            item["id"] = self.ed_blk_id.text().strip() or "blk"
        elif self.canvas.selected_kind == "destructible":
            item["id"] = self.ed_dst_id.text().strip() or "dst"
        self._refresh_outliner()
        self.canvas.update()
