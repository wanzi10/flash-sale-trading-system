package com.flashsale.job;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.flashsale.constant.FlashSaleOrderStatus;
import com.flashsale.entity.FlashSaleOrder;
import com.flashsale.mapper.FlashSaleOrderMapper;
import com.flashsale.service.FlashSaleOrderCancelService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 扫描超时未支付订单并取消。
 *
 * <p>定时任务只负责找候选订单，真正取消在事务服务中通过条件更新完成，
 * 因此和用户主动取消并发时也不会重复加库存。</p>
 */
@Slf4j
@Component
public class FlashSaleOrderTimeoutJob {

    @Resource
    private FlashSaleOrderMapper flashSaleOrderMapper;

    @Resource
    private FlashSaleOrderCancelService flashSaleOrderCancelService;

    @Value("${app.order.timeout-minutes:15}")
    private long timeoutMinutes;

    @Scheduled(fixedDelayString = "${app.order.timeout-scan-ms:60000}")
    public void cancelTimeoutOrders() {
        LocalDateTime deadline = LocalDateTime.now().minusMinutes(timeoutMinutes);
        List<FlashSaleOrder> orders = flashSaleOrderMapper.selectList(
                new QueryWrapper<FlashSaleOrder>()
                        .eq("status", FlashSaleOrderStatus.UNPAID)
                        .le("create_time", deadline)
                        .orderByAsc("create_time")
                        .last("LIMIT 100"));
        if (orders.isEmpty()) {
            return;
        }
        int cancelled = 0;
        for (FlashSaleOrder order : orders) {
            try {
                if (flashSaleOrderCancelService.cancelTimeoutOrder(order.getId(), deadline)) {
                    cancelled++;
                }
            } catch (Exception e) {
                log.error("超时订单取消失败，等待下轮重试: orderId={}", order.getId(), e);
            }
        }
        log.info("超时订单扫描完成: candidates={}, cancelled={}", orders.size(), cancelled);
    }
}
