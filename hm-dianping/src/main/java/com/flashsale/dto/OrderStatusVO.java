package com.flashsale.dto;

import com.flashsale.entity.FlashSaleOrder;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 订单状态查询返回。数据库订单存在时才返回 order 详情。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderStatusVO {

    private Long orderId;

    private String status;

    private String message;

    private FlashSaleOrder order;
}
