#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
WarGame.io — Modern Web Level Editor Server
-------------------------------------------
Lightweight zero-dependency Python HTTP server that serves the modern HTML5/Canvas
Level Editor UI and reads/writes directly to app/src/main/assets/levels/level*.json
while syncing gameplay constants live from GameConfig.kt.

Usage:
  python tools/web_editor/server.py
  python tools/web_editor/server.py --port 8765 --no-open
"""

import argparse
import json
import mimetypes
import os
import re
import shutil
import socket
import subprocess
import sys
import threading
import urllib.parse
import webbrowser
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

_TOOLS_DIR = str(Path(__file__).resolve().parent.parent)
if _TOOLS_DIR not in sys.path:
    sys.path.insert(0, _TOOLS_DIR)

from editor import config as editor_config  # noqa: E402

STATIC_DIR = Path(__file__).resolve().parent / "static"
LEVELS_DIR = editor_config.find_levels_dir()


def _natural_key(p: Path) -> Tuple[int, str]:
    m = re.search(r"(\d+)", p.stem)
    return (int(m.group(1)) if m else 9999, p.name)


def _is_safe_level_filename(name: str) -> bool:
    return bool(re.fullmatch(r"[A-Za-z0-9_\-]+\.json", name))


def _build_config_payload() -> Dict[str, Any]:
    editor_config.sync_constants_from_game_config()
    factions = [
        {
            "id": int(fid),
            "label": info[0],
            "primary": info[1],
            "glow": info[2],
            "dark": info[3],
        }
        for fid, info in sorted(editor_config.FACTIONS.items())
    ]
    return {
        "logicalWidth": editor_config.LOGICAL_WIDTH,
        "logicalHalfWidth": editor_config.LOGICAL_HALF_WIDTH,
        "logicalHeight": editor_config.LOGICAL_HEIGHT,
        "logicalHalfHeight": editor_config.LOGICAL_HALF_HEIGHT,
        "gridStep": editor_config.GRID_STEP,
        "baseRadii": editor_config.BASE_RADII,
        "baseMaxUnits": editor_config.BASE_MAX_UNITS,
        "baseAvoidanceRadius": editor_config.BASE_AVOIDANCE_RADIUS,
        "obstacleAvoidanceRadius": editor_config.OBSTACLE_AVOIDANCE_RADIUS,
        "attractorInfluenceRadius": getattr(editor_config, "ATTRACTOR_INFLUENCE_RADIUS", 45.0),
        "obstacleRingSpacing": getattr(editor_config, "OBSTACLE_RING_SPACING", 5.5),
        "obstacleRingStrokeWidth": getattr(editor_config, "OBSTACLE_RING_STROKE_WIDTH", 2.0),
        "regionEnemySpeedMultiplier": editor_config.REGION_ENEMY_SPEED_MULTIPLIER,
        "defaultLevelWeight": editor_config.DEFAULT_LEVEL_WEIGHT,
        "defaultStarTime2Sec": getattr(editor_config, "DEFAULT_STAR_TIME_2_SEC", 60.0),
        "defaultStarTime3Sec": getattr(editor_config, "DEFAULT_STAR_TIME_3_SEC", 35.0),
        "defaultShieldMoves1": getattr(editor_config, "DEFAULT_SHIELD_MOVES_1", 28),
        "defaultShieldMoves2": getattr(editor_config, "DEFAULT_SHIELD_MOVES_2", 18),
        "defaultShieldMoves3": getattr(editor_config, "DEFAULT_SHIELD_MOVES_3", 10),
        "destructibleBlockSize": getattr(editor_config, "DESTRUCTIBLE_BLOCK_SIZE", 6.0),
        "destructibleBlockGap": getattr(editor_config, "DESTRUCTIBLE_BLOCK_GAP", 2.0),
        "destructibleBlockDefaultHp": getattr(editor_config, "DESTRUCTIBLE_BLOCK_DEFAULT_HP", 1),
        "destructibleBlockDefaultAlignX": getattr(editor_config, "DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_X", "block"),
        "destructibleBlockDefaultAlignY": getattr(editor_config, "DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_Y", "block"),
        "destructibleBlockDefaultOriginMode": getattr(editor_config, "DESTRUCTIBLE_BLOCK_DEFAULT_ORIGIN_MODE", "physical"),
        "destructibleBlockDefaultStaggerAxis": getattr(editor_config, "DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_AXIS", "none"),
        "destructibleBlockDefaultStaggerParity": getattr(editor_config, "DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_PARITY", "odd"),
        "factions": factions,
        "levelsDir": str(LEVELS_DIR),
    }


def _list_levels() -> List[Dict[str, Any]]:
    files = sorted(LEVELS_DIR.glob("level*.json"), key=_natural_key)
    out: List[Dict[str, Any]] = []
    for f in files:
        try:
            data = json.loads(f.read_text(encoding="utf-8"))
            name = str(data.get("name", f.stem))
            weight = int(data.get("weight", editor_config.DEFAULT_LEVEL_WEIGHT))
        except Exception:
            name = f.stem
            weight = editor_config.DEFAULT_LEVEL_WEIGHT
        out.append(
            {
                "filename": f.name,
                "stem": f.stem,
                "name": name,
                "weight": weight,
            }
        )
    return out


def _next_available_level_path() -> Path:
    idx = 1
    while (LEVELS_DIR / f"level{idx}.json").exists():
        idx += 1
    return LEVELS_DIR / f"level{idx}.json"


class EditorRequestHandler(BaseHTTPRequestHandler):
    def log_message(self, format: str, *args: Any) -> None:
        # Keep console output clean unless debugging
        pass

    def _send_json(self, payload: Any, status: int = 200) -> None:
        raw = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(raw)

    def _read_json_body(self) -> Any:
        length = int(self.headers.get("Content-Length", "0"))
        if length <= 0:
            return {}
        raw = self.rfile.read(length)
        return json.loads(raw.decode("utf-8"))

    def do_GET(self) -> None:
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path

        if path == "/api/config":
            self._send_json(_build_config_payload())
            return

        if path == "/api/levels":
            self._send_json({"levels": _list_levels()})
            return

        if path.startswith("/api/levels/"):
            filename = urllib.parse.unquote(path[len("/api/levels/"):])
            if not _is_safe_level_filename(filename):
                self._send_json({"error": "Invalid filename"}, status=400)
                return
            fpath = LEVELS_DIR / filename
            if not fpath.exists():
                self._send_json({"error": "Level not found"}, status=404)
                return
            try:
                data = json.loads(fpath.read_text(encoding="utf-8"))
                self._send_json({"filename": filename, "data": data})
            except Exception as e:
                self._send_json({"error": str(e)}, status=500)
            return

        # Serve static UI files
        rel = "index.html" if path in ("/", "") else path.lstrip("/")
        target = (STATIC_DIR / rel).resolve()
        if not str(target).startswith(str(STATIC_DIR.resolve())) or not target.is_file():
            self.send_error(HTTPStatus.NOT_FOUND, "File not found")
            return

        ctype, _ = mimetypes.guess_type(str(target))
        if target.suffix == ".js":
            ctype = "application/javascript; charset=utf-8"
        elif target.suffix == ".css":
            ctype = "text/css; charset=utf-8"
        elif target.suffix == ".html":
            ctype = "text/html; charset=utf-8"
        elif not ctype:
            ctype = "application/octet-stream"

        data = target.read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def do_PUT(self) -> None:
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        if path.startswith("/api/levels/"):
            filename = urllib.parse.unquote(path[len("/api/levels/"):])
            if not _is_safe_level_filename(filename):
                self._send_json({"error": "Invalid filename"}, status=400)
                return
            try:
                body = self._read_json_body()
                data = body.get("data", body)
                fpath = LEVELS_DIR / filename
                formatted = json.dumps(data, indent=2, ensure_ascii=False) + "\n"
                fpath.write_text(formatted, encoding="utf-8")
                self._send_json({"ok": True, "filename": filename})
            except Exception as e:
                self._send_json({"error": str(e)}, status=500)
            return
        self._send_json({"error": "Not found"}, status=404)

    def do_POST(self) -> None:
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        if path == "/api/levels/new":
            try:
                body = self._read_json_body()
                new_path = _next_available_level_path()
                if "template" in body and isinstance(body["template"], dict):
                    data = body["template"]
                else:
                    name = str(body.get("name", "New Sector")).strip() or "New Sector"
                    data = {
                        "name": name,
                        "weight": editor_config.DEFAULT_LEVEL_WEIGHT,
                        "bases": [
                            {"id": "b1", "x": 0.0, "y": 240.0, "ownerId": 1, "initialUnits": 25, "type": "large"},
                            {"id": "b2", "x": 0.0, "y": -230.0, "ownerId": 2, "initialUnits": 25, "type": "large"},
                            {"id": "b3", "x": 0.0, "y": 0.0, "ownerId": 0, "initialUnits": 15, "type": "medium"},
                        ],
                        "obstacles": [],
                    }
                new_path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
                self._send_json({"ok": True, "filename": new_path.name, "data": data}, status=201)
            except Exception as e:
                self._send_json({"error": str(e)}, status=500)
            return
        self._send_json({"error": "Not found"}, status=404)


def _find_free_port(preferred: int = 8765) -> int:
    for port in (preferred, 0):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
            try:
                s.bind(("127.0.0.1", port))
                return s.getsockname()[1]
            except OSError:
                continue
    return 8765


def _launch_app_window(url: str) -> None:
    """Opens the editor in a sleek borderless browser app window (Edge/Chrome --app), falling back to default browser."""
    if sys.platform == "win32":
        candidates = [
            Path(os.environ.get("PROGRAMFILES(X86)", "")) / "Microsoft" / "Edge" / "Application" / "msedge.exe",
            Path(os.environ.get("PROGRAMFILES", "")) / "Microsoft" / "Edge" / "Application" / "msedge.exe",
            Path(os.environ.get("PROGRAMFILES", "")) / "Google" / "Chrome" / "Application" / "chrome.exe",
            Path(os.environ.get("PROGRAMFILES(X86)", "")) / "Google" / "Chrome" / "Application" / "chrome.exe",
            Path(os.environ.get("LOCALAPPDATA", "")) / "Google" / "Chrome" / "Application" / "chrome.exe",
        ]
        for exe in candidates:
            if exe.is_file():
                try:
                    subprocess.Popen(
                        [str(exe), f"--app={url}", "--window-size=1280,820"],
                        stdout=subprocess.DEVNULL,
                        stderr=subprocess.DEVNULL,
                    )
                    return
                except Exception:
                    pass
    else:
        for cmd in ("google-chrome", "chromium", "chromium-browser", "microsoft-edge"):
            found = shutil.which(cmd)
            if found:
                try:
                    subprocess.Popen([found, f"--app={url}"])
                    return
                except Exception:
                    pass
    webbrowser.open(url)


def main() -> None:
    parser = argparse.ArgumentParser(description="WarGame Modern Web Level Editor")
    parser.add_argument("--port", type=int, default=8765, help="Preferred localhost port")
    parser.add_argument("--no-open", action="store_true", help="Do not automatically open browser/app window")
    args = parser.parse_args()

    port = _find_free_port(args.port)
    url = f"http://127.0.0.1:{port}"
    server = ThreadingHTTPServer(("127.0.0.1", port), EditorRequestHandler)

    print(f"WarGame Web Level Editor running at {url}")
    print(f"Levels directory: {LEVELS_DIR}")
    print("Press Ctrl+C to stop the server.")

    if not args.no_open:
        threading.Timer(0.35, _launch_app_window, args=(url,)).start()

    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nShutting down WarGame Web Level Editor...")
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
