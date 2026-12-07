-- grid.lua : grid manager for smart alternators (Electro Synchronics "ces" API)
-- Wire: computer pin --(peripheral cable)--> DATA pin, alternators may be daisy chained.
-- Nothing syncs by itself: only a click (or O) starts sync + connect for a generator.
-- Click a box: standby <-> online (online = sync + breaker). Click a TRIP box: reset.
-- CLOCK = true (default): after the black start the grid angle is read ONCE and cached as a
--   clock (angle, Hz, game tick). Every online generator gets that same clock with ces.setClock,
--   so all rotors are fixed to it and can never drift apart. Label LOCKED.
-- CLOCK = false: the mod's PLL (ces.sync); one generator runs free as MASTER, the others follow.
-- Needs the Electro Synchronics build with ces.getAll / setClock / setVoltage.
-- RESUME: every click saves which generators are on and who is MASTER (STATE_FILE). After a
--   restart only those come back: grid dead -> the saved MASTER black starts, then the others sync.
-- Keys: R = reset all trips, Left/Right = page, Q = quit (watchdog takes the generators off after WATCHDOG s)

------------------------------------------------------------------ settings
local PIN          = 2                      -- computer pin with the data cable
-- One block per generator (any number). id = alternator ID (name tag). Optional, per generator:
--   freq  = ID of a frequency meter: shows this generator's Hz
--   scope = ID of a synchroscope:    shows this generator vs the grid (offset, angle, Hz, tick)
-- A plain "A" instead of a block works too.
local GENERATORS = {
  { id = "A", freq = nil, scope = nil },
  { id = "B", freq = nil, scope = nil },
  { id = "C", freq = nil, scope = nil },
}
local GRID_FREQ_METER = nil                 -- ID of a frequency meter for the grid itself (nil = none)
local START_MASTER = nil                    -- nil: the first clicked generator black starts a dead grid and
                                            --   becomes MASTER (gives the clock); "A": only A may black start
local MAX_CURRENT  = 60                     -- A per phase; the mod trips above this (0 = off)
local WATCHDOG     = 5                      -- s: no script contact that long (PC off, script stopped)
                                            --   -> the mod takes the generator off the grid (0 = off)
local TRIP_DELAY   = 1.0                    -- s the current must stay above MAX_CURRENT (inrush ok)
local SYNC_TOL     = 2                      -- deg, max |offset| before closing (0 = exact, works with sync)
local SYNC_GOOD    = 3                      -- polls in a row inside SYNC_TOL
local SYNC_TIMEOUT = 30                     -- s, then a "still syncing" note (it keeps trying)
local DEAD_GRID    = 10                     -- V, below this the grid counts as dead
local EXTERNAL_GRID = false                 -- true: normal CEE generators also feed this grid
                                            --   (then no smart generator has to be the master)
local CLOCK        = true                   -- fix all generators to one cached clock (see top)
local CLOCK_STEADY = 0.02                   -- Hz, max change per poll before the clock is taken (10 polls)
local CLOCK_FREQ   = nil                    -- Hz for the clock, nil = the measured grid frequency
local VOLTAGE      = nil                    -- V RMS L-N EMF for every generator, nil = CEE (rotor stress)
local SYNCHROSCOPE = nil                    -- ID of a shared synchroscope: shows the last clicked generator
                                            --   vs the grid (offset, angle, Hz, tick) (nil = none)
local AUTO_RESUME  = true                   -- after a restart bring back the generators that were on
local STATE_FILE   = "grid.state"           -- saved: generators switched on + MASTER
local RESUME_DELAY = 3                      -- s after start before resuming (chunks load)
------------------------------------------------------------------

if type(ces) ~= "table" then
  printError("No 'ces' API (CEE Electric Computer + Electro Synchronics needed)")
  return
end

local BOX_W, BOX_H = 17, 8

-- generator table, one entry per ID
local gens = {}

for i, e in ipairs(GENERATORS) do
  if type(e) ~= "table" then e = { id = e } end
  gens[i] = { id = e.id, freqMeter = e.freq, scopeMeter = e.scope, want = false, status = "INIT",
              I = { 0, 0, 0 }, V = { 0, 0, 0 }, G = { 0, 0, 0 },
              P = 0, f = 0, off = nil, breaker = false, sync = false }
end

-- START_MASTER must be one of GENERATORS
local startMsg = ""
if START_MASTER then
  local known = false
  for _, g in ipairs(gens) do if g.id == START_MASTER then known = true end end
  if not known then startMsg = "START_MASTER not in GENERATORS: " .. START_MASTER end
end

local page = 1
local message = startMsg

------------------------------------------------------------------ saved state (resume)
local masterId = nil      -- generator that black started / is MASTER now (saved)
local savedMaster = nil   -- MASTER from the state file
local resumeAt = 0        -- os.clock() from which resumed generators may connect
local stateDirty = false

local function saveState()
  local on = {}
  for _, g in ipairs(gens) do if g.saveWant then on[#on + 1] = g.id end end
  local f = fs.open(STATE_FILE, "w")
  if not f then message = "cannot write " .. STATE_FILE return end
  f.write(textutils.serialize({ on = on, master = masterId or savedMaster }))
  f.close()
end

local function loadState()
  if not fs.exists(STATE_FILE) then return nil end
  local f = fs.open(STATE_FILE, "r")
  if not f then return nil end
  local st = textutils.unserialize(f.readAll() or "")
  f.close()
  return type(st) == "table" and st or nil
end

if AUTO_RESUME then
  local st = loadState()
  if st and type(st.on) == "table" then
    local names = {}
    for _, id in ipairs(st.on) do
      for _, g in ipairs(gens) do
        if g.id == id then
          g.want, g.clicked, g.resume, g.saveWant = true, true, true, true
          names[#names + 1] = id
        end
      end
    end
    savedMaster = st.master
    if #names > 0 then
      resumeAt = os.clock() + RESUME_DELAY
      message = "resume " .. table.concat(names, ",") .. (savedMaster and (" (master " .. savedMaster .. ")") or "")
    end
  end
end

local function resuming()
  for _, g in ipairs(gens) do if g.resume then return true end end
  return false
end


------------------------------------------------------------------ helpers
local function maxOf(t) return math.max(t[1] or 0, t[2] or 0, t[3] or 0) end

local function fmtV(v)
  v = v or 0
  if v >= 10000 then return ("%.1fkV"):format(v / 1000) end
  if v >= 1000 then return ("%.2fkV"):format(v / 1000) end
  return ("%dV"):format(math.floor(v + 0.5))
end

local function fmtA(a)
  a = a or 0
  if a >= 1000 then return ("%.1fkA"):format(a / 1000) end
  if a >= 100 then return ("%dA"):format(math.floor(a + 0.5)) end
  return ("%.1fA"):format(a)
end

local function fmtW(w)
  w = math.abs(w or 0)   -- shown without sign
  if math.abs(w) >= 1e6 then return ("%.2fMW"):format(w / 1e6) end
  if math.abs(w) >= 1e3 then return ("%.1fkW"):format(w / 1e3) end
  return ("%dW"):format(math.floor(w + 0.5))
end

------------------------------------------------------------------ control (poller side)
-- Only the poller talks to ces. One ces.getAll per round reads every generator in one tick;
-- other calls happen only when something must change. Overcurrent trips are done by the mod
-- itself (same tick, latched), the script only shows and resets them.
local blackStarted = false
local clock = nil   -- cached grid clock { angle, freq, time } (CLOCK mode)
local scopeGen = nil   -- generator shown on SYNCHROSCOPE (last clicked)

-- read the clock from a generator on the live grid (once), lock that generator to it as well
local function takeClock(g)
  local a, f, t = ces.getGridAngle(PIN, g.id)
  if not a then return false end
  clock = { a, CLOCK_FREQ or f, t, owner = g.id }
  ces.setClock(PIN, g.id, clock[1], clock[2], clock[3])
  message = ("clock %.2fHz cached, %s locked"):format(clock[2], g.id)
  return true
end

local function connect(g)
  if g.resume and os.clock() < resumeAt then
    g.status, g.why = "WAIT", ("resume in %ds"):format(math.ceil(resumeAt - os.clock()))
    return
  end
  if g.f < 1 then
    g.status, g.syncStart, g.why = "STOPPED", nil, "not running"
    return
  end
  -- no / weak drive: own voltage far below the grid. The mod would open again at once.
  if (g.G[1] or 0) >= DEAD_GRID and (g.V[1] or 0) < 0.8 * g.G[1] then
    g.status, g.syncStart, g.why = "STOPPED", nil, "no drive"
    return
  end
  if (g.G[1] or 0) < DEAD_GRID then
    -- dead grid: black start, only START_MASTER and only one generator per poll round
    if (START_MASTER and g.id ~= START_MASTER) or blackStarted then
      g.status, g.why = "WAIT", "grid dead"
      return
    end
    if g.resume then
      -- resume: the saved MASTER black starts first (others only if it does not run)
      for _, m in ipairs(gens) do
        if m ~= g and m.id == savedMaster and m.resume and not m.tripped and m.f >= 1 then
          g.status, g.why = "WAIT", "wait master " .. m.id
          return
        end
      end
    end
    blackStarted = true
    if masterId ~= g.id then masterId, stateDirty = g.id, true end
    if g.sync then ces.cancelSync(PIN, g.id) end
    if g.clock then ces.releaseClock(PIN, g.id) end
    clock = nil   -- new grid, new clock (taken once it is live)
    g.steady, g.fLast = 0, nil
    ces.setBreaker(PIN, g.id, true)
    g.status = "ONLINE"
    message = g.id .. " black start"
    return
  end
  if not g.clicked then
    -- never connects without a click
    g.want = false
    message = g.id .. ": grid already live, click to sync"
    return
  end
  if CLOCK and not clock then
    -- a smart generator on the grid is still settling before it gives the clock: wait for it
    for _, o in ipairs(gens) do
      if o ~= g and o.status == "ONLINE" then
        g.status, g.why = "WAIT", "wait clock"
        return
      end
    end
    -- grid fed by others only (e.g. normal CEE generators): take the clock from this one
    takeClock(g)
  end
  if CLOCK and clock then
    if not g.clock then ces.setClock(PIN, g.id, clock[1], clock[2], clock[3]) end
  elseif not g.sync then
    ces.sync(PIN, g.id)   -- the mod holds the offset at 0 from here on
  end
  if not g.syncStart then g.syncStart, g.good = os.clock(), 0 end
  g.status = "SYNC"
  -- clocked: the EMF sits exactly on the other generators' EMF, the offset vs the grid voltage
  -- is only their load angle, so a wider window is safe
  local tol = (CLOCK and g.clock) and math.max(SYNC_TOL, 10) or SYNC_TOL
  if g.off and math.abs(g.off) <= tol then
    g.good = g.good + 1
    g.why = ("sync ok %d/%d"):format(math.min(g.good, SYNC_GOOD), SYNC_GOOD)
  else
    g.good = 0
    -- the PLL locks within a tick; still off after 3 s = grid frequency / phase order too different
    g.why = os.clock() - g.syncStart > 3 and "no lock: Hz/seq" or "locking..."
  end
  if g.good >= SYNC_GOOD then
    ces.setBreaker(PIN, g.id, true)   -- sync / clock stays on
    g.status, g.syncStart = "ONLINE", nil
    message = g.id .. " synced and online"
  elseif os.clock() - g.syncStart > SYNC_TIMEOUT then
    -- never give up: report it and keep syncing
    g.syncStart = os.clock()
    message = g.id .. " still syncing, offset " .. (g.off and ("%.1f"):format(g.off) or "--")
  end
end

local function control(g)
  -- user requests from the UI (flags, so nothing is lost while a call waits)
  if g.request then
    g.request = nil
    if g.tripped then
      ces.resetTrip(PIN, g.id)          -- comes back in standby (hot, synced)
      g.tripped = false
      message = g.id .. " trip reset"
    else
      g.want = not g.want
      g.clicked = g.want   -- only a click may start sync
      g.resume = nil       -- a click overrides the resume
      g.saveWant, stateDirty = g.want, true
    end
  end

  if g.tripped then
    if not g.wasTripped then
      g.want = false
      message = g.id .. " tripped: " .. (g.tripInfo or "")
    end
    g.status, g.syncStart, g.why = "TRIP", nil, nil
  elseif not g.want then
    if g.breaker then ces.setBreaker(PIN, g.id, false) end
    if g.sync then ces.cancelSync(PIN, g.id) end   -- standby never syncs
    if g.clock then ces.releaseClock(PIN, g.id) end
    g.status, g.syncStart, g.why = "STANDBY", nil, "click = sync+on"
  elseif g.breaker then
    g.status, g.syncStart, g.why = "ONLINE", nil, nil
    g.resume = nil
    -- CLOCK: the first online generator on a live grid gives the clock (once)
    -- only once its frequency is steady (not while it still runs up)
    if CLOCK and not clock and (g.G[1] or 0) >= DEAD_GRID then
      if g.fLast and math.abs(g.f - g.fLast) < CLOCK_STEADY then g.steady = (g.steady or 0) + 1 else g.steady = 0 end
      g.fLast = g.f
      if g.steady >= 10 then takeClock(g) else g.why = "clock: wait Hz" end
    end
  else
    connect(g)   -- also reconnects after the mod opened the breaker (stall)
  end
  g.wasTripped = g.tripped
  -- the mod opened the breaker by itself (drive lost, stopped, EMF too low, frequency collapse)
  if g.wasBreaker and not g.breaker and not g.tripped and g.want then
    message = g.id .. " off grid: " .. ((g.openReason or "") ~= "" and g.openReason or "opened by the mod")
    g.want = false   -- no automatic re-sync: click again to bring it back
  end
  g.wasBreaker = g.breaker
end

local function read(g, s)
  g.I, g.V, g.G = s.current or { 0, 0, 0 }, s.voltage or { 0, 0, 0 }, s.grid or { 0, 0, 0 }
  g.P, g.f, g.off = s.power or 0, s.freq or 0, s.offset
  g.breaker, g.sync = s.breaker, s.sync
  g.tripped, g.tripInfo = s.tripped, s.tripReason
  g.openReason = s.openReason
  g.E = s.energy
  g.clock = s.clock
  g.phase, g.gridTime = s.phase, s.gridTime
  if (VOLTAGE and s.voltageSet ~= VOLTAGE) or (not VOLTAGE and s.voltageSet) then
    ces.setVoltage(PIN, g.id, VOLTAGE)
  end
  if s.watchdog ~= nil and s.watchdog ~= WATCHDOG then ces.setWatchdog(PIN, g.id, WATCHDOG) end
  if s.tripCurrent ~= MAX_CURRENT or s.tripDelay ~= TRIP_DELAY then
    ces.setTripCurrent(PIN, g.id, MAX_CURRENT, TRIP_DELAY)
  end
end

-- One smart MASTER (online, not synced) per grid, unless EXTERNAL_GRID:
-- none left (master tripped / stopped) -> the first synced online generator becomes master
-- (sync is only switched OFF here, never on). Two masters only get a warning.
local function keepOneMaster()
  if EXTERNAL_GRID or CLOCK then return end
  local masters, followers = {}, {}
  for _, g in ipairs(gens) do
    if g.status == "ONLINE" and g.breaker then
      if g.sync then followers[#followers + 1] = g else masters[#masters + 1] = g end
    end
  end
  if #masters == 0 and #followers > 0 then
    ces.cancelSync(PIN, followers[1].id)
    followers[1].sync = false
    masterId, stateDirty = followers[1].id, true
    message = followers[1].id .. " is master now"
  end
  if #masters > 1 then message = "warning: " .. #masters .. " masters, not synced to each other" end
end

-- meters on the data cable. Every write is one ces call (~1 tick), so a meter is only written
-- when its value changed or once a second (keeps the "last update" in its goggles fresh).
local meterCache = {}

local function writeMeter(id, key, fn, ...)
  local slot = tostring(fn) .. id   -- per meter type: a frequency meter and a synchroscope may share an ID
  if fn == ces.clearMeter then slot = tostring(ces.setSynchroscope) .. id end
  local c = meterCache[slot]
  if c and c.key == key and os.clock() - c.t < 1 then return end
  local ok, err = pcall(fn, PIN, id, ...)
  meterCache[slot] = { key = key, t = os.clock() }
  if not ok then message = tostring(err) end
end

local function freqMeter(id, hz)
  writeMeter(id, ("%.3f"):format(hz or 0), ces.setFrequency, hz or 0)
end

local function scopeMeter(id, g)
  if g and g.off then
    writeMeter(id, ("%.2f|%.3f|%s"):format(g.off, g.f or 0, tostring(g.breaker)),
      ces.setSynchroscope, g.off, g.phase, g.f, g.gridTime)
  else
    writeMeter(id, "clear", ces.clearMeter, "synchroscope")
  end
end

local function feedMeters()
  if GRID_FREQ_METER then
    local f = 0
    for _, g in ipairs(gens) do if g.status == "ONLINE" then f = g.f break end end
    freqMeter(GRID_FREQ_METER, f)
  end
  for _, g in ipairs(gens) do
    if g.freqMeter then freqMeter(g.freqMeter, g.f) end
    if g.scopeMeter then scopeMeter(g.scopeMeter, g) end
  end
  if SYNCHROSCOPE then
    local g = scopeGen
    if not g then for _, o in ipairs(gens) do if o.status == "ONLINE" then g = o break end end end
    scopeMeter(SYNCHROSCOPE, g)
  end
end

local function poller()
  -- safe start: everything off the grid, trip level into every alternator
  for _, g in ipairs(gens) do
    pcall(ces.setTripCurrent, PIN, g.id, MAX_CURRENT, TRIP_DELAY)
    pcall(ces.setWatchdog, PIN, g.id, WATCHDOG)
    pcall(ces.cancelSync, PIN, g.id)
    pcall(ces.setBreaker, PIN, g.id, false)
    pcall(ces.releaseClock, PIN, g.id)
  end
  while true do
    blackStarted = false
    local ok, all = pcall(ces.getAll, PIN)
    if not ok then message, all = tostring(all), {} end
    for _, g in ipairs(gens) do
      local s = all[g.id]
      if s then
        local fine, err = pcall(function() read(g, s); control(g) end)
        if fine then g.err = nil else g.status, g.err, message = "ERROR", tostring(err), tostring(err) end
      else
        g.status, g.why = "MISSING", nil
        g.request = nil
      end
    end
    pcall(keepOneMaster)
    pcall(feedMeters)
    if stateDirty then stateDirty = false; pcall(saveState) end
    sleep(0)
  end
end

------------------------------------------------------------------ drawing (UI side, no ces calls)
local STATUS_COL = {
  ONLINE = colours.green, LOCKED = colours.green, STANDBY = colours.grey, SYNC = colours.orange,
  WAIT = colours.orange, STOPPED = colours.brown, TRIP = colours.red, ERROR = colours.red,
  MISSING = colours.black, INIT = colours.grey,
}

local native = term.current()
local W, H = native.getSize()
local buf = window.create(native, 1, 1, W, H, false)

local function layout()
  local cols = math.max(1, math.floor(W / BOX_W))
  local rows = math.max(1, math.floor((H - 2) / BOX_H))
  local perPage = cols * rows
  local pages = math.max(1, math.ceil(#gens / perPage))
  if page > pages then page = pages end
  local x0 = math.floor((W - cols * BOX_W) / 2) + 1
  return cols, rows, perPage, pages, x0
end

local function put(x, y, text, fg, bg)
  buf.setCursorPos(x, y)
  if bg then buf.setBackgroundColour(bg) end
  if fg then buf.setTextColour(fg) end
  buf.write(text)
end

local function pad(s, n)
  s = tostring(s)
  if #s > n then return s:sub(1, n) end
  return s .. (" "):rep(n - #s)
end

local function rpad(s, n)
  s = tostring(s)
  if #s > n then return s:sub(1, n) end
  return (" "):rep(n - #s) .. s
end

-- one info box; everything inside BOX_W x BOX_H
local function drawBox(g, x, y)
  local w = BOX_W - 1                       -- 1 column gap
  local bg = colours.lightGrey
  for r = 0, BOX_H - 2 do put(x, y + r, (" "):rep(w), colours.black, bg) end

  local sc = STATUS_COL[g.status] or colours.grey
  local label = g.status
  if g.status == "ONLINE" then
    if CLOCK then
      -- the generator that black started (and gives the clock) is MASTER, the rest LOCKED
      label = (clock and clock.owner == g.id or not g.clock) and "MASTER" or "LOCKED"
    else
      label = g.sync and "ONLINE" or "MASTER"
    end
  end
  put(x, y, pad(" " .. g.id, w - 8) .. rpad(label .. " ", 8), colours.white, sc)

  for p = 1, 3 do
    local over = MAX_CURRENT > 0 and (g.I[p] or 0) > MAX_CURRENT * 0.9
    put(x, y + p, " L" .. p .. " ", colours.grey, bg)
    put(x + 4, y + p, rpad(fmtV(g.V[p]), 6), colours.black, bg)
    put(x + 10, y + p, rpad(fmtA(g.I[p]), 6), over and colours.red or colours.blue, bg)
  end

  -- red = this generator takes power FROM the grid (pushed into it by the others)
  local back = (g.P or 0) < -100
  put(x, y + 4, " P ", colours.black, bg)
  put(x + 3, y + 4, rpad(fmtW(g.P), w - 9), back and colours.red or colours.black, bg)
  -- CEE energy buffer of the windings: near 0 % = generator overloaded (shares get erratic)
  if g.E then
    local ec = g.E < 20 and colours.red or g.E < 60 and colours.orange or colours.green
    put(x + w - 5, y + 4, ("E%3d%%"):format(math.floor(g.E + 0.5)), ec, bg)
  end
  -- phase offset to the grid in degrees (\176 = degree sign)
  local off = g.off and ("%+6.1f\176"):format(g.off) or "    --"
  put(x, y + 5, (" %4.1fHz %s"):format(g.f or 0, off), colours.black, bg)

  -- load bar: highest phase current vs MAX_CURRENT, or trip / error text
  if g.status == "TRIP" then
    put(x, y + 6, pad(" " .. (g.tripInfo or "trip"):gsub("overcurrent", "OC"), w), colours.white, colours.red)
  elseif g.status == "MISSING" then
    put(x, y + 6, pad(" not found", w), colours.white, colours.black)
  elseif g.status ~= "ONLINE" and g.why then
    put(x, y + 6, pad(" " .. g.why, w), colours.white, colours.grey)
  else
    local frac = MAX_CURRENT > 0 and math.min(1, maxOf(g.I) / MAX_CURRENT) or 0
    local n = math.floor(frac * (w - 2) + 0.5)
    local col = frac > 0.9 and colours.red or frac > 0.7 and colours.orange or colours.lime
    put(x, y + 6, " ", nil, bg)
    put(x + 1, y + 6, (" "):rep(n), nil, col)
    put(x + 1 + n, y + 6, (" "):rep(w - 2 - n), nil, colours.grey)
    put(x + w - 1, y + 6, " ", nil, bg)
  end
end

local boxes = {}   -- screen hit areas of the current page

local function draw()
  buf.setVisible(false)
  buf.setBackgroundColour(colours.black)
  buf.clear()
  local cols, rows, perPage, pages, x0 = layout()

  -- header: grid summary
  local total, online, f, v = 0, 0, 0, 0
  for _, g in ipairs(gens) do
    if g.status == "ONLINE" then
      total = total + (g.P or 0);   -- signed: power pushed between generators cancels out
      online = online + 1; f = g.f; v = math.max(v, g.G[1] or 0)
    end
  end
  put(1, 1, (" "):rep(W), colours.white, colours.blue)
  put(2, 1, ("GRID %d/%d on  %s  %.1fHz  %s L-N"):format(online, #gens, fmtW(total), f, fmtV(v)),
      colours.white, colours.blue)
  if resuming() then
    local t = " RESUME "
    if os.clock() < resumeAt then t = (" RESUME %ds "):format(math.ceil(resumeAt - os.clock())) end
    put(W - #t + 1, 1, t, colours.white, colours.orange)
  end

  boxes = {}
  local first = (page - 1) * perPage + 1
  for i = first, math.min(#gens, first + perPage - 1) do
    local k = i - first
    local x = x0 + (k % cols) * BOX_W
    local y = 2 + math.floor(k / cols) * BOX_H
    drawBox(gens[i], x, y)
    boxes[#boxes + 1] = { x1 = x, y1 = y, x2 = x + BOX_W - 2, y2 = y + BOX_H - 2, g = gens[i] }
  end

  -- footer
  local foot = message ~= "" and message or "Click box=sync+on / off  O=all on  R=reset"
  if pages > 1 then foot = foot .. ("  <%d/%d>"):format(page, pages) end
  put(1, H, pad(" " .. foot, W), colours.lightGrey, colours.grey)
  buf.setVisible(true)
end

local function ui()
  local timer = os.startTimer(0)
  while true do
    local ev, a, b, c = os.pullEvent()
    if ev == "timer" and a == timer then
      draw()
      timer = os.startTimer(0.25)
    elseif ev == "mouse_click" or ev == "monitor_touch" then
      for _, bx in ipairs(boxes) do
        if b >= bx.x1 and b <= bx.x2 and c >= bx.y1 and c <= bx.y2 then
          bx.g.request = true
          scopeGen = bx.g
          message = bx.g.id .. (bx.g.tripped and " reset" or (bx.g.want and " -> standby" or " -> online"))
        end
      end
    elseif ev == "key" then
      local _, _, _, pages = layout()
      if a == keys.q then return
      elseif a == keys.o then
        for _, g in ipairs(gens) do if not g.want and not g.tripped then g.request = true end end
        message = "all -> online"
      elseif a == keys.r then
        for _, g in ipairs(gens) do if g.tripped then g.request = true end end
        message = "trips reset"
      elseif a == keys.right then page = math.min(pages, page + 1)
      elseif a == keys.left then page = math.max(1, page - 1) end
    elseif ev == "term_resize" then
      W, H = native.getSize()
      buf.reposition(1, 1, W, H)
    end
  end
end

------------------------------------------------------------------ run
local ok, err = pcall(parallel.waitForAny, ui, poller)
native.setBackgroundColour(colours.black)
native.setTextColour(colours.white)
native.clear()
native.setCursorPos(1, 1)
if not ok and err ~= "Terminated" then printError(err) end
print(WATCHDOG > 0 and ("grid.lua stopped: generators go off the grid in " .. WATCHDOG .. " s (watchdog)")
  or "grid.lua stopped, breakers unchanged")
