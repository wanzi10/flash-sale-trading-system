package com.flashsale.constant;

/**
 * 异步下单请求状态。状态落在数据库 tb_flash_sale_request 中，不使用易丢失的临时变量。
 */
public final class FlashSaleStatus {

    public static final String PENDING = "PENDING";
    public static final String SUCCESS = "SUCCESS";
    public static final String FAILED = "FAILED";
    /**
     * 生产者确认超时，消息可能已经投递，也可能没有；不能据此恢复 Redis 库存。
     */
    public static final String UNCERTAIN = "UNCERTAIN";

    /**
     * 已创建订单，但用户超时未支付，库存已释放。
     */
    public static final String CANCELLED = "CANCELLED";

    private FlashSaleStatus() {
    }
}
