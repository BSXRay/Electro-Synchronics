-- cestest.lua : test all "ces" methods on computer pin 2
-- Wire: computer pin 2 --(peripheral cable)--> alternator DATA pin
-- Keys: B = toggle breaker, S = toggle sync, Q = quit
local PIN = 2

if type(ces) ~= "table" then
  printError("No 'ces' API. Is this a CEE Electric Computer and is Electro Synchronics installed?")
  return
end

local id = ces.getID(PIN)
if not id then
  print("Pin " .. PIN .. ": no alternator with an ID found.")
  return
end

local breaker, syncing = false, false
ces.setBreaker(PIN, id, false)
ces.cancelSync(PIN, id)

local function f(v, unit, w)
  if v == nil then return ("%" .. (w or 8) .. "s"):format("--") end
  return ("%" .. (w or 8) .. ".1f%s"):format(v, unit)
end

local function draw()
  local a1, a2, a3 = ces.getAlternatorVoltage(PIN, id)
  local g1, g2, g3 = ces.getGridVoltage(PIN, id)
  local i1, i2, i3 = ces.getCurrent(PIN, id)
  local pt = ces.getPower(PIN, id)
  local ph = ces.getPhase(PIN, id)
  local off = ces.getPhaseOffset(PIN, id)
  local hz = ces.getFreq(PIN, id)

  term.clear()
  term.setCursorPos(1, 1)
  print("ces test  pin " .. PIN .. "  id '" .. id .. "'")
  print(("Breaker: %s   Sync: %s"):format(breaker and "CLOSED" or "open", syncing and "on" or "off"))
  print("")
  print("       Generator    Grid     Current")
  print(("L1   %s  %s  %s"):format(f(a1, "V"), f(g1, "V"), f(i1, "A")))
  print(("L2   %s  %s  %s"):format(f(a2, "V"), f(g2, "V"), f(i2, "A")))
  print(("L3   %s  %s  %s"):format(f(a3, "V"), f(g3, "V"), f(i3, "A")))
  print("")
  print("Power  " .. f(pt, " W", 10))
  print("Freq   " .. f(hz, " Hz", 10))
  print("Phase  " .. f(ph, " deg", 10))
  print("Offset " .. f(off, " deg", 10))
  print("")
  print("B = breaker   S = sync   Q = quit")
end

local timer = os.startTimer(0)
while true do
  local ev, p1 = os.pullEvent()
  if ev == "timer" and p1 == timer then
    local ok, err = pcall(draw)
    if not ok then printError(err) end
    timer = os.startTimer(0.5)
  elseif ev == "char" then
    local c = p1:lower()
    if c == "b" then
      breaker = not breaker
      ces.setBreaker(PIN, id, breaker)
    elseif c == "s" then
      syncing = not syncing
      if syncing then ces.sync(PIN, id) else ces.cancelSync(PIN, id) end
    elseif c == "q" then
      term.clear()
      term.setCursorPos(1, 1)
      return
    end
  end
end
