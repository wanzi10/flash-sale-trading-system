package com.flashsale.service;

import com.flashsale.dto.Result;
import com.flashsale.entity.FlashSaleOrder;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author 江之源
 * @since 2021-12-22
 */
public interface IFlashSaleOrderService extends IService<FlashSaleOrder> {

    /**
     * 秒杀：Redis 预占后投递 RabbitMQ，立即返回 orderId 和 PENDING 状态。
     */
    Result seckill(Long activityId);

    /**
     * 按订单号查询异步处理状态。
     */
    Result queryOrderStatus(Long orderId);
}
