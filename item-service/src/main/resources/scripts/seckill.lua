local stockKey = KEYS[1]
local orderKey = KEYS[2]
local customerId = ARGV[1]

--1.库存判断：key 不存在按售罄处理（Redis 重启丢失属可接受降级，见预热任务）
local stock = redis.call('get', stockKey)
if not stock or tonumber(stock) <= 0 then
    return 1
end

--2.一人一份判断
if redis.call('sismember', orderKey, customerId) == 1 then
    return 2
end

--3.扣库存 + 打标
redis.call('incrby', stockKey, -1)
redis.call('sadd', orderKey, customerId)
return 0
