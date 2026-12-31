package com.flashsale.controller;

import com.flashsale.dto.Result;
import com.flashsale.entity.FlashSaleActivity;
import com.flashsale.service.IFlashSaleActivityService;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

/**
 * 限时抢购活动管理接口。
 */
@RestController
@RequestMapping("/flash-sale/activities")
public class FlashSaleActivityController {

    @Resource
    private IFlashSaleActivityService flashSaleActivityService;

    /**
     * 创建活动，同时写入库存表并把库存预热到 Redis。
     */
    @PostMapping
    public Result createActivity(@RequestBody FlashSaleActivity activity) {
        flashSaleActivityService.createActivity(activity);
        return Result.ok(activity.getId());
    }

    /**
     * 查询已上架活动。
     */
    @GetMapping
    public Result listActivities() {
        return Result.ok(flashSaleActivityService.listActive());
    }

    /**
     * 查询活动详情。
     */
    @GetMapping("/{activityId}")
    public Result queryActivity(@PathVariable Long activityId) {
        return Result.ok(flashSaleActivityService.getById(activityId));
    }
}
