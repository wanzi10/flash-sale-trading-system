package com.flashsale.service;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.flashsale.constant.FlashSaleOrderStatus;
import com.flashsale.entity.FlashSaleOrder;
import com.flashsale.mapper.FlashSaleOrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.time.LocalDateTime;

/**
 * 订单取消服务：用户主动取消 + 超时未支付取消。
 *
 * <p>取消时先用条件更新把状态从“未支付”改为“已取消”，只有更新成功的线程才释放库存，
 * 避免定时任务和用户请求同时取消导致库存加两次。</p>
 */
@Slf4j
@Service
public class FlashSaleOrderCancelService {

    @Resource
    private FlashSaleOrderMapper flashSaleOrderMapper;

    @Resource
    private IFlashSaleStockService flashSaleStockService;

    @Resource
    private FlashSaleCompensationService flashSaleCompensationService;

    @Transactional(rollbackFor = Exception.class)
    public boolean cancelByUser(Long orderId, Long userId) {
        FlashSaleOrder order = flashSaleOrderMapper.selectById(orderId);
        if (order == null || !userId.equals(order.getUserId())
                || order.getStatus() == null || order.getStatus() != FlashSaleOrderStatus.UNPAID) {
            return false;
        }
        return cancel(order, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean cancelTimeoutOrder(Long orderId, LocalDateTime deadline) {
        FlashSaleOrder order = flashSaleOrderMapper.selectById(orderId);
        if (order == null || order.getStatus() == null
                || order.getStatus() != FlashSaleOrderStatus.UNPAID
                || order.getCreateTime() == null
                || order.getCreateTime().isAfter(deadline)) {
            return false;
        }
        return cancel(order, deadline);
    }

    private boolean cancel(FlashSaleOrder order, LocalDateTime deadline) {
        UpdateWrapper<FlashSaleOrder> wrapper = new UpdateWrapper<FlashSaleOrder>()
                .eq("id", order.getId())
                .eq("status", FlashSaleOrderStatus.UNPAID)
                .set("status", FlashSaleOrderStatus.CANCELLED)
                .set("update_time", LocalDateTime.now());
        if (deadline != null) {
            wrapper.le("create_time", deadline);
        }

        int updated = flashSaleOrderMapper.update(null, wrapper);
        if (updated == 0) {
            // 另一个线程已经取消或支付，不能重复归还库存。
            return false;
        }

        boolean stockRestored = flashSaleStockService.update()
                .setSql("stock = stock + 1")
                .eq("activity_id", order.getActivityId())
                .update();
        if (!stockRestored) {
            log.error("订单取消后归还数据库库存失败: orderId={}, activityId={}",
                    order.getId(), order.getActivityId());
            throw new IllegalStateException("订单取消归还库存失败");
        }
        flashSaleCompensationService.restoreStockOnly(order.getActivityId());
        log.info("订单已取消并归还库存: orderId={}, userId={}, activityId={}",
                order.getId(), order.getUserId(), order.getActivityId());
        return true;
    }
}
