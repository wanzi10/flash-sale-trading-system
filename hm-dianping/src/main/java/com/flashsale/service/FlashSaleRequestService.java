package com.flashsale.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.flashsale.constant.FlashSaleStatus;
import com.flashsale.dto.FlashSaleOrderMessage;
import com.flashsale.entity.FlashSaleRequest;
import com.flashsale.mapper.FlashSaleRequestMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 秒杀请求状态服务：给前端提供 PENDING / SUCCESS / FAILED / UNCERTAIN 的可查询状态。
 */
@Slf4j
@Service
public class FlashSaleRequestService extends ServiceImpl<FlashSaleRequestMapper, FlashSaleRequest> {

    private static final int MAX_ERROR_LENGTH = 500;

    @Transactional(rollbackFor = Exception.class)
    public void createPending(FlashSaleOrderMessage message) {
        FlashSaleRequest request = new FlashSaleRequest()
                .setRequestId(message.getMessageId())
                .setOrderId(message.getOrderId())
                .setUserId(message.getUserId())
                .setActivityId(message.getActivityId())
                .setStatus(FlashSaleStatus.PENDING)
                .setCreateTime(message.getCreateTime());
        if (!save(request)) {
            throw new IllegalStateException("保存秒杀请求状态失败");
        }
    }

    public FlashSaleRequest getByOrderId(Long orderId) {
        return getOne(new QueryWrapper<FlashSaleRequest>()
                .eq("order_id", orderId)
                .last("LIMIT 1"), false);
    }

    /**
     * 在订单事务内调用；状态更新失败会让订单事务一起回滚，避免订单已写但状态永远 PENDING。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean markSuccess(Long orderId) {
        UpdateWrapper<FlashSaleRequest> wrapper = new UpdateWrapper<FlashSaleRequest>()
                .eq("order_id", orderId)
                .set("status", FlashSaleStatus.SUCCESS)
                .set("error_msg", null);
        boolean updated = update(wrapper);
        if (!updated) {
            log.warn("订单 {} 的成功状态未更新，可能请求记录不存在或已是 SUCCESS", orderId);
        }
        return updated;
    }

    /**
     * 失败状态不能覆盖已经成功的记录。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean markFailed(Long orderId, String errorMsg) {
        UpdateWrapper<FlashSaleRequest> wrapper = new UpdateWrapper<FlashSaleRequest>()
                .eq("order_id", orderId)
                .ne("status", FlashSaleStatus.SUCCESS)
                .set("status", FlashSaleStatus.FAILED)
                .set("error_msg", truncate(errorMsg));
        return update(wrapper);
    }

    /**
     * 只有仍为 PENDING 的请求才允许变成 UNCERTAIN，避免覆盖消费者已经写入的 SUCCESS。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean markUncertain(Long orderId, String errorMsg) {
        UpdateWrapper<FlashSaleRequest> wrapper = new UpdateWrapper<FlashSaleRequest>()
                .eq("order_id", orderId)
                .eq("status", FlashSaleStatus.PENDING)
                .set("status", FlashSaleStatus.UNCERTAIN)
                .set("error_msg", truncate(errorMsg));
        return update(wrapper);
    }

    private String truncate(String text) {
        if (text == null || text.length() <= MAX_ERROR_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_ERROR_LENGTH);
    }
}
