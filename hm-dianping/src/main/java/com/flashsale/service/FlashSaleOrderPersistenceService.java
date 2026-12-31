package com.flashsale.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.flashsale.constant.FlashSaleOrderStatus;
import com.flashsale.dto.FlashSaleOrderMessage;
import com.flashsale.entity.FlashSaleOrder;
import com.flashsale.mapper.FlashSaleOrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;

/**
 * 订单落库与幂等处理。
 *
 * <p>订单插入和请求状态置为 SUCCESS 在同一个数据库事务中完成。
 * 消费者只能在该方法成功返回（事务已提交）后 ACK。</p>
 */
@Slf4j
@Service
public class FlashSaleOrderPersistenceService {

    public enum DuplicateOutcome {
        /**
         * 同一订单号已经落库，是重复消息。
         */
        DUPLICATE_MESSAGE,
        /**
         * 同一用户对同一优惠券已经有订单，是业务重复请求。
         */
        DUPLICATE_BUSINESS
    }

    @Resource
    private IFlashSaleStockService flashSaleStockService;

    @Resource
    private FlashSaleOrderMapper flashSaleOrderMapper;

    @Resource
    private FlashSaleRequestService flashSaleRequestService;

    @Transactional(rollbackFor = Exception.class)
    public void createOrder(FlashSaleOrderMessage message) {
        FlashSaleOrder existing = flashSaleOrderMapper.selectById(message.getOrderId());
        if (existing != null) {
            log.info("订单已存在，按重复消息处理: messageId={}, orderId={}",
                    message.getMessageId(), message.getOrderId());
            flashSaleRequestService.markSuccess(message.getOrderId());
            return;
        }

        boolean stockDeducted = flashSaleStockService.update()
                .setSql("stock = stock - 1")
                .eq("activity_id", message.getActivityId())
                .gt("stock", 0)
                .update();
        if (!stockDeducted) {
            // 事务回滚，不能 ACK；交给重试，重试耗尽后进入 DLQ 等待人工核对。
            throw new IllegalStateException("数据库库存不足，订单创建失败: orderId=" + message.getOrderId());
        }

        FlashSaleOrder order = new FlashSaleOrder()
                .setId(message.getOrderId())
                .setUserId(message.getUserId())
                .setActivityId(message.getActivityId())
                .setPayType(1)
                .setStatus(FlashSaleOrderStatus.UNPAID)
                .setCreateTime(message.getCreateTime());
        // 数据库唯一索引 (user_id, activity_id) 与主键 order_id 共同兜底幂等。
        flashSaleOrderMapper.insert(order);

        flashSaleRequestService.markSuccess(message.getOrderId());
        log.info("订单落库成功: messageId={}, orderId={}, userId={}, activityId={}",
                message.getMessageId(), message.getOrderId(), message.getUserId(), message.getActivityId());
    }

    /**
     * 捕获 DuplicateKeyException 后调用。必须在原事务回滚之后执行。
     */
    @Transactional(rollbackFor = Exception.class)
    public DuplicateOutcome handleDuplicate(FlashSaleOrderMessage message) {
        FlashSaleOrder sameOrder = flashSaleOrderMapper.selectById(message.getOrderId());
        if (sameOrder != null) {
            log.info("检测到同一订单号的重复投递，直接视为成功: messageId={}, orderId={}",
                    message.getMessageId(), message.getOrderId());
            flashSaleRequestService.markSuccess(message.getOrderId());
            return DuplicateOutcome.DUPLICATE_MESSAGE;
        }

        FlashSaleOrder conflict = flashSaleOrderMapper.selectOne(new QueryWrapper<FlashSaleOrder>()
                .eq("user_id", message.getUserId())
                .eq("activity_id", message.getActivityId())
                .last("LIMIT 1"));
        if (conflict != null) {
            log.warn("唯一索引拦截重复订单: messageId={}, wantedOrderId={}, existingOrderId={}",
                    message.getMessageId(), message.getOrderId(), conflict.getId());
            flashSaleRequestService.markFailed(message.getOrderId(),
                    "同一用户对同一优惠券已存在订单，唯一索引拦截了重复创建");
            return DuplicateOutcome.DUPLICATE_BUSINESS;
        }

        // 有唯一键冲突却查不到冲突行，不能假装成功，继续重试并最终进入 DLQ。
        throw new IllegalStateException("唯一键冲突但未找到已存在订单: orderId=" + message.getOrderId());
    }
}
