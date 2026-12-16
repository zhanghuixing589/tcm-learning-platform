-- Redis 7 only. Unknown group topology stops trimming. No MAXLEN eviction of pending/unread entries.
local groups = redis.call('XINFO', 'GROUPS', KEYS[1])
if #groups ~= 1 then return -1 end
local group = {}
for i = 1, #groups[1], 2 do group[groups[1][i]] = groups[1][i+1] end
if group['name'] ~= ARGV[1] then return -1 end
local function less(a,b)
  local am,as = string.match(a,'^(%d+)%-(%d+)$')
  local bm,bs = string.match(b,'^(%d+)%-(%d+)$')
  if #am ~= #bm then return #am < #bm end
  if am ~= bm then return am < bm end
  if #as ~= #bs then return #as < #bs end
  return as < bs
end
local now = redis.call('TIME')
local cutoff = string.format('%.0f', math.max(0, tonumber(now[1])*1000-86400000)) .. '-0'
local boundary = group['last-delivered-id']
local pending = redis.call('XPENDING',KEYS[1],ARGV[1])
if pending[1] > 0 and less(pending[2],boundary) then boundary = pending[2] end
if less(boundary,cutoff) then cutoff = boundary end
return redis.call('XTRIM',KEYS[1],'MINID','~',cutoff,'LIMIT',128)
