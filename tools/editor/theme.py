# -*- coding: utf-8 -*-
"""
Compact Dark Cyber Qt Stylesheet for the WarGame Level Editor.
"""

DARK_EDITOR_STYLESHEET = """
QMainWindow, QWidget {
    background-color: #0F141C;
    color: #E2E8F0;
    font-family: 'Segoe UI', sans-serif;
    font-size: 11px;
}
QGroupBox {
    border: 1px solid #1E293B;
    border-radius: 6px;
    margin-top: 7px;
    padding-top: 6px;
    font-weight: bold;
    font-size: 11px;
    color: #FFC629;
}
QGroupBox::title {
    subcontrol-origin: margin;
    left: 8px;
    padding: 0 3px;
}
QListWidget, QTreeWidget {
    background-color: #090D16;
    border: 1px solid #1E293B;
    border-radius: 5px;
    padding: 2px;
}
QListWidget::item {
    padding: 3px 6px;
    border-radius: 3px;
}
QTreeWidget::item {
    padding: 2px 4px;
    border-radius: 3px;
}
QListWidget::item:selected, QTreeWidget::item:selected {
    background-color: #1E293B;
    color: #FFC629;
    font-weight: bold;
}
QHeaderView::section {
    background-color: #111827;
    color: #94A3B8;
    border: none;
    border-bottom: 1px solid #1E293B;
    padding: 2px 4px;
    font-weight: bold;
    font-size: 10px;
}
QLineEdit, QSpinBox, QDoubleSpinBox, QComboBox {
    background-color: #090D16;
    border: 1px solid #334155;
    border-radius: 4px;
    padding: 2px 5px;
    min-height: 20px;
    color: #F8FAFC;
}
QCheckBox {
    spacing: 5px;
}
QPushButton {
    background-color: #1E293B;
    border: 1px solid #334155;
    border-radius: 5px;
    padding: 4px 8px;
    font-weight: bold;
    font-size: 11px;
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
    padding: 5px 10px;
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
    spacing: 3px;
    padding: 2px 4px;
}
QStatusBar {
    font-size: 10px;
    color: #94A3B8;
}
"""
