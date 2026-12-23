// Trophy web dashboard. Plain ES module, no build step. All data is inserted with
// textContent / DOM APIs, never innerHTML, so names typed in the app can't inject markup.

const TOKEN_KEY = "trophy.token";
const UNIT_KEY = "trophy.unit";
const LB_PER_KG = 2.2046226218;
const zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
const numberFmt = new Intl.NumberFormat(undefined, { maximumFractionDigits: 1 });
const wholeFmt = new Intl.NumberFormat(undefined, { maximumFractionDigits: 0 });

// The server sends kg; this unit only changes what is shown. Remembered per browser.
let unit = localStorage.getItem(UNIT_KEY) === "lb" ? "lb" : "kg";
/** kg → the display unit, rounded to one decimal so charts and tables agree. */
const toUnit = (kg) => Math.round((unit === "lb" ? kg * LB_PER_KG : kg) * 10) / 10;
/** A weight already in the display unit: 176.4 → "176.4 lb". */
const unitFmt = (value) => `${numberFmt.format(value)} ${unit}`;
const weightFmt = (kg) => unitFmt(toUnit(kg));
const volumeFmt = (kg) => `${wholeFmt.format(toUnit(kg))} ${unit}`;
const dateFmt = new Intl.DateTimeFormat(undefined, { dateStyle: "medium" });
const shortDateFmt = new Intl.DateTimeFormat(undefined, { month: "short", day: "numeric" });

const $ = (id) => document.getElementById(id);
const charts = {};
let state = { summary: null, exercises: [], progress: null, sessions: [], oldestSession: null };

// ---------- API ----------

class Unauthorized extends Error {}

async function api(path, options = {}) {
  const token = sessionStorage.getItem(TOKEN_KEY);
  const response = await fetch(path, {
    ...options,
    headers: {
      "Content-Type": "application/json",
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...options.headers,
    },
  });
  if (response.status === 401) throw new Unauthorized();
  const body = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(body.error || `Request failed (${response.status})`);
  return body;
}

// ---------- Views ----------

function showLogin(message) {
  sessionStorage.removeItem(TOKEN_KEY);
  $("dashboard-view").hidden = true;
  $("login-view").hidden = false;
  const error = $("login-error");
  error.hidden = !message;
  error.textContent = message || "";
}

async function showDashboard() {
  $("login-view").hidden = true;
  $("dashboard-view").hidden = false;
  try {
    const [me, summary, exercises, sessions] = await Promise.all([
      api("/api/me"),
      api(`/api/stats/summary?tz=${encodeURIComponent(zone)}`),
      api("/api/stats/exercises"),
      api("/api/sessions?limit=10"),
    ]);
    state.summary = summary;
    state.exercises = exercises;
    $("nickname").textContent = `${me.nickname} · ${me.email}`;
    renderTiles(summary);
    $("empty-note").hidden = summary.totalSessions > 0;
    renderWeekCharts(summary.weeks);
    renderExerciseSelect(exercises);
    renderRecords(exercises);
    state.sessions = [];
    $("recent-list").replaceChildren();
    appendSessions(sessions);
  } catch (e) {
    if (e instanceof Unauthorized) showLogin("Your session expired. Sign in again.");
    else showError(e);
  }
}

function showError(e) {
  console.error(e);
  const note = $("empty-note");
  note.hidden = false;
  note.textContent = `Couldn't load your stats: ${e.message}`;
}

// ---------- Tiles ----------

function renderTiles(summary) {
  $("kpi-month").textContent = numberFmt.format(summary.sessionsThisMonth);
  $("kpi-streak").textContent = `${summary.streakWeeks} ${summary.streakWeeks === 1 ? "week" : "weeks"}`;
  $("kpi-total").textContent = numberFmt.format(summary.totalSessions);
  $("kpi-volume").textContent = volumeFmt(summary.totalVolumeKg);
}

// ---------- Charts ----------

function cssVar(name) {
  return getComputedStyle(document.querySelector(".viz-root")).getPropertyValue(name).trim();
}

function theme() {
  return {
    s1: cssVar("--series-1"),
    s2: cssVar("--series-2"),
    text: cssVar("--text-primary"),
    muted: cssVar("--text-secondary"),
    grid: cssVar("--gridline"),
    base: cssVar("--baseline"),
    surface: cssVar("--surface-1"),
  };
}

/** Vertical hairline at the hovered x, so readers aim at a date, not a 2px line. */
const crosshair = {
  id: "crosshair",
  afterDatasetsDraw(chart) {
    const active = chart.tooltip?.getActiveElements?.() ?? [];
    if (!active.length) return;
    const { ctx, chartArea } = chart;
    const x = active[0].element.x;
    ctx.save();
    ctx.strokeStyle = theme().base;
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.moveTo(x, chartArea.top);
    ctx.lineTo(x, chartArea.bottom);
    ctx.stroke();
    ctx.restore();
  },
};

/** Names each line at its last point (direct labels for <= 4 series). */
const endLabels = {
  id: "endLabels",
  afterDatasetsDraw(chart) {
    const { ctx } = chart;
    const t = theme();
    const placed = [];
    chart.data.datasets.forEach((dataset, i) => {
      const meta = chart.getDatasetMeta(i);
      const last = meta.data[meta.data.length - 1];
      if (!last || meta.hidden) return;
      let y = last.y;
      // Nudge apart labels that would overlap.
      for (const other of placed) if (Math.abs(other - y) < 14) y = other + (y >= other ? 14 : -14);
      placed.push(y);
      ctx.save();
      ctx.font = "12px system-ui, -apple-system, 'Segoe UI', sans-serif";
      ctx.fillStyle = t.text;
      ctx.textBaseline = "middle";
      ctx.fillText(dataset.label, last.x + 8, y);
      ctx.restore();
    });
  },
};

function baseOptions(t, { yTitle }) {
  return {
    responsive: true,
    maintainAspectRatio: false,
    animation: false,
    interaction: { mode: "index", intersect: false },
    plugins: {
      legend: { display: false },
      tooltip: {
        backgroundColor: t.surface,
        titleColor: t.text,
        bodyColor: t.text,
        borderColor: t.base,
        borderWidth: 1,
        padding: 10,
        usePointStyle: true,
      },
    },
    scales: {
      x: {
        grid: { display: false },
        border: { color: t.base },
        ticks: { color: t.muted, maxRotation: 0, autoSkipPadding: 12 },
      },
      y: {
        beginAtZero: true,
        grid: { color: t.grid },
        border: { display: false },
        ticks: { color: t.muted, precision: 0 },
        title: { display: Boolean(yTitle), text: yTitle, color: t.muted },
      },
    },
  };
}

function replaceChart(key, canvasId, config) {
  charts[key]?.destroy();
  charts[key] = new Chart($(canvasId), config);
}

function barDataset(t, label, data) {
  return {
    label,
    data,
    backgroundColor: t.s1,
    hoverBackgroundColor: t.s1,
    borderRadius: { topLeft: 4, topRight: 4 },
    borderSkipped: "start",
    maxBarThickness: 28,
    categoryPercentage: 0.8,
    barPercentage: 0.9,
  };
}

function renderWeekCharts(weeks) {
  const t = theme();
  const labels = weeks.map((w) => shortDateFmt.format(new Date(`${w.weekStart}T00:00:00`)));

  const volumeOptions = baseOptions(t, { yTitle: unit });
  volumeOptions.plugins.tooltip.callbacks = {
    title: (items) => `Week of ${dateFmt.format(new Date(`${weeks[items[0].dataIndex].weekStart}T00:00:00`))}`,
    label: (item) => ` Volume: ${wholeFmt.format(item.raw)} ${unit}`,
  };
  replaceChart("volume", "volume-chart", {
    type: "bar",
    data: { labels, datasets: [barDataset(t, "Volume", weeks.map((w) => Math.round(toUnit(w.volumeKg))))] },
    options: volumeOptions,
  });

  const sessionOptions = baseOptions(t, { yTitle: "" });
  sessionOptions.scales.y.ticks.stepSize = 1;
  sessionOptions.plugins.tooltip.callbacks = {
    title: (items) => `Week of ${dateFmt.format(new Date(`${weeks[items[0].dataIndex].weekStart}T00:00:00`))}`,
    label: (item) => ` Workouts: ${item.raw}`,
  };
  replaceChart("sessions", "sessions-chart", {
    type: "bar",
    data: { labels, datasets: [barDataset(t, "Workouts", weeks.map((w) => w.sessions))] },
    options: sessionOptions,
  });

  fillTable($("volume-table"), ["Week of", `Volume (${unit})`], weeks.map((w) => [w.weekStart, wholeFmt.format(toUnit(w.volumeKg))]));
  fillTable($("sessions-table"), ["Week of", "Workouts"], weeks.map((w) => [w.weekStart, w.sessions]));
}

function renderExerciseSelect(exercises) {
  const select = $("exercise-select");
  select.replaceChildren(
    ...exercises.map((e) => {
      const option = document.createElement("option");
      option.value = e.id;
      option.textContent = e.name;
      return option;
    }),
  );
  select.disabled = exercises.length === 0;
  if (exercises.length) loadProgress(exercises[0].id);
  else {
    charts.progress?.destroy();
    $("progress-table").replaceChildren();
  }
}

async function loadProgress(exerciseId) {
  try {
    state.progress = await api(`/api/stats/exercises/${encodeURIComponent(exerciseId)}`);
    renderProgress(state.progress);
  } catch (e) {
    if (e instanceof Unauthorized) showLogin("Your session expired. Sign in again.");
    else showError(e);
  }
}

function lineDataset(color, surface, label, data) {
  return {
    label,
    data,
    borderColor: color,
    backgroundColor: color,
    borderWidth: 2,
    tension: 0,
    pointRadius: data.length === 1 ? 5 : 0,
    pointHoverRadius: 5,
    pointHitRadius: 16,
    pointBorderColor: surface,
    pointHoverBorderColor: surface,
    pointBorderWidth: 2,
  };
}

function renderProgress(progress) {
  const t = theme();
  const points = progress.points;
  const options = baseOptions(t, { yTitle: unit });
  options.scales.y.beginAtZero = false;
  options.layout = { padding: { right: 96 } }; // room for the end labels
  options.plugins.tooltip.callbacks = {
    title: (items) => dateFmt.format(new Date(points[items[0].dataIndex].startedAt)),
    label: (item) => ` ${item.dataset.label}: ${unitFmt(item.raw)}`,
  };
  replaceChart("progress", "progress-chart", {
    type: "line",
    data: {
      labels: points.map((p) => shortDateFmt.format(new Date(p.startedAt))),
      datasets: [
        lineDataset(t.s1, t.surface, "Top set", points.map((p) => toUnit(p.topWeightKg))),
        lineDataset(t.s2, t.surface, "Est. 1RM", points.map((p) => toUnit(p.bestE1rmKg))),
      ],
    },
    options,
    plugins: [crosshair, endLabels],
  });
  fillTable(
    $("progress-table"),
    ["Date", `Top set (${unit})`, `Est. 1RM (${unit})`, `Volume (${unit})`],
    points
      .slice()
      .reverse()
      .map((p) => [
        dateFmt.format(new Date(p.startedAt)),
        numberFmt.format(toUnit(p.topWeightKg)),
        numberFmt.format(toUnit(p.bestE1rmKg)),
        wholeFmt.format(toUnit(p.volumeKg)),
      ]),
  );
}

// ---------- Tables & lists ----------

/** Renders rows into a table; every column but the first is numeric. */
function fillTable(container, headers, rows) {
  const table = document.createElement("table");
  const head = table.createTHead().insertRow();
  headers.forEach((h, i) => {
    const th = document.createElement("th");
    th.textContent = h;
    if (i > 0) th.className = "num";
    head.appendChild(th);
  });
  const body = table.createTBody();
  rows.forEach((cells) => {
    const tr = body.insertRow();
    cells.forEach((value, i) => {
      const td = tr.insertCell();
      td.textContent = typeof value === "number" ? numberFmt.format(value) : value;
      if (i > 0) td.className = "num";
    });
  });
  container.replaceChildren(table);
}

function renderRecords(exercises) {
  const container = $("records-table");
  if (!exercises.length) {
    container.textContent = "Records appear once you've synced a workout.";
    container.className = "muted";
    return;
  }
  container.className = "";
  fillTable(
    container,
    ["Exercise", `Heaviest (${unit})`, `Est. 1RM (${unit})`, `Best set (${unit})`, "Workouts", "Last done"],
    exercises.map((e) => [
      e.name,
      numberFmt.format(toUnit(e.records.heaviestKg)),
      numberFmt.format(toUnit(e.records.bestE1rmKg)),
      wholeFmt.format(toUnit(e.records.bestSetVolumeKg)),
      e.sessions,
      dateFmt.format(new Date(e.lastPerformed)),
    ]),
  );
}

function appendSessions(sessions) {
  const list = $("recent-list");
  if (!sessions.length && !list.children.length) {
    const empty = document.createElement("p");
    empty.className = "muted";
    empty.textContent = "No workouts yet.";
    list.appendChild(empty);
  }
  state.sessions.push(...sessions);
  for (const s of sessions) {
    const details = document.createElement("details");
    const summary = document.createElement("summary");
    const name = document.createElement("strong");
    name.textContent = s.name;
    const meta = document.createElement("span");
    meta.className = "muted";
    meta.textContent = `${dateFmt.format(new Date(s.startedAt))} · ${volumeFmt(s.volumeKg)}`;
    summary.append(name, meta);
    const ul = document.createElement("ul");
    for (const exercise of s.exercises) {
      const li = document.createElement("li");
      li.textContent = `${exercise.name}: ${exercise.sets.map((set) => `${weightFmt(set.weightKg)} × ${set.reps}`).join(", ")}`;
      ul.appendChild(li);
    }
    details.append(summary, ul);
    list.appendChild(details);
  }
  if (sessions.length) state.oldestSession = sessions[sessions.length - 1].startedAt;
  $("load-more").hidden = sessions.length < 10;
}

// ---------- Wiring ----------

$("login-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  const button = event.submitter;
  button.disabled = true;
  try {
    const result = await api("/api/auth/login", {
      method: "POST",
      body: JSON.stringify({ email: $("login-email").value, password: $("login-password").value }),
    });
    sessionStorage.setItem(TOKEN_KEY, result.token);
    $("login-password").value = "";
    await showDashboard();
  } catch (e) {
    showLogin(e instanceof Unauthorized ? "Wrong email or password" : e.message);
  } finally {
    button.disabled = false;
  }
});

$("sign-out").addEventListener("click", () => showLogin());

$("exercise-select").addEventListener("change", (event) => loadProgress(event.target.value));

$("load-more").addEventListener("click", async () => {
  try {
    appendSessions(await api(`/api/sessions?limit=10&before=${state.oldestSession}`));
  } catch (e) {
    if (e instanceof Unauthorized) showLogin("Your session expired. Sign in again.");
    else showError(e);
  }
});

document.querySelectorAll(".table-toggle").forEach((button) => {
  button.addEventListener("click", () => {
    const table = $(`${button.dataset.target}-table`);
    table.hidden = !table.hidden;
    button.textContent = table.hidden ? "Show table" : "Hide table";
  });
});

// ---------- Weight unit ----------

function showUnit() {
  document.querySelectorAll("#unit-toggle button").forEach((button) => {
    button.setAttribute("aria-pressed", String(button.dataset.unit === unit));
  });
  document.querySelectorAll(".unit-label").forEach((label) => {
    label.textContent = unit;
  });
}

/** Redraws everything that shows a weight from the data already loaded. */
function rerenderWeights() {
  if (state.summary) {
    renderTiles(state.summary);
    renderWeekCharts(state.summary.weeks);
  }
  if (state.progress) renderProgress(state.progress);
  renderRecords(state.exercises);
  const loaded = state.sessions;
  state.sessions = [];
  $("recent-list").replaceChildren();
  appendSessions(loaded);
}

document.querySelectorAll("#unit-toggle button").forEach((button) => {
  button.addEventListener("click", () => {
    if (button.dataset.unit === unit) return;
    unit = button.dataset.unit;
    localStorage.setItem(UNIT_KEY, unit);
    showUnit();
    rerenderWeights();
  });
});
showUnit();

// Dark mode has its own selected steps; redraw charts when the OS theme changes.
window.matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => {
  if (state.summary) renderWeekCharts(state.summary.weeks);
  if (state.progress) renderProgress(state.progress);
});

window.addEventListener("load", () => {
  if (sessionStorage.getItem(TOKEN_KEY)) showDashboard();
  else showLogin();
});
