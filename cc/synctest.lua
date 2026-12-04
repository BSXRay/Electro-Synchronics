-- synctest.lua : A goes on the grid, B is synced, then B joins
-- Both alternators: DATA pin -> computer pin 2, IDs "A" and "B"
local PIN, A, B = 2, "A", "B"

ces.setBreaker(PIN, B, false)
ces.setBreaker(PIN, A, true)
print("A on grid")

repeat sleep(0.5) until (ces.getGridVoltage(PIN, B)) > 10
print("Grid seen at B, syncing...")
ces.sync(PIN, B)

local good = 0
while good < 5 do
  sleep(0.5)
  local off = ces.getPhaseOffset(PIN, B)
  print(("B offset %s"):format(off and ("%.1f deg"):format(off) or "--"))
  good = (off and math.abs(off) < 2) and good + 1 or 0
end

ces.setBreaker(PIN, B, true)
print("B on grid (sync stays on)")
