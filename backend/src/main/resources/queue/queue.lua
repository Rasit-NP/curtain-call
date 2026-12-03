-- 대기열(R12·R13, spec 2.6, 결정 0611·0620). 공연 하나의 대기열 동작 하나를 끝까지 한다.
-- Redis는 스크립트를 하나씩 끝까지 실행하므로, 아래 정리·채우기와 그 동작의 판정 사이에 다른 요청이 끼지 않는다(입장 인원을 넘지 않는다).
--
-- KEYS: 1 순번(seq), 2 기다림(waiting: 사용자 → 순번), 3 확인 시각(seen: 사용자 → 마지막 확인 시각),
--       4 입장(admitted: 사용자 → 입장 만료 시각), 5 끝난 입장(ended: 사용자 → 끝난 시각). 모두 그 공연의 키다.
-- ARGV: 1 동작(enter | check | leave | admission | release), 2 사용자 id, 3 현재 시각(epoch ms, 주입한 시계. Redis의 TIME은 쓰지 않는다),
--       4 입장 인원, 5 입장 시간(ms), 6 무응답 한도(ms), 7 키를 지울 때까지 남은 시간(ms, 청소만)
-- 결과: { 상태, 내 앞 사람 수 }. 상태는 ADMITTED | WAITING | NONE(줄에 없음) | EXPIRED(끝난 입장) | OK(나가기·반납).
local seq, waiting, seen, admitted, ended = KEYS[1], KEYS[2], KEYS[3], KEYS[4], KEYS[5]
local op = ARGV[1]
local user = ARGV[2]
local now = tonumber(ARGV[3])
local capacity = tonumber(ARGV[4])
local admission_ms = tonumber(ARGV[5])
local idle_ms = tonumber(ARGV[6])
local ttl_ms = tonumber(ARGV[7])

-- 1. 입장 끝남(R13): 입장 만료 시각 <= 현재 시각이면 끝났다(같은 시각이면 끝난 것). 끝난 입장으로 옮긴다.
for _, member in ipairs(redis.call('ZRANGE', admitted, '-inf', now, 'BYSCORE')) do
  redis.call('ZADD', ended, redis.call('ZSCORE', admitted, member), member)
end
redis.call('ZREMRANGEBYSCORE', admitted, '-inf', now)

-- 2. 무응답(R12): 마지막 확인 시각 + 2분 <= 현재 시각이면 줄에서 뺀다.
for _, member in ipairs(redis.call('ZRANGE', seen, '-inf', now - idle_ms, 'BYSCORE')) do
  redis.call('ZREM', waiting, member)
end
redis.call('ZREMRANGEBYSCORE', seen, '-inf', now - idle_ms)

-- 3. 채우기(R12): 입장 수 < 입장 인원인 동안 기다림의 맨 앞(순번이 가장 작은 사람)을 입장시킨다. 입장 인원을 줄여 넘쳐 있으면 아무도 넣지 않는다.
local function fill()
  while redis.call('ZCARD', admitted) < capacity do
    local head = redis.call('ZPOPMIN', waiting)
    if #head == 0 then
      return
    end
    redis.call('ZADD', admitted, now + admission_ms, head[1])
    redis.call('ZREM', seen, head[1])
  end
end

-- 내 자리: 입장해 있으면 ADMITTED, 기다리면 확인 시각을 고치고 WAITING과 내 앞 사람 수(순위), 아니면 NONE.
local function position()
  if redis.call('ZSCORE', admitted, user) then
    return { 'ADMITTED', 0 }
  end
  local rank = redis.call('ZRANK', waiting, user)
  if rank then
    redis.call('ZADD', seen, now, user)
    return { 'WAITING', rank }
  end
  return { 'NONE', 0 }
end

fill()

local result
if op == 'enter' then
  -- 이미 기다리거나 입장해 있으면 그대로(순번 유지). 없으면 끝난 입장 기록을 지우고 새 순번으로 맨 뒤에 선 뒤 채운다(줄이 없으면 바로 입장).
  if not redis.call('ZSCORE', admitted, user) and not redis.call('ZSCORE', waiting, user) then
    redis.call('ZREM', ended, user)
    redis.call('ZADD', waiting, redis.call('INCR', seq), user)
    redis.call('ZADD', seen, now, user)
    fill()
  end
  result = position()
elseif op == 'check' then
  result = position()
elseif op == 'leave' then
  -- 나가기·반납: 기다림·입장·끝난 입장 어디에 있든 지우고, 비운 자리로 다음 사람을 입장시킨다.
  redis.call('ZREM', waiting, user)
  redis.call('ZREM', seen, user)
  redis.call('ZREM', admitted, user)
  redis.call('ZREM', ended, user)
  fill()
  result = { 'OK', 0 }
elseif op == 'admission' then
  -- 선점의 입장 확인(R13): 입장해 있으면 통과, 끝난 입장이면 EXPIRED, 그 밖(기다림, 줄에 없음)은 NONE. 자리는 바꾸지 않는다.
  if redis.call('ZSCORE', admitted, user) then
    result = { 'ADMITTED', 0 }
  elseif redis.call('ZSCORE', ended, user) then
    result = { 'EXPIRED', 0 }
  else
    result = { 'NONE', 0 }
  end
elseif op == 'release' then
  -- 결제 승인 뒤 반납: 입장해 있을 때만 지우고 채운다. 입장이 끝났거나 줄에 없으면 바꾸지 않는다.
  if redis.call('ZREM', admitted, user) == 1 then
    fill()
  end
  result = { 'OK', 0 }
else
  return redis.error_reply('알 수 없는 대기열 동작: ' .. tostring(op))
end

-- 청소: 공연 시작 + 1시간에 그 공연의 키를 지운다. 판정은 위의 저장한 시각으로만 한다.
for _, key in ipairs(KEYS) do
  redis.call('PEXPIRE', key, ttl_ms)
end
return result
