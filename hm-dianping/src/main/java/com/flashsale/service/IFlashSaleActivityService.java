package com.flashsale.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.flashsale.entity.FlashSaleActivity;

import java.util.List;

/**
 * 限时抢购活动服务。
 */
public interface IFlashSaleActivityService extends IService<FlashSaleActivity> {

    /**
     * 创建活动并初始化库存。
     */
    void createActivity(FlashSaleActivity activity);

    /**
     * 查询已上架活动。
     */
    List<FlashSaleActivity> listActive();
}
