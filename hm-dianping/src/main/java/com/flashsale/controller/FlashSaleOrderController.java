package com.flashsale.controller;


import com.flashsale.dto.Result;
import com.flashsale.service.FlashSaleOrderCancelService;
import com.flashsale.service.IFlashSaleOrderService;
import com.flashsale.utils.UserHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

/**
 * <p>
 *  前端控制器
 * </p>
 *
 * @author 江之源
 * @since 2021-12-22
 */
@RestController
@RequestMapping("/flash-order")
public class FlashSaleOrderController {
    @Resource
    private IFlashSaleOrderService flashSaleOrderService;

    @Resource
    private FlashSaleOrderCancelService flashSaleOrderCancelService;
    @PostMapping("seckill/{activityId}")
    public Result seckill(@PathVariable("activityId") Long activityId) {
        return flashSaleOrderService.seckill(activityId);
    }

    /**
     * 前端轮询订单处理状态。
     * 返回 PENDING / SUCCESS / FAILED / UNCERTAIN / CANCELLED。
     */
    @GetMapping("{orderId}/status")
    public Result queryOrderStatus(@PathVariable("orderId") Long orderId) {
        return flashSaleOrderService.queryOrderStatus(orderId);
    }

    /**
     * 用户主动取消未支付订单。超时订单由定时任务自动取消。
     */
    @PostMapping("{orderId}/cancel")
    public Result cancelOrder(@PathVariable("orderId") Long orderId) {
        if (UserHolder.getUser() == null) {
            return Result.fail("请先登录");
        }
        boolean cancelled = flashSaleOrderCancelService.cancelByUser(
                orderId, UserHolder.getUser().getId());
        return cancelled
                ? Result.ok("订单已取消，库存已释放")
                : Result.fail("订单不存在、状态不可取消或无权操作");
    }
}
