-- 限量商品回补（预扣的反向操作）：还库存 + 移除已购标记，一次往返原子完成
-- KEYS[1] = seckill:stock:{itemId}   库存 String
-- KEYS[2] = seckill:order:{itemId}   已购顾客 Set
-- ARGV[1] = customerId
-- 返回：1 回补成功 / 0 该用户本就不在集合里（重复回补或消息重放），不做任何变更
--
-- ⚠️ 为什么先 SREM 再 INCR、且用返回值判重：
--    消费者失败重试会多次走到这里。若无条件 INCR，同一单被"还两次库存"= 凭空超卖。
--    SREM 返回实际移除数：0 说明这个名额早还不过了，直接跳过 INCR —— 幂等就靠这一步。

local removed = redis.call('srem', KEYS[2], ARGV[1])
if removed == 0 then
    return 0
end
redis.call('incrby', KEYS[1], 1)
return 1
