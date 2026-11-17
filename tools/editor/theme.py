# -*- coding: utf-8 -*-
"""
Dark Cyber Qt Stylesheet for the WarGame Level Editor.
"""

DARK_EDITOR_STYLESHEET = """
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
QListWidget, QTreeWidget {
    background-color: #090D16;
    border: 1px solid #1E293B;
    border-radius: 6px;
    padding: 4px;
}
QListWidget::item {
    padding: 7px 8px;
    border-radius: 4px;
}
QTreeWidget::item {
    padding: 4px 6px;
    border-radius: 4px;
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
    padding: 4px 6px;
    font-weight: bold;
    font-size: 11px;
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

