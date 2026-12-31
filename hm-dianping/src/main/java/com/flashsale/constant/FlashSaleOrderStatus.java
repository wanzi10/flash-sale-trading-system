package com.flashsale.constant;

/**
 * 订单状态。本项目只覆盖未支付和超时取消，支付/核销由后续履约系统扩展。
 */
public final class FlashSaleOrderStatus {

    public static final int UNPAID = 1;
    public static final int CANCELLED = 4;

    private FlashSaleOrderStatus() {
    }
}
