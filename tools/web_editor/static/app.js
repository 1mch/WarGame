// WarGame.io — Modern Web Level Editor Application Controller

(function () {
  "use strict";

  const { EditorCanvas, computeDestructibleBlocks, getDestructibleWorldPoints } = window.WarGameCanvas;

  // --- Modern Numeric Stepper Component (- / input / + + mousewheel + hold repeat + label drag scrub) ---
  class NumStepper {
    constructor(containerEl, opts) {
      this.el = containerEl;
      this.min = opts.min ?? -1000;
      this.max = opts.max ?? 1000;
      this.step = opts.step ?? 1;
      this.decimals = opts.decimals ?? 0;
      this.nullable = Boolean(opts.nullable);
      this.placeholder = opts.placeholder || "";
      this.onChange = opts.onChange || (() => {});
      this.value = opts.value ?? 0;

      this.el.innerHTML = "";
      this.btnDec = document.createElement("button");
      this.btnDec.type = "button";
      this.btnDec.textContent = "−";
      this.btnDec.tabIndex = -1;

      this.input = document.createElement("input");
      this.input.type = "text";
      this.input.autocomplete = "off";

      this.btnInc = document.createElement("button");
      this.btnInc.type = "button";
      this.btnInc.textContent = "+";
      this.btnInc.tabIndex = -1;

      this.el.append(this.btnDec, this.input, this.btnInc);

      this._bindButton(this.btnDec, -1);
      this._bindButton(this.btnInc, +1);

      this.input.addEventListener("change", () => this._commitInput());
      this.input.addEventListener("keydown", (e) => {
        if (e.key === "ArrowUp") { e.preventDefault(); this.nudge(+1); }
        else if (e.key === "ArrowDown") { e.preventDefault(); this.nudge(-1); }
        else if (e.key === "Enter") { this._commitInput(); this.input.blur(); }
      });
      this.el.addEventListener("wheel", (e) => {
        e.preventDefault();
        this.nudge(e.deltaY < 0 ? +1 : -1);
      }, { passive: false });

      this.setValue(this.value, true);
    }

    _bindButton(btn, dir) {
      let holdTimeout = null;
      let holdInterval = null;
      const stop = () => {
        clearTimeout(holdTimeout);
        clearInterval(holdInterval);
      };
      btn.addEventListener("mousedown", (e) => {
        if (e.button !== 0) return;
        e.preventDefault();
        this.nudge(dir);
        holdTimeout = setTimeout(() => {
          holdInterval = setInterval(() => this.nudge(dir), 55);
        }, 320);
      });
      window.addEventListener("mouseup", stop);
      btn.addEventListener("mouseleave", stop);
    }

    _clamp(v) {
      const rounded = Number(v.toFixed(this.decimals));
      return Math.max(this.min, Math.min(this.max, rounded));
    }

    setPlaceholder(text) {
      this.placeholder = text;
      if (this.nullable && this.value == null) {
        this.input.value = text;
        this.input.classList.add("is-placeholder");
      }
    }

    setValue(v, silent = false) {
      if (this.nullable && (v == null || v === "")) {
        this.value = null;
        this.input.value = this.placeholder;
        this.input.classList.add("is-placeholder");
      } else {
        this.value = this._clamp(Number(v || 0));
        this.input.value = this.decimals > 0 ? this.value.toFixed(this.decimals) : String(this.value);
        this.input.classList.remove("is-placeholder");
      }
      if (!silent) this.onChange(this.value);
    }

    nudge(dir) {
      const base = this.value == null ? (this.min > 0 ? this.min : 0) : this.value;
      this.setValue(base + dir * this.step, false);
    }

    _commitInput() {
      const raw = this.input.value.trim().replace(",", ".");
      if (this.nullable && (raw === "" || raw.toLowerCase().startsWith("cfg"))) {
        this.setValue(null, false);
        return;
      }
      const parsed = parseFloat(raw);
      if (Number.isFinite(parsed)) {
        this.setValue(parsed, false);
      } else {
        this.setValue(this.value, true);
      }
    }
  }

  // --- App State ---
  const state = {
    config: null,
    levels: [],
    currentFilename: null,
    levelData: { name: "", weight: 100, bases: [], obstacles: [], blockedRegions: [], destructibleRegions: [] },
    undoStack: [],
    redoStack: [],
    dirty: false,
    updatingUI: false,
    expandedNodes: new Set(),
    collapsedGroups: new Set(),
  };

  const steppers = {};
  const $ = (id) => document.getElementById(id);

  let toastTimer = null;
  function showToast(msg) {
    const el = $("toast");
    el.textContent = msg;
    el.classList.remove("hidden");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.add("hidden"), 2200);
  }

  function setDirty(flag) {
    state.dirty = flag;
    $("dirtyBadge").classList.toggle("hidden", !flag);
  }

  function deepClone(obj) {
    return JSON.parse(JSON.stringify(obj));
  }

  function pushUndo() {
    state.undoStack.push(deepClone(state.levelData));
    if (state.undoStack.length > 60) state.undoStack.shift();
    state.redoStack = [];
    setDirty(true);
  }

  function undo() {
    if (!state.undoStack.length) return;
    state.redoStack.push(deepClone(state.levelData));
    state.levelData = state.undoStack.pop();
    canvas.setLevelData(state.levelData);
    canvas.clearSelection();
    setDirty(true);
    syncAllUI();
    showToast("↩ Späť");
  }

  function redo() {
    if (!state.redoStack.length) return;
    state.undoStack.push(deepClone(state.levelData));
    state.levelData = state.redoStack.pop();
    canvas.setLevelData(state.levelData);
    canvas.clearSelection();
    setDirty(true);
    syncAllUI();
    showToast("↪ Vpred");
  }

  // --- Canvas Initialization ---
  const canvas = new EditorCanvas($("editorCanvas"), {
    onSelectionChanged: () => syncInspectorAndOutliner(),
    onDataModified: () => {
      setDirty(true);
      syncInspectorAndOutliner();
    },
    onPushUndo: () => pushUndo(),
    onCursorMoved: (lx, ly) => {
      const sx = (lx >= 0 ? "+" : "") + lx.toFixed(1);
      const sy = (ly >= 0 ? "+" : "") + ly.toFixed(1);
      $("hudCoords").textContent = `X: ${sx}   Y: ${sy}`;
    },
    onZoomChanged: (z) => {
      $("hudZoomVal").textContent = `${Math.round(z * 100)}%`;
    },
    onQuickAddBase: (x, y) => addBaseAt(x, y),
  });

  // --- Entity Operations ---
  function nextId(prefix, list) {
    const used = new Set((list || []).map((it) => String(it.id || "")));
    let i = 1;
    while (used.has(`${prefix}${i}`)) i++;
    return `${prefix}${i}`;
  }

  function addBaseAt(x = 0, y = 0) {
    pushUndo();
    if (!Array.isArray(state.levelData.bases)) state.levelData.bases = [];
    const list = state.levelData.bases;
    list.push({ id: nextId("b", list), x, y, ownerId: 0, initialUnits: 10, type: "medium" });
    canvas.select("base", list.length - 1, -1);
  }

  function addObstacleAt(x = 0, y = 0) {
    pushUndo();
    if (!Array.isArray(state.levelData.obstacles)) state.levelData.obstacles = [];
    const list = state.levelData.obstacles;
    list.push({ id: nextId("obs", list), x, y, radius: 14, type: "rock" });
    canvas.select("obstacle", list.length - 1, -1);
  }

  function addBlockedAt(x = 0, y = 0, w = 80, h = 40) {
    pushUndo();
    if (!Array.isArray(state.levelData.blockedRegions)) state.levelData.blockedRegions = [];
    const list = state.levelData.blockedRegions;
    const hw = w / 2, hh = h / 2;
    list.push({
      id: nextId("blk", list),
      points: [
        { x: canvas.snap(x - hw), y: canvas.snap(y - hh) },
        { x: canvas.snap(x + hw), y: canvas.snap(y - hh) },
        { x: canvas.snap(x + hw), y: canvas.snap(y + hh) },
        { x: canvas.snap(x - hw), y: canvas.snap(y + hh) },
      ],
    });
    canvas.select("blocked", list.length - 1, -1);
  }

  function addDestructibleAt(x = 0, y = 0, w = 80, h = 40) {
    pushUndo();
    if (!Array.isArray(state.levelData.destructibleRegions)) state.levelData.destructibleRegions = [];
    const list = state.levelData.destructibleRegions;
    const cx = canvas.snap(x);
    const cy = canvas.snap(y);
    const hw = Math.round((w / 2) * 10) / 10;
    const hh = Math.round((h / 2) * 10) / 10;
    list.push({
      id: nextId("dst", list),
      x: cx,
      y: cy,
      points: [
        { x: -hw, y: -hh },
        { x: hw, y: -hh },
        { x: hw, y: hh },
        { x: -hw, y: hh },
      ],
    });
    canvas.select("destructible", list.length - 1, -1);
  }

  function deleteSelected() {
    const kind = canvas.selectedKind;
    const idx = canvas.selectedIndex;
    if (!kind || idx < 0) return;

    // Delete single selected vertex if active
    if (["base", "blocked", "destructible"].includes(kind) && canvas.selectedVertex >= 0) {
      const item = canvas.getSelectedItem();
      const key = kind === "base" ? "region" : "points";
      if (item && Array.isArray(item[key]) && canvas.selectedVertex < item[key].length) {
        pushUndo();
        item[key].splice(canvas.selectedVertex, 1);
        if (!item[key].length && kind === "base") delete item[key];
        canvas.select(kind, idx, -1);
        return;
      }
    }

    const map = {
      base: "bases",
      obstacle: "obstacles",
      blocked: "blockedRegions",
      destructible: "destructibleRegions",
    };
    const arr = state.levelData[map[kind]];
    if (Array.isArray(arr) && idx < arr.length) {
      pushUndo();
      arr.splice(idx, 1);
      canvas.clearSelection();
    }
  }

  function mirrorSelected(flipX, flipY) {
    const item = canvas.getSelectedItem();
    const kind = canvas.selectedKind;
    if (!item || !kind) return;
    pushUndo();

    if (kind === "base") {
      const list = state.levelData.bases;
      const c = deepClone(item);
      c.id = nextId("b", list);
      if (flipX) c.x = -Number(c.x);
      if (flipY) c.y = -Number(c.y);
      if (Array.isArray(c.region)) {
        for (const p of c.region) {
          if (flipX) p.x = -Number(p.x);
          if (flipY) p.y = -Number(p.y);
        }
      }
      list.push(c);
      canvas.select("base", list.length - 1, -1);
    } else if (kind === "obstacle") {
      const list = state.levelData.obstacles;
      const c = deepClone(item);
      c.id = nextId("obs", list);
      if (flipX) c.x = -Number(c.x);
      if (flipY) c.y = -Number(c.y);
      list.push(c);
      canvas.select("obstacle", list.length - 1, -1);
    } else if (kind === "blocked") {
      const list = state.levelData.blockedRegions;
      const c = deepClone(item);
      c.id = nextId("blk", list);
      for (const p of c.points || []) {
        if (flipX) p.x = -Number(p.x);
        if (flipY) p.y = -Number(p.y);
      }
      list.push(c);
      canvas.select("blocked", list.length - 1, -1);
    } else if (kind === "destructible") {
      const list = state.levelData.destructibleRegions;
      const c = deepClone(item);
      c.id = nextId("dst", list);
      if (flipX) c.x = -Number(c.x || 0);
      if (flipY) c.y = -Number(c.y || 0);
      for (const p of c.points || []) {
        if (flipX) p.x = -Number(p.x);
        if (flipY) p.y = -Number(p.y);
      }
      if (flipX !== flipY && c.angle != null) {
        c.angle = Math.round(-Number(c.angle) * 10) / 10;
      }
      list.push(c);
      canvas.select("destructible", list.length - 1, -1);
    }
  }

  function generateNgon(sides, radius) {
    const item = canvas.getSelectedItem();
    const kind = canvas.selectedKind;
    if (!item || !["base", "blocked", "destructible"].includes(kind)) return;
    pushUndo();
    let cx = 0, cy = 0;
    if (kind === "base") {
      cx = Number(item.x || 0);
      cy = Number(item.y || 0);
    } else if (kind === "blocked") {
      const pts = item.points || [];
      if (pts.length) {
        cx = pts.reduce((s, p) => s + Number(p.x || 0), 0) / pts.length;
        cy = pts.reduce((s, p) => s + Number(p.y || 0), 0) / pts.length;
      }
    }
    // For destructible regions, vertices are relative to logical center (0, 0)
    const newPts = [];
    for (let i = 0; i < sides; i++) {
      const ang = (2 * Math.PI * i) / sides - Math.PI / 2;
      newPts.push({
        x: canvas.snap(cx + Math.cos(ang) * radius),
        y: canvas.snap(cy + Math.sin(ang) * radius),
      });
    }
    if (kind === "base") item.region = newPts;
    else item.points = newPts;
    canvas.selectedVertex = -1;
    setDirty(true);
    syncInspectorAndOutliner();
    canvas.render();
  }

  function setRegionEditMode(enabled) {
    canvas.regionEditMode = enabled;
    $("hudMode").classList.toggle("hidden", !enabled);
    [$("btnEditBaseRegPts"), $("btnEditBlkPts"), $("btnEditDstPts")].forEach((b) => {
      b.classList.toggle("active", enabled);
    });
  }

  // --- API Calls ---
  async function loadConfig() {
    const res = await fetch("/api/config");
    const cfg = await res.json();
    state.config = cfg;
    canvas.setConfig(cfg);

    // Populate faction dropdown
    const sel = $("selBaseOwner");
    sel.innerHTML = "";
    for (const f of cfg.factions) {
      const opt = document.createElement("option");
      opt.value = String(f.id);
      opt.textContent = f.label;
      sel.appendChild(opt);
    }

    $("lblAvoid").textContent = `Avoid (${cfg.baseAvoidanceRadius}/${cfg.obstacleAvoidanceRadius})`;
    $("lblBaseRegTitle").textContent = `REGIÓN (${cfg.regionEnemySpeedMultiplier}x spomalenie)`;
    steppers.dstSize?.setPlaceholder(`cfg (${cfg.destructibleBlockSize})`);
    steppers.dstGap?.setPlaceholder(`cfg (${cfg.destructibleBlockGap})`);
  }

  async function refreshLevelList() {
    const res = await fetch("/api/levels");
    const json = await res.json();
    state.levels = json.levels || [];
    renderLevelList();
  }

  function confirmLeaveIfDirty() {
    if (!state.dirty || !state.currentFilename) return Promise.resolve(true);
    return new Promise((resolve) => {
      const modal = $("unsavedModal");
      const msg = $("unsavedModalMsg");
      const btnSave = $("btnModalSave");
      const btnDiscard = $("btnModalDiscard");
      const btnCancel = $("btnModalCancel");
      msg.textContent = `Level "${state.currentFilename}" má neuložené zmeny. Chceš ich pred opustením uložiť?`;
      modal.classList.remove("hidden");

      const cleanup = () => {
        modal.classList.add("hidden");
        btnSave.removeEventListener("click", onSave);
        btnDiscard.removeEventListener("click", onDiscard);
        btnCancel.removeEventListener("click", onCancel);
        modal.removeEventListener("click", onBackdrop);
        window.removeEventListener("keydown", onKey);
      };
      const onSave = async () => {
        cleanup();
        const ok = await saveCurrentLevel();
        resolve(ok);
      };
      const onDiscard = () => {
        cleanup();
        resolve(true);
      };
      const onCancel = () => {
        cleanup();
        resolve(false);
      };
      const onBackdrop = (e) => {
        if (e.target === modal) onCancel();
      };
      const onKey = (e) => {
        if (e.key === "Escape") {
          e.preventDefault();
          onCancel();
        }
      };

      btnSave.addEventListener("click", onSave);
      btnDiscard.addEventListener("click", onDiscard);
      btnCancel.addEventListener("click", onCancel);
      modal.addEventListener("click", onBackdrop);
      window.addEventListener("keydown", onKey);
    });
  }

  async function openLevel(filename, skipDirtyCheck = false) {
    if (!skipDirtyCheck && filename !== state.currentFilename) {
      const canLeave = await confirmLeaveIfDirty();
      if (!canLeave) return;
    }
    const res = await fetch(`/api/levels/${encodeURIComponent(filename)}`);
    if (!res.ok) return;
    const json = await res.json();
    state.currentFilename = json.filename;
    state.levelData = json.data;
    state.undoStack = [];
    state.redoStack = [];
    setDirty(false);
    $("hudFile").textContent = filename;
    canvas.setLevelData(state.levelData);
    canvas.clearSelection();
    renderLevelList();
    syncAllUI();
  }

  async function saveCurrentLevel() {
    if (!state.currentFilename) return false;
    const res = await fetch(`/api/levels/${encodeURIComponent(state.currentFilename)}`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ data: state.levelData }),
    });
    if (res.ok) {
      setDirty(false);
      await refreshLevelList();
      showToast(`✅ Uložené: ${state.currentFilename}`);
      return true;
    } else {
      showToast("❌ Chyba pri ukladaní!");
      return false;
    }
  }

  async function createNewLevel(duplicate = false) {
    const canLeave = await confirmLeaveIfDirty();
    if (!canLeave) return;
    let payload = {};
    if (duplicate && state.currentFilename) {
      const copy = deepClone(state.levelData);
      copy.name = `${copy.name || "Sector"} Copy`;
      payload = { template: copy };
    } else {
      const name = prompt("Zadaj názov nového levelu:", "New Sector");
      if (!name || !name.trim()) return;
      payload = { name: name.trim() };
    }
    const res = await fetch("/api/levels/new", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload),
    });
    if (res.ok) {
      const json = await res.json();
      await refreshLevelList();
      await openLevel(json.filename, true);
      showToast(`✨ Vytvorený: ${json.filename}`);
    }
  }

  // --- UI Rendering ---
  function renderLevelList() {
    const container = $("levelList");
    container.innerHTML = "";
    for (const lv of state.levels) {
      const div = document.createElement("div");
      div.className = "level-item" + (lv.filename === state.currentFilename ? " active" : "");
      div.innerHTML = `
        <span class="level-item-name">${lv.stem}: ${lv.name}</span>
        <span class="level-item-meta mono">w:${lv.weight}</span>
      `;
      div.addEventListener("click", () => openLevel(lv.filename));
      container.appendChild(div);
    }
  }

  function renderOutliner() {
    const container = $("outlinerList");
    container.innerHTML = "";

    const bases = state.levelData.bases || [];
    const obs = state.levelData.obstacles || [];
    const blks = state.levelData.blockedRegions || [];
    const dsts = state.levelData.destructibleRegions || [];

    const makeGroup = (groupKey, title, color) => {
      const collapsed = state.collapsedGroups.has(groupKey);
      const grp = document.createElement("div");
      grp.className = "outliner-group";
      const hdr = document.createElement("div");
      hdr.className = "outliner-group-hdr";
      hdr.style.color = color;
      hdr.innerHTML = `<span class="mono">${collapsed ? "▸" : "▾"}</span><span>${title}</span>`;
      hdr.addEventListener("click", () => {
        if (state.collapsedGroups.has(groupKey)) state.collapsedGroups.delete(groupKey);
        else state.collapsedGroups.add(groupKey);
        renderOutliner();
      });
      grp.appendChild(hdr);
      container.appendChild(grp);
      return collapsed ? null : grp;
    };

    const appendExpandableRow = (parentEl, nodeKey, hasChildren, isSelected, colorHex, idText, infoText, coordsText, onSelect, pts, kind, idx) => {
      const isExpanded = hasChildren && (state.expandedNodes.has(nodeKey) || (canvas.selectedKind === kind && canvas.selectedIndex === idx && canvas.selectedVertex >= 0));
      const row = document.createElement("div");
      row.className = "outliner-row" + (isSelected ? " active" : "");

      const left = document.createElement("div");
      left.className = "outliner-left";

      if (hasChildren) {
        const chev = document.createElement("button");
        chev.type = "button";
        chev.className = "outliner-chevron";
        chev.textContent = isExpanded ? "▾" : "▸";
        chev.title = isExpanded ? "Zbaliť vrcholy" : "Rozbaliť vrcholy";
        chev.addEventListener("click", (e) => {
          e.stopPropagation();
          if (state.expandedNodes.has(nodeKey)) state.expandedNodes.delete(nodeKey);
          else state.expandedNodes.add(nodeKey);
          renderOutliner();
        });
        left.appendChild(chev);
      } else {
        const sp = document.createElement("span");
        sp.className = "outliner-chevron-spacer";
        left.appendChild(sp);
      }

      const idSpan = document.createElement("span");
      idSpan.className = "outliner-id";
      if (colorHex) idSpan.style.color = colorHex;
      idSpan.textContent = idText;
      left.appendChild(idSpan);

      const infoSpan = document.createElement("span");
      infoSpan.className = "outliner-info";
      infoSpan.textContent = infoText;

      const coordsSpan = document.createElement("span");
      coordsSpan.className = "outliner-coords mono";
      coordsSpan.textContent = coordsText;

      row.append(left, infoSpan, coordsSpan);
      row.addEventListener("click", onSelect);
      parentEl.appendChild(row);

      if (hasChildren && isExpanded) {
        const vWrap = document.createElement("div");
        vWrap.className = "outliner-vertices";
        pts.forEach((pt, vi) => {
          const vr = document.createElement("div");
          const vSel = canvas.selectedKind === kind && canvas.selectedIndex === idx && canvas.selectedVertex === vi;
          vr.className = "outliner-vrow" + (vSel ? " active" : "");
          vr.innerHTML = `<span>v${vi}</span><span class="mono">${Math.round(pt.x)},${Math.round(pt.y)}</span>`;
          vr.addEventListener("click", (e) => {
            e.stopPropagation();
            state.expandedNodes.add(nodeKey);
            canvas.select(kind, idx, vi);
          });
          vWrap.appendChild(vr);
        });
        parentEl.appendChild(vWrap);
      }
    };

    // 1. Bases
    const gBases = makeGroup("bases", `🏰 BASES (${bases.length})`, "#FFC629");
    if (gBases) {
      bases.forEach((b, i) => {
        const fac = canvas.getFaction(b.ownerId);
        const isSel = canvas.selectedKind === "base" && canvas.selectedIndex === i && canvas.selectedVertex < 0;
        const t = String(b.type || "medium")[0].toUpperCase();
        const reg = Array.isArray(b.region) ? b.region : [];
        const regBadge = reg.length ? `•${reg.length}b` : "";
        appendExpandableRow(
          gBases,
          `base:${i}`,
          reg.length > 0,
          isSel,
          fac.primary,
          b.id || `b${i + 1}`,
          `F${b.ownerId}•${t}•${b.initialUnits}u${regBadge}`,
          `${Math.round(b.x)},${Math.round(b.y)}`,
          () => canvas.select("base", i, -1),
          reg,
          "base",
          i
        );
      });
    }

    // 2. Obstacles
    const gObs = makeGroup("obstacles", `🪨 OBSTACLES (${obs.length})`, "#94A3B8");
    if (gObs) {
      obs.forEach((o, i) => {
        const isSel = canvas.selectedKind === "obstacle" && canvas.selectedIndex === i;
        const isAttr = String(o.type || "rock").toLowerCase() === "attractor";
        appendExpandableRow(
          gObs,
          `obs:${i}`,
          false,
          isSel,
          isAttr ? "#22C55E" : "#FF3366",
          o.id || `obs${i + 1}`,
          `${isAttr ? "attr" : "rep"} r=${o.radius ?? 13}`,
          `${Math.round(o.x)},${Math.round(o.y)}`,
          () => canvas.select("obstacle", i, -1),
          [],
          "obstacle",
          i
        );
      });
    }

    // 3. Blocked Regions
    const gBlk = makeGroup("blocked", `🚫 BLOCKED (${blks.length})`, "#FF3366");
    if (gBlk) {
      blks.forEach((br, i) => {
        const pts = br.points || [];
        const isSel = canvas.selectedKind === "blocked" && canvas.selectedIndex === i && canvas.selectedVertex < 0;
        appendExpandableRow(
          gBlk,
          `blocked:${i}`,
          pts.length > 0,
          isSel,
          "#FB7185",
          br.id || `blk${i + 1}`,
          `${pts.length}b`,
          "",
          () => canvas.select("blocked", i, -1),
          pts,
          "blocked",
          i
        );
      });
    }

    // 4. Destructible Regions
    const gDst = makeGroup("destructible", `🧱 BLOCKS (${dsts.length})`, "#F59E0B");
    if (gDst) {
      dsts.forEach((dr, i) => {
        const pts = dr.points || [];
        const wpts = getDestructibleWorldPoints(dr);
        const lcx = Number(dr.x || 0), lcy = Number(dr.y || 0);
        const hp = Math.max(1, Number(dr.hp || state.config?.destructibleBlockDefaultHp || 1));
        const tiles = computeDestructibleBlocks(
          wpts, dr.angle, dr.blockSize, dr.gap, state.config || {}, dr.alignX, dr.alignY, dr.originMode, { x: lcx, y: lcy }, dr.staggerAxis, dr.staggerParity
        ).length;
        const isSel = canvas.selectedKind === "destructible" && canvas.selectedIndex === i && canvas.selectedVertex < 0;
        appendExpandableRow(
          gDst,
          `destructible:${i}`,
          pts.length > 0,
          isSel,
          "#FCD34D",
          dr.id || `dst${i + 1}`,
          `${tiles}☐${hp > 1 ? `•${hp}hp` : ""}`,
          `${Math.round(lcx)},${Math.round(lcy)}`,
          () => canvas.select("destructible", i, -1),
          pts,
          "destructible",
          i
        );
      });
    }
  }

  function syncAllUI() {
    state.updatingUI = true;
    $("inpLevelName").value = state.levelData.name || "";
    steppers.levelWeight.setValue(state.levelData.weight ?? state.config?.defaultLevelWeight ?? 100, true);
    steppers.starTime2.setValue(state.levelData.starTime2Sec ?? state.config?.defaultStarTime2Sec ?? 60, true);
    steppers.starTime3.setValue(state.levelData.starTime3Sec ?? state.config?.defaultStarTime3Sec ?? 35, true);
    steppers.shieldMoves1.setValue(state.levelData.shieldMoves1 ?? state.config?.defaultShieldMoves1 ?? 28, true);
    steppers.shieldMoves2.setValue(state.levelData.shieldMoves2 ?? state.config?.defaultShieldMoves2 ?? 18, true);
    steppers.shieldMoves3.setValue(state.levelData.shieldMoves3 ?? state.config?.defaultShieldMoves3 ?? 10, true);
    state.updatingUI = false;
    syncInspectorAndOutliner();
  }

  function syncInspectorAndOutliner() {
    state.updatingUI = true;
    const item = canvas.getSelectedItem();
    const kind = canvas.selectedKind;

    $("cardEmpty").classList.toggle("hidden", Boolean(item));
    $("cardBase").classList.toggle("hidden", kind !== "base" || !item);
    $("cardObstacle").classList.toggle("hidden", kind !== "obstacle" || !item);
    $("cardBlocked").classList.toggle("hidden", kind !== "blocked" || !item);
    $("cardDestructible").classList.toggle("hidden", kind !== "destructible" || !item);

    if (kind === "base" && item) {
      $("inpBaseId").value = item.id || "";
      $("selBaseType").value = (item.type || "medium").toLowerCase();
      $("selBaseOwner").value = String(item.ownerId ?? 0);
      $("badgeBaseInfo").textContent = (item.type || "medium").toLowerCase();
      steppers.baseX.setValue(item.x ?? 0, true);
      steppers.baseY.setValue(item.y ?? 0, true);
      steppers.baseUnits.setValue(item.initialUnits ?? 10, true);
      $("badgeBaseRegPts").textContent = `${(item.region || []).length}b`;
    } else if (kind === "obstacle" && item) {
      $("inpObsId").value = item.id || "";
      $("selObsType").value = String(item.type || "rock").toLowerCase() === "attractor" ? "attractor" : "rock";
      steppers.obsRadius.setValue(item.radius ?? 13, true);
      steppers.obsX.setValue(item.x ?? 0, true);
      steppers.obsY.setValue(item.y ?? 0, true);
    } else if (kind === "blocked" && item) {
      $("inpBlkId").value = item.id || "";
      $("badgeBlkPts").textContent = `${(item.points || []).length}b`;
    } else if (kind === "destructible" && item) {
      $("inpDstId").value = item.id || "";
      const lcx = Number(item.x ?? 0);
      const lcy = Number(item.y ?? 0);
      steppers.dstX.setValue(lcx, true);
      steppers.dstY.setValue(lcy, true);
      const defOriginMode = state.config?.destructibleBlockDefaultOriginMode || "physical";
      $("selDstOriginMode").value = (item.originMode || defOriginMode).toLowerCase();
      const defAlignX = state.config?.destructibleBlockDefaultAlignX || "block";
      const defAlignY = state.config?.destructibleBlockDefaultAlignY || "block";
      $("selDstAlignX").value = (item.alignX || defAlignX).toLowerCase();
      $("selDstAlignY").value = (item.alignY || defAlignY).toLowerCase();
      const defStaggerAxis = state.config?.destructibleBlockDefaultStaggerAxis || "none";
      const defStaggerParity = state.config?.destructibleBlockDefaultStaggerParity || "odd";
      $("selDstStaggerAxis").value = (item.staggerAxis || defStaggerAxis).toLowerCase();
      $("selDstStaggerParity").value = (item.staggerParity || defStaggerParity).toLowerCase();
      const hp = Math.max(1, Number(item.hp ?? state.config?.destructibleBlockDefaultHp ?? 1));
      const ang = Number(item.angle ?? 0);
      steppers.dstHp.setValue(hp, true);
      steppers.dstAngle.setValue(ang, true);
      steppers.dstSize.setValue(item.blockSize != null ? Number(item.blockSize) : null, true);
      steppers.dstGap.setValue(item.gap != null ? Number(item.gap) : null, true);
      const pts = item.points || [];
      const wpts = getDestructibleWorldPoints(item);
      const tiles = computeDestructibleBlocks(
        wpts, ang, item.blockSize, item.gap, state.config || {}, item.alignX, item.alignY, item.originMode, { x: lcx, y: lcy }, item.staggerAxis, item.staggerParity
      ).length;
      $("badgeDstInfo").textContent = `${pts.length}b • ${tiles}☐`;
    }

    state.updatingUI = false;
    renderOutliner();
  }

  function applyInspectorChanges() {
    if (state.updatingUI) return;
    const item = canvas.getSelectedItem();
    const kind = canvas.selectedKind;
    if (!item || !kind) return;

    setDirty(true);
    if (kind === "base") {
      const oldX = Number(item.x || 0), oldY = Number(item.y || 0);
      const nx = steppers.baseX.value, ny = steppers.baseY.value;
      const dx = nx - oldX, dy = ny - oldY;
      item.id = $("inpBaseId").value.trim() || "b";
      item.type = $("selBaseType").value;
      item.ownerId = Number($("selBaseOwner").value);
      item.x = nx;
      item.y = ny;
      item.initialUnits = steppers.baseUnits.value;
      $("badgeBaseInfo").textContent = item.type;
      if (canvas.moveRegionWithBase && Array.isArray(item.region) && (dx !== 0 || dy !== 0)) {
        for (const pt of item.region) {
          pt.x = Math.round((Number(pt.x) + dx) * 10) / 10;
          pt.y = Math.round((Number(pt.y) + dy) * 10) / 10;
        }
      }
    } else if (kind === "obstacle") {
      item.id = $("inpObsId").value.trim() || "obs";
      item.type = $("selObsType").value || "rock";
      item.radius = steppers.obsRadius.value;
      item.x = steppers.obsX.value;
      item.y = steppers.obsY.value;
    } else if (kind === "blocked") {
      item.id = $("inpBlkId").value.trim() || "blk";
    } else if (kind === "destructible") {
      item.id = $("inpDstId").value.trim() || "dst";
      item.x = steppers.dstX.value;
      item.y = steppers.dstY.value;

      const defOriginMode = state.config?.destructibleBlockDefaultOriginMode || "physical";
      const originMode = $("selDstOriginMode").value;
      if (originMode === defOriginMode) delete item.originMode; else item.originMode = originMode;

      const defAlignX = state.config?.destructibleBlockDefaultAlignX || "block";
      const defAlignY = state.config?.destructibleBlockDefaultAlignY || "block";
      const alignX = $("selDstAlignX").value;
      const alignY = $("selDstAlignY").value;
      if (alignX === defAlignX) delete item.alignX; else item.alignX = alignX;
      if (alignY === defAlignY) delete item.alignY; else item.alignY = alignY;

      const defStaggerAxis = state.config?.destructibleBlockDefaultStaggerAxis || "none";
      const defStaggerParity = state.config?.destructibleBlockDefaultStaggerParity || "odd";
      const staggerAxis = $("selDstStaggerAxis").value;
      const staggerParity = $("selDstStaggerParity").value;
      if (staggerAxis === defStaggerAxis) delete item.staggerAxis; else item.staggerAxis = staggerAxis;
      if (staggerParity === defStaggerParity) delete item.staggerParity; else item.staggerParity = staggerParity;

      const defHp = state.config?.destructibleBlockDefaultHp ?? 1;
      const hp = steppers.dstHp.value;
      if (hp === defHp) delete item.hp; else item.hp = hp;

      const ang = steppers.dstAngle.value;
      if (Math.abs(ang) < 1e-6) delete item.angle; else item.angle = ang;

      const sz = steppers.dstSize.value;
      if (sz == null || sz <= 0) delete item.blockSize; else item.blockSize = sz;

      const gp = steppers.dstGap.value;
      if (gp == null || gp < 0) delete item.gap; else item.gap = gp;

      const pts = item.points || [];
      const wpts = getDestructibleWorldPoints(item);
      const tiles = computeDestructibleBlocks(
        wpts, ang, item.blockSize, item.gap, state.config || {}, item.alignX, item.alignY, item.originMode, { x: item.x, y: item.y }, item.staggerAxis, item.staggerParity
      ).length;
      $("badgeDstInfo").textContent = `${pts.length}b • ${tiles}☐`;
    }

    renderOutliner();
    canvas.render();
  }

  // --- Wire Up Steppers & Label Scrubbing ---
  function initSteppers() {
    steppers.levelWeight = new NumStepper($("numLevelWeight"), {
      min: 0, max: 10000, step: 10, decimals: 0, value: 100,
      onChange: (v) => { if (!state.updatingUI) { state.levelData.weight = v; setDirty(true); } },
    });
    steppers.starTime2 = new NumStepper($("numStarTime2"), {
      min: 1, max: 600, step: 5, decimals: 0, value: 60,
      onChange: (v) => { if (!state.updatingUI) { state.levelData.starTime2Sec = v; setDirty(true); } },
    });
    steppers.starTime3 = new NumStepper($("numStarTime3"), {
      min: 1, max: 600, step: 5, decimals: 0, value: 35,
      onChange: (v) => { if (!state.updatingUI) { state.levelData.starTime3Sec = v; setDirty(true); } },
    });
    steppers.shieldMoves1 = new NumStepper($("numShieldMoves1"), {
      min: 1, max: 300, step: 1, decimals: 0, value: 28,
      onChange: (v) => { if (!state.updatingUI) { state.levelData.shieldMoves1 = v; setDirty(true); } },
    });
    steppers.shieldMoves2 = new NumStepper($("numShieldMoves2"), {
      min: 1, max: 200, step: 1, decimals: 0, value: 18,
      onChange: (v) => { if (!state.updatingUI) { state.levelData.shieldMoves2 = v; setDirty(true); } },
    });
    steppers.shieldMoves3 = new NumStepper($("numShieldMoves3"), {
      min: 1, max: 200, step: 1, decimals: 0, value: 10,
      onChange: (v) => { if (!state.updatingUI) { state.levelData.shieldMoves3 = v; setDirty(true); } },
    });
    steppers.snapStep = new NumStepper($("numSnapStep"), {
      min: 1, max: 50, step: 5, decimals: 0, value: 5,
      onChange: (v) => { canvas.snapStep = v; },
    });
    steppers.baseX = new NumStepper($("numBaseX"), { min: -1000, max: 1000, step: 5, decimals: 1, onChange: applyInspectorChanges });
    steppers.baseY = new NumStepper($("numBaseY"), { min: -1000, max: 1000, step: 5, decimals: 1, onChange: applyInspectorChanges });
    steppers.baseUnits = new NumStepper($("numBaseUnits"), { min: 0, max: 500, step: 1, decimals: 0, onChange: applyInspectorChanges });
    steppers.baseNgonSides = new NumStepper($("numBaseNgonSides"), { min: 3, max: 24, step: 1, decimals: 0, value: 6 });
    steppers.baseNgonRad = new NumStepper($("numBaseNgonRad"), { min: 20, max: 220, step: 5, decimals: 0, value: 60 });

    steppers.obsRadius = new NumStepper($("numObsRadius"), { min: 6, max: 120, step: 1, decimals: 1, onChange: applyInspectorChanges });
    steppers.obsX = new NumStepper($("numObsX"), { min: -1000, max: 1000, step: 5, decimals: 1, onChange: applyInspectorChanges });
    steppers.obsY = new NumStepper($("numObsY"), { min: -1000, max: 1000, step: 5, decimals: 1, onChange: applyInspectorChanges });

    steppers.blkNgonSides = new NumStepper($("numBlkNgonSides"), { min: 3, max: 24, step: 1, decimals: 0, value: 4 });
    steppers.blkNgonRad = new NumStepper($("numBlkNgonRad"), { min: 15, max: 300, step: 5, decimals: 0, value: 50 });

    steppers.dstX = new NumStepper($("numDstX"), { min: -1000, max: 1000, step: 5, decimals: 1, value: 0, onChange: applyInspectorChanges });
    steppers.dstY = new NumStepper($("numDstY"), { min: -1000, max: 1000, step: 5, decimals: 1, value: 0, onChange: applyInspectorChanges });
    steppers.dstHp = new NumStepper($("numDstHp"), { min: 1, max: 20, step: 1, decimals: 0, value: 1, onChange: applyInspectorChanges });
    steppers.dstAngle = new NumStepper($("numDstAngle"), { min: -180, max: 180, step: 15, decimals: 0, value: 0, onChange: applyInspectorChanges });
    steppers.dstSize = new NumStepper($("numDstSize"), { min: 2, max: 40, step: 0.5, decimals: 1, nullable: true, placeholder: "cfg", onChange: applyInspectorChanges });
    steppers.dstGap = new NumStepper($("numDstGap"), { min: 0, max: 20, step: 0.5, decimals: 1, nullable: true, placeholder: "cfg", onChange: applyInspectorChanges });
    steppers.dstNgonSides = new NumStepper($("numDstNgonSides"), { min: 3, max: 24, step: 1, decimals: 0, value: 4 });
    steppers.dstNgonRad = new NumStepper($("numDstNgonRad"), { min: 15, max: 300, step: 5, decimals: 0, value: 50 });

    // Blender/Unity-style horizontal drag-scrubbing on labels!
    const idToStepper = {
      numLevelWeight: steppers.levelWeight,
      numStarTime2: steppers.starTime2, numStarTime3: steppers.starTime3,
      numShieldMoves1: steppers.shieldMoves1, numShieldMoves2: steppers.shieldMoves2, numShieldMoves3: steppers.shieldMoves3,
      numBaseX: steppers.baseX, numBaseY: steppers.baseY, numBaseUnits: steppers.baseUnits,
      numBaseNgonSides: steppers.baseNgonSides, numBaseNgonRad: steppers.baseNgonRad,
      numObsRadius: steppers.obsRadius, numObsX: steppers.obsX, numObsY: steppers.obsY,
      numBlkNgonSides: steppers.blkNgonSides, numBlkNgonRad: steppers.blkNgonRad,
      numDstX: steppers.dstX, numDstY: steppers.dstY,
      numDstHp: steppers.dstHp, numDstAngle: steppers.dstAngle, numDstSize: steppers.dstSize,
      numDstGap: steppers.dstGap, numDstNgonSides: steppers.dstNgonSides, numDstNgonRad: steppers.dstNgonRad,
    };

    document.querySelectorAll(".scrub-lbl").forEach((lbl) => {
      const target = idToStepper[lbl.dataset.for];
      if (!target) return;
      lbl.addEventListener("mousedown", (e) => {
        if (e.button !== 0) return;
        e.preventDefault();
        const startX = e.clientX;
        const startVal = target.value == null ? (target.min > 0 ? target.min : 0) : target.value;
        const onMove = (ev) => {
          const deltaSteps = Math.round((ev.clientX - startX) / 8);
          target.setValue(startVal + deltaSteps * target.step, false);
        };
        const onUp = () => {
          window.removeEventListener("mousemove", onMove);
          window.removeEventListener("mouseup", onUp);
        };
        window.addEventListener("mousemove", onMove);
        window.addEventListener("mouseup", onUp);
      });
    });
  }

  function bindUIEvents() {
    $("btnSave").addEventListener("click", saveCurrentLevel);
    $("btnUndo").addEventListener("click", undo);
    $("btnRedo").addEventListener("click", redo);
    $("btnAddBase").addEventListener("click", () => addBaseAt(0, 0));
    $("btnAddObs").addEventListener("click", () => addObstacleAt(0, 0));
    $("btnAddBlk").addEventListener("click", () => addBlockedAt(0, 0));
    $("btnAddDst").addEventListener("click", () => addDestructibleAt(0, 0));
    $("btnMirrorX").addEventListener("click", () => mirrorSelected(true, false));
    $("btnMirrorY").addEventListener("click", () => mirrorSelected(false, true));
    $("btnMirrorXY").addEventListener("click", () => mirrorSelected(true, true));
    $("btnDelete").addEventListener("click", deleteSelected);

    $("btnReloadCfg").addEventListener("click", async () => {
      await loadConfig();
      syncInspectorAndOutliner();
      showToast("⟳ GameConfig.kt zosynchronizovaný");
    });

    $("btnNewLevel").addEventListener("click", () => createNewLevel(false));
    $("btnDupLevel").addEventListener("click", () => createNewLevel(true));

    document.querySelectorAll(".chip-btn[data-add]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const k = btn.dataset.add;
        if (k === "base") addBaseAt(0, 0);
        else if (k === "obstacle") addObstacleAt(0, 0);
        else if (k === "blocked") addBlockedAt(0, 0);
        else if (k === "destructible") addDestructibleAt(0, 0);
      });
    });

    // Zoom HUD
    $("btnZoomIn").addEventListener("click", () => canvas.setZoom(canvas.zoom * 1.18));
    $("btnZoomOut").addEventListener("click", () => canvas.setZoom(canvas.zoom / 1.18));
    $("btnZoomReset").addEventListener("click", () => canvas.resetView());

    // View options
    $("chkSnap").addEventListener("change", (e) => { canvas.snapToGrid = e.target.checked; });
    $("chkAvoid").addEventListener("change", (e) => { canvas.showAvoidance = e.target.checked; canvas.render(); });
    $("chkCoords").addEventListener("change", (e) => { canvas.showCoords = e.target.checked; canvas.render(); });
    $("chkMoveRegWithBase").addEventListener("change", (e) => { canvas.moveRegionWithBase = e.target.checked; });

    // Warn before closing/reloading browser tab if there are unsaved changes
    window.addEventListener("beforeunload", (e) => {
      if (state.dirty) {
        e.preventDefault();
        e.returnValue = "";
      }
    });

    // Level & Inspector inputs
    $("inpLevelName").addEventListener("input", (e) => {
      if (!state.updatingUI) { state.levelData.name = e.target.value; setDirty(true); }
    });
    ["inpBaseId", "selBaseType", "selBaseOwner", "inpObsId", "selObsType", "inpBlkId", "inpDstId", "selDstOriginMode", "selDstAlignX", "selDstAlignY", "selDstStaggerAxis", "selDstStaggerParity"].forEach((id) => {
      $(id).addEventListener("input", applyInspectorChanges);
      $(id).addEventListener("change", applyInspectorChanges);
    });

    // Region buttons
    $("btnGenBaseNgon").addEventListener("click", () => generateNgon(steppers.baseNgonSides.value, steppers.baseNgonRad.value));
    $("btnClearBaseReg").addEventListener("click", () => {
      const item = canvas.getSelectedItem();
      if (canvas.selectedKind === "base" && item && item.region) {
        pushUndo();
        delete item.region;
        canvas.selectedVertex = -1;
        syncInspectorAndOutliner();
        canvas.render();
      }
    });
    $("btnGenBlkNgon").addEventListener("click", () => generateNgon(steppers.blkNgonSides.value, steppers.blkNgonRad.value));
    $("btnGenDstNgon").addEventListener("click", () => generateNgon(steppers.dstNgonSides.value, steppers.dstNgonRad.value));

    [$("btnEditBaseRegPts"), $("btnEditBlkPts"), $("btnEditDstPts")].forEach((b) => {
      b.addEventListener("click", () => setRegionEditMode(!canvas.regionEditMode));
    });

    $("btnResetDstSize").addEventListener("click", () => steppers.dstSize.setValue(null, false));
    $("btnResetDstGap").addEventListener("click", () => steppers.dstGap.setValue(null, false));

    // Global Keyboard Shortcuts
    window.addEventListener("keydown", (e) => {
      const tag = (document.activeElement?.tagName || "").toLowerCase();
      const inInput = tag === "input" || tag === "textarea" || tag === "select";

      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s") {
        e.preventDefault();
        saveCurrentLevel();
        return;
      }
      if (!inInput && (e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "z") {
        e.preventDefault();
        if (e.shiftKey) redo(); else undo();
        return;
      }
      if (!inInput && (e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "y") {
        e.preventDefault();
        redo();
        return;
      }
      if (inInput) return;

      if (e.code === "Space") {
        e.preventDefault();
        canvas.spaceDown = true;
        canvas.canvas.style.cursor = "grab";
        return;
      }
      if (e.key === "Delete" || e.key === "Backspace") {
        e.preventDefault();
        deleteSelected();
      } else if (e.key.toLowerCase() === "b") {
        addBaseAt(canvas.snap(canvas.hoverLX), canvas.snap(canvas.hoverLY));
      } else if (e.key.toLowerCase() === "o") {
        addObstacleAt(canvas.snap(canvas.hoverLX), canvas.snap(canvas.hoverLY));
      } else if (e.key.toLowerCase() === "r") {
        addBlockedAt(canvas.snap(canvas.hoverLX), canvas.snap(canvas.hoverLY));
      } else if (e.key.toLowerCase() === "d") {
        addDestructibleAt(canvas.snap(canvas.hoverLX), canvas.snap(canvas.hoverLY));
      } else if (e.key === "0") {
        canvas.resetView();
      } else if (e.key === "Escape") {
        setRegionEditMode(false);
        canvas.clearSelection();
      }
    });

    window.addEventListener("keyup", (e) => {
      if (e.code === "Space") {
        canvas.spaceDown = false;
        canvas.canvas.style.cursor = "crosshair";
      }
    });
  }

  // --- Resizable 4-Column Layout ---
  function initColumnResizers() {
    const STORAGE_KEY = "wargame_editor_col_widths_v1";
    const limits = {
      colLevels: { min: 140, max: 420 },
      colOutliner: { min: 160, max: 460 },
      colInspector: { min: 245, max: 520 },
    };

    try {
      const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) || "{}");
      for (const [colId, width] of Object.entries(saved)) {
        const el = $(colId);
        const lim = limits[colId];
        if (el && lim && Number.isFinite(width)) {
          el.style.width = `${Math.max(lim.min, Math.min(lim.max, width))}px`;
        }
      }
    } catch (_) {}

    const saveWidths = () => {
      try {
        const data = {};
        for (const colId of Object.keys(limits)) {
          const el = $(colId);
          if (el) data[colId] = Math.round(el.getBoundingClientRect().width);
        }
        localStorage.setItem(STORAGE_KEY, JSON.stringify(data));
      } catch (_) {}
    };

    document.querySelectorAll(".col-resizer").forEach((handle) => {
      const leftId = handle.dataset.left;
      const rightId = handle.dataset.right;
      const targetId = leftId || rightId;
      const targetEl = $(targetId);
      const lim = limits[targetId];
      if (!targetEl || !lim) return;

      handle.addEventListener("mousedown", (e) => {
        if (e.button !== 0) return;
        e.preventDefault();
        const startX = e.clientX;
        const startW = targetEl.getBoundingClientRect().width;
        handle.classList.add("dragging");
        document.body.style.cursor = "col-resize";

        const onMove = (ev) => {
          const dx = ev.clientX - startX;
          const nextW = leftId ? startW + dx : startW - dx;
          const clamped = Math.max(lim.min, Math.min(lim.max, nextW));
          targetEl.style.width = `${clamped}px`;
          canvas.resize();
        };

        const onUp = () => {
          handle.classList.remove("dragging");
          document.body.style.cursor = "";
          window.removeEventListener("mousemove", onMove);
          window.removeEventListener("mouseup", onUp);
          saveWidths();
          canvas.resize();
        };

        window.addEventListener("mousemove", onMove);
        window.addEventListener("mouseup", onUp);
      });
    });

    canvas.resize();
  }

  // --- Bootstrap ---
  async function boot() {
    initColumnResizers();
    initSteppers();
    bindUIEvents();
    await loadConfig();
    await refreshLevelList();
    if (state.levels.length > 0) {
      await openLevel(state.levels[0].filename);
    }
  }

  boot();
})();

