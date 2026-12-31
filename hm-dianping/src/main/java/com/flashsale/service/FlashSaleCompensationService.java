package com.flashsale.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Arrays;

/**
 * 只有在确认 RabbitMQ 没有收下消息时，才允许回补 Redis 预占的库存和用户标记。
 */
@Slf4j
@Service
public class FlashSaleCompensationService {

    private static final DefaultRedisScript<Long> COMPENSATE_SCRIPT;

    private static final DefaultRedisScript<Long> RESTORE_STOCK_SCRIPT;

    static {
        COMPENSATE_SCRIPT = new DefaultRedisScript<>();
        COMPENSATE_SCRIPT.setLocation(new ClassPathResource("flash-sale-compensate.lua"));
        COMPENSATE_SCRIPT.setResultType(Long.class);

        RESTORE_STOCK_SCRIPT = new DefaultRedisScript<>();
        RESTORE_STOCK_SCRIPT.setLocation(new ClassPathResource("flash-sale-restore-stock.lua"));
        RESTORE_STOCK_SCRIPT.setResultType(Long.class);
    }

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * @return true 表示确实回补了一次；false 表示用户标记不存在，未重复回补。
     */
    public boolean compensate(Long activityId, Long userId) {
        String stockKey = "flash:stock:" + activityId;
        String orderKey = "flash:buyers:" + activityId;
        try {
            Long result = stringRedisTemplate.execute(
                    COMPENSATE_SCRIPT,
                    Arrays.asList(stockKey, orderKey),
                    userId.toString());
            boolean compensated = result != null && result == 1L;
            if (compensated) {
                log.warn("已补偿 Redis 预占: activityId={}, userId={}", activityId, userId);
            } else {
                log.warn("Redis 预占补偿未执行（用户标记不存在），activityId={}, userId={}", activityId, userId);
            }
            return compensated;
        } catch (Exception e) {
            log.error("Redis 预占补偿失败，需要人工核对: activityId={}, userId={}", activityId, userId, e);
            return false;
        }
    }

    /**
     * 订单超时取消时只归还 Redis 库存，不移除用户购买标记。
     *
     * <p>当前业务规则是“一人一单”：取消后用户不恢复购买资格，避免恶意占库存；
     * 只把库存释放给其他用户。若以后允许取消后重购，需要同时调整数据库唯一索引策略。</p>
     */
    public boolean restoreStockOnly(Long activityId) {
        String stockKey = "flash:stock:" + activityId;
        try {
            Long result = stringRedisTemplate.execute(
                    RESTORE_STOCK_SCRIPT,
                    Arrays.asList(stockKey));
            boolean restored = result != null && result == 1L;
            if (restored) {
                log.warn("订单超时取消，已归还 Redis 库存: activityId={}", activityId);
            } else {
                log.warn("Redis 库存键不存在，未归还库存: activityId={}", activityId);
            }
            return restored;
        } catch (Exception e) {
            log.error("订单超时取消归还 Redis 库存失败，需要人工核对: activityId={}", activityId, e);
            return false;
        }
    }
}
