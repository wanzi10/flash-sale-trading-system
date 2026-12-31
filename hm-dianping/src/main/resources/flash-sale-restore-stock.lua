-- 订单超时取消：只归还库存，不移除用户购买标记。
-- 一人一单规则下，取消订单不恢复用户购买资格，避免恶意占库存。
-- KEYS[1] = flash:stock:{activityId}

if redis.call('exists', KEYS[1]) == 1 then
    redis.call('incr', KEYS[1])
    return 1
end
return 0
