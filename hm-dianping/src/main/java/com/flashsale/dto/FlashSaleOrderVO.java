package com.flashsale.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 秒杀请求被受理后的返回值：订单号 + 异步处理状态。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FlashSaleOrderVO {

    private Long orderId;

    private String status;

    private String message;
}
