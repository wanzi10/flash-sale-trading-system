-- Redis 库存和一人一单的回补脚本。
-- 只有用户仍在订单集合中才回补，避免重复回补库存。
-- KEYS[1] = flash:stock:{activityId}
-- KEYS[2] = flash:buyers:{activityId}
-- ARGV[1] = userId

if redis.call('sismember', KEYS[2], ARGV[1]) == 1 then
    redis.call('srem', KEYS[2], ARGV[1])
    redis.call('incr', KEYS[1])
    return 1
end
return 0
