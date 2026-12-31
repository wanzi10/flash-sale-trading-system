-- 秒杀资格校验脚本：库存校验 + 一人一单校验 + 原子预占。
-- 不在 Lua 中写消息队列；RabbitMQ 投递由 Java 生产者完成。
-- ARGV[1] = activityId
-- ARGV[2] = userId

local activityId = ARGV[1]
local userId = ARGV[2]

local stockKey = 'flash:stock:' .. activityId
-- 一人一单必须按优惠券维度隔离；原版少了 activityId 前缀。
local orderKey = 'flash:buyers:' .. activityId

local stock = tonumber(redis.call('get', stockKey) or '0')
if stock <= 0 then
    return 1
end

if redis.call('sismember', orderKey, userId) == 1 then
    return 2
end

-- 先原子预占 Redis 库存和用户购买标记，再投递 RabbitMQ。
-- 数据库唯一索引 (user_id, activity_id) 是最终幂等兜底。
redis.call('incrby', stockKey, -1)
redis.call('sadd', orderKey, userId)
return 0
