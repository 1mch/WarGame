// WarGame.io — Interactive 2D HTML5 Canvas Engine for the Modern Web Level Editor

(function () {
  "use strict";

  function pointInPolygon(px, py, pts) {
    const n = pts ? pts.length : 0;
    if (n < 3) return false;
    let inside = false;
    let j = n - 1;
    for (let i = 0; i < n; i++) {
      const xi = Number(pts[i].x || 0);
      const yi = Number(pts[i].y || 0);
      const xj = Number(pts[j].x || 0);
      const yj = Number(pts[j].y || 0);
      if (((yi > py) !== (yj > py)) && px < ((xj - xi) * (py - yi)) / (yj - yi) + xi) {
        inside = !inside;
      }
      j = i;
    }
    return inside;
  }

  function pointToSegmentDist(px, py, x1, y1, x2, y2) {
    const dx = x2 - x1;
    const dy = y2 - y1;
    if (dx === 0 && dy === 0) return Math.hypot(px - x1, py - y1);
    let t = ((px - x1) * dx + (py - y1) * dy) / (dx * dx + dy * dy);
    t = Math.max(0, Math.min(1, t));
    return Math.hypot(px - (x1 + t * dx), py - (y1 + t * dy));
  }

  function getDestructibleWorldPoints(dr) {
    const ox = Number(dr?.x || 0);
    const oy = Number(dr?.y || 0);
    return (dr?.points || []).map((p) => ({
      x: ox + Number(p.x || 0),
      y: oy + Number(p.y || 0),
    }));
  }

  function computeDestructibleBlocks(pts, angleDeg, blockSize, gap, cfg, alignX, alignY, originMode, logicalCenter, staggerAxis, staggerParity) {
    const effSize = blockSize != null && Number(blockSize) > 0 ? Number(blockSize) : Number(cfg.destructibleBlockSize || 6);
    const effGap = gap != null && Number(gap) >= 0 ? Number(gap) : Number(cfg.destructibleBlockGap || 2);
    if (!pts || pts.length < 3 || effSize <= 0) return [];

    const effAlignX = String(alignX || cfg.destructibleBlockDefaultAlignX || "block").toLowerCase();
    const effAlignY = String(alignY || cfg.destructibleBlockDefaultAlignY || "block").toLowerCase();
    const effOriginMode = String(originMode || cfg.destructibleBlockDefaultOriginMode || "physical").toLowerCase();
    const effStaggerAxis = String(staggerAxis || cfg.destructibleBlockDefaultStaggerAxis || "none").toLowerCase();
    const effStaggerParity = String(staggerParity || cfg.destructibleBlockDefaultStaggerParity || "odd").toLowerCase();
    const lcx = Number(logicalCenter?.x || 0);
    const lcy = Number(logicalCenter?.y || 0);

    const ang = Number(angleDeg || 0);
    const rad = (ang * Math.PI) / 180;
    const cosA = Math.cos(rad);
    const sinA = Math.sin(rad);

    const localPts = Math.abs(ang) < 1e-6
      ? pts
      : pts.map((p) => {
        const x = Number(p.x || 0);
        const y = Number(p.y || 0);
        return { x: x * cosA + y * sinA, y: -x * sinA + y * cosA };
      });

    let minX = Infinity, maxX = -Infinity, minY = Infinity, maxY = -Infinity;
    for (const p of localPts) {
      const x = Number(p.x || 0);
      const y = Number(p.y || 0);
      if (x < minX) minX = x;
      if (x > maxX) maxX = x;
      if (y < minY) minY = y;
      if (y > maxY) maxY = y;
    }

    let baseCenterX, baseCenterY;
    if (effOriginMode === "logical") {
      if (Math.abs(ang) < 1e-6) {
        baseCenterX = lcx;
        baseCenterY = lcy;
      } else {
        baseCenterX = lcx * cosA + lcy * sinA;
        baseCenterY = -lcx * sinA + lcy * cosA;
      }
    } else {
      baseCenterX = (minX + maxX) * 0.5;
      baseCenterY = (minY + maxY) * 0.5;
    }

    const step = Math.max(1, effSize + effGap);
    const offsetX = effAlignX === "gap" ? step * 0.5 : 0;
    const offsetY = effAlignY === "gap" ? step * 0.5 : 0;
    const originX = baseCenterX + offsetX;
    const originY = baseCenterY + offsetY;

    const kMinX = Math.floor((minX - originX) / step) - 1;
    const kMaxX = Math.ceil((maxX - originX) / step) + 1;
    const kMinY = Math.floor((minY - originY) / step) - 1;
    const kMaxY = Math.ceil((maxY - originY) / step) + 1;

    const staggerH = effStaggerAxis === "horizontal";
    const staggerV = effStaggerAxis === "vertical";
    const targetMod = effStaggerParity === "even" ? 0 : 1;

    const blocks = [];
    for (let ky = kMinY; ky <= kMaxY; ky++) {
      const baseY = originY + ky * step;
      const rowShiftX = staggerH && (((ky % 2) + 2) % 2 === targetMod) ? step * 0.5 : 0;
      for (let kx = kMinX; kx <= kMaxX; kx++) {
        const colShiftY = staggerV && (((kx % 2) + 2) % 2 === targetMod) ? step * 0.5 : 0;
        const x = originX + kx * step + rowShiftX;
        const y = baseY + colShiftY;
        if (pointInPolygon(x, y, localPts)) {
          if (Math.abs(ang) < 1e-6) {
            blocks.push({ x, y });
          } else {
            blocks.push({ x: x * cosA - y * sinA, y: x * sinA + y * cosA });
          }
        }
      }
    }
    return blocks;
  }

  function hexToRgba(hex, alpha) {
    const clean = (hex || "#64748B").replace("#", "");
    const num = parseInt(clean, 16);
    const r = (num >> 16) & 255;
    const g = (num >> 8) & 255;
    const b = num & 255;
    return `rgba(${r}, ${g}, ${b}, ${alpha})`;
  }

  function roundRectPath(ctx, x, y, w, h, r) {
    const rad = Math.min(r, w / 2, h / 2);
    ctx.beginPath();
    ctx.moveTo(x + rad, y);
    ctx.arcTo(x + w, y, x + w, y + h, rad);
    ctx.arcTo(x + w, y + h, x, y + h, rad);
    ctx.arcTo(x, y + h, x, y, rad);
    ctx.arcTo(x, y, x + w, y, rad);
    ctx.closePath();
  }

  class EditorCanvas {
    constructor(canvasEl, callbacks) {
      this.canvas = canvasEl;
      this.ctx = canvasEl.getContext("2d");
      this.cb = callbacks;

      this.config = {
        logicalWidth: 350,
        logicalHalfWidth: 175,
        logicalHeight: 600,
        logicalHalfHeight: 300,
        gridStep: 50,
        baseRadii: { small: 14, medium: 18, large: 23 },
        baseAvoidanceRadius: 35,
        obstacleAvoidanceRadius: 30,
        destructibleBlockSize: 6,
        destructibleBlockGap: 2,
        destructibleBlockDefaultHp: 1,
        factions: [],
      };

      this.levelData = { name: "", bases: [], obstacles: [], blockedRegions: [], destructibleRegions: [] };

      // Selection
      this.selectedKind = null; // "base" | "obstacle" | "blocked" | "destructible"
      this.selectedIndex = -1;
      this.selectedVertex = -1;

      // View options
      this.zoom = 1.0;
      this.panX = 0;
      this.panY = 0;
      this.snapToGrid = true;
      this.snapStep = 5;
      this.showAvoidance = false;
      this.showHudZone = true;
      this.showCoords = true;
      this.regionEditMode = false;
      this.moveRegionWithBase = true;

      // Interaction state
      this.dragging = false;
      this.draggingVertex = false;
      this.draggingPivot = false;
      this.panning = false;
      this.spaceDown = false;
      this.dragOffsetX = 0;
      this.dragOffsetY = 0;
      this.dragLastLX = 0;
      this.dragLastLY = 0;
      this.panStartSX = 0;
      this.panStartSY = 0;
      this.panInitX = 0;
      this.panInitY = 0;
      this.dragSnapshotSaved = false;

      this.hoverLX = 0;
      this.hoverLY = 0;

      this._bindEvents();
      this.resize();
    }

    setConfig(cfg) {
      this.config = cfg;
      this.render();
    }

    setLevelData(data) {
      this.levelData = data;
      this.render();
    }

    resize() {
      const rect = this.canvas.parentElement.getBoundingClientRect();
      const dpr = window.devicePixelRatio || 1;
      this.cssWidth = Math.max(100, rect.width);
      this.cssHeight = Math.max(100, rect.height);
      this.canvas.width = Math.round(this.cssWidth * dpr);
      this.canvas.height = Math.round(this.cssHeight * dpr);
      this.ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      this.render();
    }

    resetView() {
      this.zoom = 1.0;
      this.panX = 0;
      this.panY = 0;
      this.cb.onZoomChanged?.(this.zoom);
      this.render();
    }

    setZoom(newZoom, pivotSX = null, pivotSY = null) {
      const clamped = Math.max(0.35, Math.min(3.5, newZoom));
      if (pivotSX != null && pivotSY != null) {
        const before = this.toLogical(pivotSX, pivotSY);
        this.zoom = clamped;
        const after = this.toScreen(before.x, before.y);
        this.panX += pivotSX - after.x;
        this.panY += pivotSY - after.y;
      } else {
        this.zoom = clamped;
      }
      this.cb.onZoomChanged?.(this.zoom);
      this.render();
    }

    _getTransform() {
      const margin = 56;
      const availW = Math.max(40, this.cssWidth - margin * 2);
      const availH = Math.max(40, this.cssHeight - margin * 2);
      const baseScale = Math.min(availW / this.config.logicalWidth, availH / this.config.logicalHeight);
      const scale = baseScale * this.zoom;
      const cx = this.cssWidth / 2 + this.panX;
      const cy = this.cssHeight / 2 + this.panY;
      return { scale, cx, cy };
    }

    toScreen(lx, ly) {
      const { scale, cx, cy } = this._getTransform();
      return { x: cx + lx * scale, y: cy + ly * scale };
    }

    toLogical(sx, sy) {
      const { scale, cx, cy } = this._getTransform();
      return { x: (sx - cx) / scale, y: (sy - cy) / scale };
    }

    snap(val) {
      if (!this.snapToGrid || this.snapStep <= 0) return Math.round(val * 10) / 10;
      return Math.round(Math.round(val / this.snapStep) * this.snapStep * 10) / 10;
    }

    getFaction(ownerId) {
      const list = this.config.factions || [];
      return list.find((f) => f.id === Number(ownerId)) || list[0] || {
        id: 0, primary: "#64748B", glow: "#94A3B8", dark: "#334155",
      };
    }

    getSelectedItem() {
      if (this.selectedKind === "base") return (this.levelData.bases || [])[this.selectedIndex] || null;
      if (this.selectedKind === "obstacle") return (this.levelData.obstacles || [])[this.selectedIndex] || null;
      if (this.selectedKind === "blocked") return (this.levelData.blockedRegions || [])[this.selectedIndex] || null;
      if (this.selectedKind === "destructible") return (this.levelData.destructibleRegions || [])[this.selectedIndex] || null;
      return null;
    }

    getSelectedPolygonPoints() {
      const item = this.getSelectedItem();
      if (!item) return null;
      if (this.selectedKind === "base") return item.region || [];
      if (this.selectedKind === "blocked" || this.selectedKind === "destructible") return item.points || [];
      return null;
    }

    select(kind, index, vertex = -1) {
      this.selectedKind = kind;
      this.selectedIndex = index;
      this.selectedVertex = vertex;
      this.cb.onSelectionChanged?.();
      this.render();
    }

    clearSelection() {
      this.select(null, -1, -1);
    }

    _hitTestPivot(lx, ly) {
      if (this.selectedKind !== "destructible") return false;
      const item = this.getSelectedItem();
      if (!item) return false;
      const { scale } = this._getTransform();
      const hitLogical = Math.max(6, 9 / scale);
      return Math.hypot(lx - Number(item.x || 0), ly - Number(item.y || 0)) <= hitLogical;
    }

    _hitTestVertex(lx, ly) {
      const item = this.getSelectedItem();
      const pts = this.getSelectedPolygonPoints();
      if (!item || !pts || !pts.length) return -1;
      const ox = this.selectedKind === "destructible" ? Number(item.x || 0) : 0;
      const oy = this.selectedKind === "destructible" ? Number(item.y || 0) : 0;
      const { scale } = this._getTransform();
      const hitLogical = Math.max(7, 10 / scale);
      for (let i = 0; i < pts.length; i++) {
        if (Math.hypot(lx - (ox + Number(pts[i].x || 0)), ly - (oy + Number(pts[i].y || 0))) <= hitLogical) {
          return i;
        }
      }
      return -1;
    }

    _hitTest(lx, ly) {
      // 1. Bases
      const bases = this.levelData.bases || [];
      for (let i = bases.length - 1; i >= 0; i--) {
        const b = bases[i];
        const r = this.config.baseRadii[(b.type || "medium").toLowerCase()] || 18;
        if (Math.hypot(lx - Number(b.x), ly - Number(b.y)) <= r + 3) {
          return { kind: "base", index: i };
        }
      }

      // 2. Obstacles
      const obs = this.levelData.obstacles || [];
      for (let i = obs.length - 1; i >= 0; i--) {
        const o = obs[i];
        const r = Number(o.radius || 13);
        if (Math.hypot(lx - Number(o.x), ly - Number(o.y)) <= r + 3) {
          return { kind: "obstacle", index: i };
        }
      }

      // 3. Blocked Regions
      const blks = this.levelData.blockedRegions || [];
      for (let i = blks.length - 1; i >= 0; i--) {
        const pts = blks[i].points || [];
        if (pointInPolygon(lx, ly, pts)) return { kind: "blocked", index: i };
        for (let k = 0; k < pts.length; k++) {
          const p1 = pts[k], p2 = pts[(k + 1) % pts.length];
          if (pointToSegmentDist(lx, ly, Number(p1.x), Number(p1.y), Number(p2.x), Number(p2.y)) <= 6) {
            return { kind: "blocked", index: i };
          }
        }
      }

      // 4. Destructible Regions (vertices are relative to logical center x, y)
      const dsts = this.levelData.destructibleRegions || [];
      for (let i = dsts.length - 1; i >= 0; i--) {
        const wpts = getDestructibleWorldPoints(dsts[i]);
        if (pointInPolygon(lx, ly, wpts)) return { kind: "destructible", index: i };
        for (let k = 0; k < wpts.length; k++) {
          const p1 = wpts[k], p2 = wpts[(k + 1) % wpts.length];
          if (pointToSegmentDist(lx, ly, p1.x, p1.y, p2.x, p2.y) <= 6) {
            return { kind: "destructible", index: i };
          }
        }
      }

      return { kind: null, index: -1 };
    }

    _insertVertexAt(lx, ly) {
      const item = this.getSelectedItem();
      if (!item || !["base", "blocked", "destructible"].includes(this.selectedKind)) return;
      this.cb.onPushUndo?.();
      const ox = this.selectedKind === "destructible" ? Number(item.x || 0) : 0;
      const oy = this.selectedKind === "destructible" ? Number(item.y || 0) : 0;
      const sx = Math.round((this.snap(lx) - ox) * 10) / 10;
      const sy = Math.round((this.snap(ly) - oy) * 10) / 10;
      const key = this.selectedKind === "base" ? "region" : "points";
      if (!Array.isArray(item[key])) item[key] = [];
      const reg = item[key];
      if (reg.length < 3) {
        reg.push({ x: sx, y: sy });
        this.selectedVertex = reg.length - 1;
      } else {
        let bestIdx = reg.length;
        let bestDist = Infinity;
        for (let i = 0; i < reg.length; i++) {
          const p1 = reg[i], p2 = reg[(i + 1) % reg.length];
          const d = pointToSegmentDist(sx, sy, Number(p1.x), Number(p1.y), Number(p2.x), Number(p2.y));
          if (d < bestDist) {
            bestDist = d;
            bestIdx = i + 1;
          }
        }
        reg.splice(bestIdx, 0, { x: sx, y: sy });
        this.selectedVertex = bestIdx;
      }
      this.cb.onDataModified?.();
      this.render();
    }

    _bindEvents() {
      window.addEventListener("resize", () => this.resize());

      this.canvas.addEventListener("contextmenu", (e) => e.preventDefault());

      this.canvas.addEventListener("wheel", (e) => {
        e.preventDefault();
        const rect = this.canvas.getBoundingClientRect();
        const sx = e.clientX - rect.left;
        const sy = e.clientY - rect.top;
        const factor = e.deltaY < 0 ? 1.12 : 1 / 1.12;
        this.setZoom(this.zoom * factor, sx, sy);
      }, { passive: false });

      this.canvas.addEventListener("mousedown", (e) => {
        const rect = this.canvas.getBoundingClientRect();
        const sx = e.clientX - rect.left;
        const sy = e.clientY - rect.top;
        const { x: lx, y: ly } = this.toLogical(sx, sy);

        // Middle mouse or Space+Left => Pan
        if (e.button === 1 || (e.button === 0 && this.spaceDown)) {
          this.panning = true;
          this.panStartSX = sx;
          this.panStartSY = sy;
          this.panInitX = this.panX;
          this.panInitY = this.panY;
          this.canvas.style.cursor = "grabbing";
          return;
        }

        if (e.button === 0) {
          // 1. Vertex handle hit
          const vIdx = this._hitTestVertex(lx, ly);
          if (vIdx >= 0) {
            this.selectedVertex = vIdx;
            this.draggingVertex = true;
            this.dragSnapshotSaved = false;
            this.cb.onSelectionChanged?.();
            this.render();
            return;
          }

          // 1.5 Logical center crosshair handle hit (reposition pivot without moving world polygon)
          if (this._hitTestPivot(lx, ly)) {
            this.draggingPivot = true;
            this.dragSnapshotSaved = false;
            this.render();
            return;
          }

          // 2. Region vertex insert mode
          if (this.regionEditMode && ["base", "blocked", "destructible"].includes(this.selectedKind)) {
            const hit = this._hitTest(lx, ly);
            if (!(hit.kind === this.selectedKind && hit.index === this.selectedIndex)) {
              this._insertVertexAt(lx, ly);
              return;
            }
          }

          // 3. Standard entity selection + drag
          const hit = this._hitTest(lx, ly);
          this.selectedKind = hit.kind;
          this.selectedIndex = hit.index;
          this.selectedVertex = -1;
          this.cb.onSelectionChanged?.();

          const item = this.getSelectedItem();
          if (item) {
            this.dragging = true;
            this.dragSnapshotSaved = false;
            this.dragLastLX = this.snap(lx);
            this.dragLastLY = this.snap(ly);
            if (this.selectedKind === "base" || this.selectedKind === "obstacle") {
              this.dragOffsetX = Number(item.x) - lx;
              this.dragOffsetY = Number(item.y) - ly;
            }
          }
          this.render();
        } else if (e.button === 2) {
          // Right click: delete vertex if hovering vertex
          const vIdx = this._hitTestVertex(lx, ly);
          if (vIdx >= 0 && ["base", "blocked", "destructible"].includes(this.selectedKind)) {
            const item = this.getSelectedItem();
            const key = this.selectedKind === "base" ? "region" : "points";
            if (item && Array.isArray(item[key])) {
              this.cb.onPushUndo?.();
              item[key].splice(vIdx, 1);
              if (!item[key].length && this.selectedKind === "base") delete item[key];
              this.selectedVertex = -1;
              this.cb.onDataModified?.();
              this.render();
            }
            return;
          }
          // Right click on empty space: insert vertex (if in edit mode) or add base
          const hit = this._hitTest(lx, ly);
          if (!hit.kind) {
            if (this.regionEditMode && ["base", "blocked", "destructible"].includes(this.selectedKind)) {
              this._insertVertexAt(lx, ly);
            } else {
              this.cb.onQuickAddBase?.(this.snap(lx), this.snap(ly));
            }
          }
        }
      });

      window.addEventListener("mousemove", (e) => {
        const rect = this.canvas.getBoundingClientRect();
        const sx = e.clientX - rect.left;
        const sy = e.clientY - rect.top;
        const { x: lx, y: ly } = this.toLogical(sx, sy);
        this.hoverLX = lx;
        this.hoverLY = ly;
        this.cb.onCursorMoved?.(lx, ly);

        if (this.panning) {
          this.panX = this.panInitX + (sx - this.panStartSX);
          this.panY = this.panInitY + (sy - this.panStartSY);
          this.render();
          return;
        }

        if (this.draggingPivot) {
          const item = this.getSelectedItem();
          if (item && this.selectedKind === "destructible") {
            const oldX = Number(item.x || 0);
            const oldY = Number(item.y || 0);
            const nx = this.snap(lx);
            const ny = this.snap(ly);
            const dx = nx - oldX;
            const dy = ny - oldY;
            if (dx !== 0 || dy !== 0) {
              if (!this.dragSnapshotSaved) {
                this.cb.onPushUndo?.();
                this.dragSnapshotSaved = true;
              }
              item.x = nx;
              item.y = ny;
              // Compensate relative vertices so polygon stays fixed in world space while crosshair moves
              for (const pt of item.points || []) {
                pt.x = Math.round((Number(pt.x) - dx) * 10) / 10;
                pt.y = Math.round((Number(pt.y) - dy) * 10) / 10;
              }
              this.cb.onDataModified?.();
              this.render();
            }
          }
          return;
        }

        if (this.draggingVertex) {
          const item = this.getSelectedItem();
          const pts = this.getSelectedPolygonPoints();
          if (item && pts && this.selectedVertex >= 0 && this.selectedVertex < pts.length) {
            if (!this.dragSnapshotSaved) {
              this.cb.onPushUndo?.();
              this.dragSnapshotSaved = true;
            }
            const ox = this.selectedKind === "destructible" ? Number(item.x || 0) : 0;
            const oy = this.selectedKind === "destructible" ? Number(item.y || 0) : 0;
            pts[this.selectedVertex].x = Math.round((this.snap(lx) - ox) * 10) / 10;
            pts[this.selectedVertex].y = Math.round((this.snap(ly) - oy) * 10) / 10;
            this.cb.onDataModified?.();
            this.render();
          }
          return;
        }

        if (this.dragging) {
          const item = this.getSelectedItem();
          if (!item) return;
          if (!this.dragSnapshotSaved) {
            this.cb.onPushUndo?.();
            this.dragSnapshotSaved = true;
          }

          if (this.selectedKind === "blocked") {
            const curX = this.snap(lx);
            const curY = this.snap(ly);
            const dx = curX - this.dragLastLX;
            const dy = curY - this.dragLastLY;
            if (dx !== 0 || dy !== 0) {
              this.dragLastLX = curX;
              this.dragLastLY = curY;
              for (const pt of item.points || []) {
                pt.x = Math.round((Number(pt.x) + dx) * 10) / 10;
                pt.y = Math.round((Number(pt.y) + dy) * 10) / 10;
              }
              this.cb.onDataModified?.();
              this.render();
            }
          } else if (this.selectedKind === "destructible") {
            const curX = this.snap(lx);
            const curY = this.snap(ly);
            const dx = curX - this.dragLastLX;
            const dy = curY - this.dragLastLY;
            if (dx !== 0 || dy !== 0) {
              this.dragLastLX = curX;
              this.dragLastLY = curY;
              item.x = Math.round((Number(item.x || 0) + dx) * 10) / 10;
              item.y = Math.round((Number(item.y || 0) + dy) * 10) / 10;
              this.cb.onDataModified?.();
              this.render();
            }
          } else {
            const oldX = Number(item.x);
            const oldY = Number(item.y);
            const nx = this.snap(lx + this.dragOffsetX);
            const ny = this.snap(ly + this.dragOffsetY);
            const dx = nx - oldX;
            const dy = ny - oldY;
            item.x = nx;
            item.y = ny;

            if (this.selectedKind === "base" && this.moveRegionWithBase && Array.isArray(item.region)) {
              for (const pt of item.region) {
                pt.x = Math.round((Number(pt.x) + dx) * 10) / 10;
                pt.y = Math.round((Number(pt.y) + dy) * 10) / 10;
              }
            }
            this.cb.onDataModified?.();
            this.render();
          }
        }
      });

      window.addEventListener("mouseup", () => {
        if (this.panning) {
          this.panning = false;
          this.canvas.style.cursor = this.spaceDown ? "grab" : "crosshair";
        }
        this.dragging = false;
        this.draggingVertex = false;
        this.draggingPivot = false;
        this.dragSnapshotSaved = false;
      });
    }

    render() {
      const ctx = this.ctx;
      const w = this.cssWidth;
      const h = this.cssHeight;
      if (!w || !h) return;

      const { scale, cx, cy } = this._getTransform();
      const hw = this.config.logicalHalfWidth;
      const hh = this.config.logicalHalfHeight;

      // 0. Outer void
      ctx.fillStyle = "#05070C";
      ctx.fillRect(0, 0, w, h);

      const tl = this.toScreen(-hw, -hh);
      const br = this.toScreen(hw, hh);
      const fw = br.x - tl.x;
      const fh = br.y - tl.y;

      // 1. Battlefield background
      ctx.fillStyle = "#090D16";
      ctx.fillRect(tl.x, tl.y, fw, fh);

      // 2. Top HUD Safe Zone (-300 .. -255)
      if (this.showHudZone) {
        const hudBot = this.toScreen(hw, -255);
        const hudH = hudBot.y - tl.y;
        ctx.fillStyle = "rgba(255, 198, 41, 0.07)";
        ctx.fillRect(tl.x, tl.y, fw, hudH);
        ctx.save();
        ctx.strokeStyle = "rgba(255, 198, 41, 0.30)";
        ctx.lineWidth = 1;
        ctx.setLineDash([5, 4]);
        ctx.beginPath();
        ctx.moveTo(tl.x, hudBot.y);
        ctx.lineTo(br.x, hudBot.y);
        ctx.stroke();
        ctx.restore();
        ctx.fillStyle = "rgba(255, 198, 41, 0.55)";
        ctx.font = "bold 9px 'Segoe UI', sans-serif";
        ctx.textAlign = "left";
        ctx.textBaseline = "top";
        ctx.fillText("TOP HUD ZONE (Y: -300 .. -255)", tl.x + 6, tl.y + 4);
      }

      // 3. Tactical Grid (50 logical pts from center)
      ctx.strokeStyle = "rgba(255, 255, 255, 0.065)";
      ctx.lineWidth = 1;
      const step = this.config.gridStep || 50;
      ctx.beginPath();
      for (let dx = step; dx <= hw + 0.01; dx += step) {
        const p1 = this.toScreen(dx, -hh), p2 = this.toScreen(dx, hh);
        ctx.moveTo(p1.x, p1.y); ctx.lineTo(p2.x, p2.y);
        const p3 = this.toScreen(-dx, -hh), p4 = this.toScreen(-dx, hh);
        ctx.moveTo(p3.x, p3.y); ctx.lineTo(p4.x, p4.y);
      }
      for (let dy = step; dy <= hh + 0.01; dy += step) {
        const p1 = this.toScreen(-hw, dy), p2 = this.toScreen(hw, dy);
        ctx.moveTo(p1.x, p1.y); ctx.lineTo(p2.x, p2.y);
        const p3 = this.toScreen(-hw, -dy), p4 = this.toScreen(hw, -dy);
        ctx.moveTo(p3.x, p3.y); ctx.lineTo(p4.x, p4.y);
      }
      ctx.stroke();

      // 4. Center Axes
      ctx.save();
      ctx.strokeStyle = "rgba(0, 210, 255, 0.28)";
      ctx.lineWidth = 1.2;
      ctx.setLineDash([6, 4, 2, 4]);
      ctx.beginPath();
      ctx.moveTo(tl.x, cy); ctx.lineTo(br.x, cy);
      ctx.moveTo(cx, tl.y); ctx.lineTo(cx, br.y);
      ctx.stroke();
      ctx.restore();

      // 4.5 Base Territory Regions
      const bases = this.levelData.bases || [];
      bases.forEach((b, i) => {
        const reg = b.region || [];
        if (reg.length < 2) return;
        const fac = this.getFaction(b.ownerId);
        const isSel = this.selectedKind === "base" && this.selectedIndex === i;

        ctx.beginPath();
        reg.forEach((pt, idx) => {
          const sp = this.toScreen(Number(pt.x || 0), Number(pt.y || 0));
          if (idx === 0) ctx.moveTo(sp.x, sp.y);
          else ctx.lineTo(sp.x, sp.y);
        });
        ctx.closePath();

        if (reg.length >= 3) {
          ctx.fillStyle = hexToRgba(fac.primary, isSel ? 0.22 : (Number(b.ownerId) === 0 ? 0.08 : 0.12));
          ctx.fill();
        }
        ctx.strokeStyle = hexToRgba(fac.primary, isSel ? 0.85 : (Number(b.ownerId) === 0 ? 0.28 : 0.5));
        ctx.lineWidth = isSel ? 2.2 : 1.5;
        ctx.stroke();
      });

      // 4.6 Blocked Regions
      const blks = this.levelData.blockedRegions || [];
      blks.forEach((blk, i) => {
        const pts = blk.points || [];
        if (pts.length < 2) return;
        const isSel = this.selectedKind === "blocked" && this.selectedIndex === i;
        let sumX = 0, sumY = 0;

        ctx.beginPath();
        pts.forEach((pt, idx) => {
          const sp = this.toScreen(Number(pt.x || 0), Number(pt.y || 0));
          sumX += sp.x; sumY += sp.y;
          if (idx === 0) ctx.moveTo(sp.x, sp.y);
          else ctx.lineTo(sp.x, sp.y);
        });
        ctx.closePath();

        if (pts.length >= 3) {
          ctx.fillStyle = isSel ? "rgba(255, 51, 102, 0.28)" : "rgba(255, 51, 102, 0.16)";
          ctx.fill();
        }
        ctx.strokeStyle = isSel ? "#FFC629" : "rgba(255, 51, 102, 0.82)";
        ctx.lineWidth = isSel ? 2.3 : 1.7;
        ctx.stroke();

        ctx.fillStyle = "#FDA4AF";
        ctx.font = "bold 10px Consolas, monospace";
        ctx.textAlign = "center";
        ctx.textBaseline = "middle";
        ctx.fillText(`🚫 ${blk.id || ""}`, sumX / pts.length, sumY / pts.length);

        if (isSel) this._drawVertexHandles(pts, "#FF3366");
      });

      // 4.7 Destructible Block Regions (dashed outline + 1:1 live preview of rotated squares + logical center crosshair)
      const dsts = this.levelData.destructibleRegions || [];
      dsts.forEach((dr, i) => {
        const wpts = getDestructibleWorldPoints(dr);
        if (wpts.length < 2) return;
        const isSel = this.selectedKind === "destructible" && this.selectedIndex === i;
        const ang = Number(dr.angle || 0);
        const hp = Math.max(1, Number(dr.hp || this.config.destructibleBlockDefaultHp || 1));
        const effSize = dr.blockSize != null && Number(dr.blockSize) > 0 ? Number(dr.blockSize) : Number(this.config.destructibleBlockSize || 6);
        const hs = (effSize * 0.5) * scale;
        const lcx = Number(dr.x || 0);
        const lcy = Number(dr.y || 0);

        if (wpts.length >= 3) {
          const blocks = computeDestructibleBlocks(
            wpts, ang, dr.blockSize, dr.gap, this.config, dr.alignX, dr.alignY, dr.originMode, { x: lcx, y: lcy }, dr.staggerAxis, dr.staggerParity
          );
          const rad = (ang * Math.PI) / 180;
          for (const b of blocks) {
            const sp = this.toScreen(b.x, b.y);
            ctx.save();
            ctx.translate(sp.x, sp.y);
            if (Math.abs(ang) > 1e-6) ctx.rotate(rad);
            roundRectPath(ctx, -hs, -hs, hs * 2, hs * 2, Math.max(1, 1.0 * scale));
            ctx.fillStyle = "rgba(73, 80, 90, 0.88)";
            ctx.fill();
            ctx.restore();
          }
        }

        let sumX = 0, sumY = 0;
        ctx.save();
        ctx.beginPath();
        wpts.forEach((pt, idx) => {
          const sp = this.toScreen(pt.x, pt.y);
          sumX += sp.x; sumY += sp.y;
          if (idx === 0) ctx.moveTo(sp.x, sp.y);
          else ctx.lineTo(sp.x, sp.y);
        });
        ctx.closePath();
        ctx.setLineDash([5, 4]);
        ctx.strokeStyle = isSel ? "#FFC629" : "rgba(245, 158, 11, 0.62)";
        ctx.lineWidth = isSel ? 2.1 : 1.3;
        ctx.stroke();
        ctx.restore();

        // Draw small crosshair (+) at the region's logical center (x, y)
        const cp = this.toScreen(lcx, lcy);
        const crossArm = isSel ? 7 : 5;
        ctx.save();
        ctx.strokeStyle = isSel ? "#FFC629" : "rgba(255, 198, 41, 0.78)";
        ctx.lineWidth = isSel ? 1.8 : 1.3;
        ctx.beginPath();
        ctx.moveTo(cp.x - crossArm, cp.y);
        ctx.lineTo(cp.x + crossArm, cp.y);
        ctx.moveTo(cp.x, cp.y - crossArm);
        ctx.lineTo(cp.x, cp.y + crossArm);
        ctx.stroke();
        if (isSel) {
          ctx.beginPath();
          ctx.arc(cp.x, cp.y, 3.2, 0, Math.PI * 2);
          ctx.stroke();
        }
        ctx.restore();

        ctx.fillStyle = "#FCD34D";
        ctx.font = "bold 10px Consolas, monospace";
        ctx.textAlign = "center";
        ctx.textBaseline = "middle";
        const hpTag = hp > 1 ? ` [${hp}HP]` : "";
        ctx.fillText(`🧱 ${dr.id || ""}${hpTag}`, sumX / wpts.length, sumY / wpts.length - 10);

        if (isSel) this._drawVertexHandles(wpts, "#F59E0B");
      });

      // Battlefield Border
      ctx.strokeStyle = "#334155";
      ctx.lineWidth = 1.8;
      ctx.strokeRect(tl.x, tl.y, fw, fh);

      // Edge labels
      ctx.fillStyle = "#64748B";
      ctx.font = "10px Consolas, monospace";
      ctx.textAlign = "left"; ctx.textBaseline = "bottom";
      ctx.fillText("-175", tl.x + 4, cy - 4);
      ctx.textAlign = "right";
      ctx.fillText("+175", br.x - 4, cy - 4);
      ctx.textAlign = "left"; ctx.textBaseline = "top";
      ctx.fillText("Y = -300", cx + 4, tl.y + 4);
      ctx.textBaseline = "bottom";
      ctx.fillText("Y = +300", cx + 4, br.y - 4);

      // 5. Obstacles (concentric rings: red = repulsor, green = attractor)
      const obs = this.levelData.obstacles || [];
      const ringSpacingPx = Math.max(3, (this.config.obstacleRingSpacing ?? 5.5) * scale);
      const ringStrokePx = Math.max(1, (this.config.obstacleRingStrokeWidth ?? 2.0) * scale);
      obs.forEach((o, i) => {
        const ox = Number(o.x || 0), oy = Number(o.y || 0);
        const orad = Number(o.radius || 13);
        const isAttr = String(o.type || "rock").toLowerCase() === "attractor";
        const sp = this.toScreen(ox, oy);
        const srad = orad * scale;
        const isSel = this.selectedKind === "obstacle" && this.selectedIndex === i;

        if (this.showAvoidance) {
          ctx.save();
          ctx.setLineDash([3, 3]);
          ctx.strokeStyle = isAttr ? "rgba(34, 197, 94, 0.40)" : "rgba(244, 63, 94, 0.35)";
          ctx.lineWidth = 1.2;
          ctx.beginPath();
          const extra = isAttr ? (this.config.attractorInfluenceRadius ?? 45) : this.config.obstacleAvoidanceRadius;
          ctx.arc(sp.x, sp.y, (orad + extra) * scale, 0, Math.PI * 2);
          ctx.stroke();
          ctx.restore();
        }

        // Dark circular background
        ctx.beginPath();
        ctx.arc(sp.x, sp.y, srad, 0, Math.PI * 2);
        ctx.fillStyle = "#0A0A0A";
        ctx.fill();

        // Concentric rings
        const innerR = Math.max(1, srad - ringStrokePx * 0.5);
        ctx.strokeStyle = isAttr ? "rgba(34, 197, 94, 0.55)" : "rgba(255, 51, 102, 0.55)";
        ctx.lineWidth = ringStrokePx;
        for (let rr = ringSpacingPx * 0.6; rr <= innerR; rr += ringSpacingPx) {
          ctx.beginPath();
          ctx.arc(sp.x, sp.y, rr, 0, Math.PI * 2);
          ctx.stroke();
        }

        // Outer border / selection ring
        ctx.beginPath();
        ctx.arc(sp.x, sp.y, srad, 0, Math.PI * 2);
        ctx.strokeStyle = isSel ? "#FFC629" : (isAttr ? "rgba(34, 197, 94, 0.65)" : "rgba(255, 51, 102, 0.55)");
        ctx.lineWidth = isSel ? 2.4 : 1.2;
        ctx.stroke();

        if (this.showCoords) {
          ctx.fillStyle = isAttr ? "#86EFAC" : "#94A3B8";
          ctx.font = "10px Consolas, monospace";
          ctx.textAlign = "center"; ctx.textBaseline = "top";
          ctx.fillText(`${o.id || ""} (${Math.round(ox)},${Math.round(oy)})`, sp.x, sp.y + srad + 4);
        }
      });

      // 6. Bases
      bases.forEach((b, i) => {
        const bx = Number(b.x || 0), by = Number(b.y || 0);
        const btype = String(b.type || "medium").toLowerCase();
        const brad = this.config.baseRadii[btype] || 18;
        const sp = this.toScreen(bx, by);
        const srad = brad * scale;
        const isSel = this.selectedKind === "base" && this.selectedIndex === i;
        const fac = this.getFaction(b.ownerId);

        if (this.showAvoidance) {
          ctx.save();
          ctx.setLineDash([3, 3]);
          ctx.strokeStyle = "rgba(0, 210, 255, 0.28)";
          ctx.lineWidth = 1.2;
          ctx.beginPath();
          ctx.arc(sp.x, sp.y, (brad + this.config.baseAvoidanceRadius) * scale, 0, Math.PI * 2);
          ctx.stroke();
          ctx.restore();
        }

        // Glow
        const grad = ctx.createRadialGradient(sp.x, sp.y, 0, sp.x, sp.y, srad * 1.48);
        grad.addColorStop(0, hexToRgba(fac.primary, isSel ? 0.38 : 0.22));
        grad.addColorStop(1, hexToRgba(fac.primary, 0));
        ctx.fillStyle = grad;
        ctx.beginPath();
        ctx.arc(sp.x, sp.y, srad * 1.48, 0, Math.PI * 2);
        ctx.fill();

        // Selection ring
        if (isSel) {
          ctx.save();
          ctx.setLineDash([5, 4]);
          ctx.strokeStyle = "#FFC629";
          ctx.lineWidth = 2.4;
          ctx.beginPath();
          ctx.arc(sp.x, sp.y, srad + 6, 0, Math.PI * 2);
          ctx.stroke();
          ctx.restore();
        }

        // Base disc
        ctx.fillStyle = fac.dark;
        ctx.strokeStyle = fac.primary;
        ctx.lineWidth = 2.5;
        ctx.beginPath();
        ctx.arc(sp.x, sp.y, srad, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        // Inner ring
        ctx.strokeStyle = hexToRgba(fac.glow, 0.55);
        ctx.lineWidth = 1.2;
        ctx.beginPath();
        ctx.arc(sp.x, sp.y, srad * 0.75, 0, Math.PI * 2);
        ctx.stroke();

        // Garrison count
        ctx.fillStyle = "#FFFFFF";
        ctx.font = `900 ${Math.max(10, Math.round(srad * 0.56))}px 'Segoe UI', sans-serif`;
        ctx.textAlign = "center"; ctx.textBaseline = "middle";
        ctx.fillText(String(b.initialUnits ?? 10), sp.x, sp.y + 0.5);

        if (this.showCoords) {
          ctx.fillStyle = "#CBD5E1";
          ctx.font = "10px Consolas, monospace";
          ctx.textAlign = "center"; ctx.textBaseline = "top";
          ctx.fillText(`${b.id || ""} (${Math.round(bx)},${Math.round(by)})`, sp.x, sp.y + srad + 5);
        }

        if (isSel && Array.isArray(b.region) && b.region.length) {
          this._drawVertexHandles(b.region, "#00D2FF");
        }
      });
    }

    _drawVertexHandles(pts, color) {
      const ctx = this.ctx;
      pts.forEach((pt, idx) => {
        const vp = this.toScreen(Number(pt.x || 0), Number(pt.y || 0));
        const isVSel = idx === this.selectedVertex;
        ctx.fillStyle = isVSel ? "#FFC629" : color;
        ctx.strokeStyle = "#090D16";
        ctx.lineWidth = 1.6;
        ctx.beginPath();
        ctx.arc(vp.x, vp.y, isVSel ? 6.2 : 5.0, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = "#FFC629";
        ctx.font = "bold 9px Consolas, monospace";
        ctx.textAlign = "left"; ctx.textBaseline = "bottom";
        ctx.fillText(`v${idx}`, vp.x + 7, vp.y - 4);
      });
    }
  }

  window.WarGameCanvas = {
    EditorCanvas,
    computeDestructibleBlocks,
    getDestructibleWorldPoints,
  };
})();

