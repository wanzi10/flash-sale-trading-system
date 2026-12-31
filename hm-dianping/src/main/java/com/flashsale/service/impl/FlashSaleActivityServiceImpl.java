package com.flashsale.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.flashsale.entity.FlashSaleActivity;
import com.flashsale.entity.FlashSaleStock;
import com.flashsale.mapper.FlashSaleActivityMapper;
import com.flashsale.service.IFlashSaleActivityService;
import com.flashsale.service.IFlashSaleStockService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.List;

import static com.flashsale.utils.RedisConstants.FLASH_STOCK_KEY;

/**
 * 限时抢购活动服务实现。
 */
@Service
public class FlashSaleActivityServiceImpl extends ServiceImpl<FlashSaleActivityMapper, FlashSaleActivity>
        implements IFlashSaleActivityService {

    @Resource
    private IFlashSaleStockService flashSaleStockService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void createActivity(FlashSaleActivity activity) {
        if (activity.getStock() == null || activity.getStock() <= 0) {
            throw new IllegalArgumentException("活动库存必须大于 0");
        }
        if (activity.getBeginTime() == null || activity.getEndTime() == null) {
            throw new IllegalArgumentException("活动开始时间和结束时间不能为空");
        }
        if (activity.getType() == null) {
            activity.setType(1);
        }
        if (activity.getStatus() == null) {
            activity.setStatus(1);
        }
        save(activity);

        FlashSaleStock stock = new FlashSaleStock()
                .setActivityId(activity.getId())
                .setStock(activity.getStock())
                .setBeginTime(activity.getBeginTime())
                .setEndTime(activity.getEndTime());
        flashSaleStockService.save(stock);

        stringRedisTemplate.opsForValue()
                .set(FLASH_STOCK_KEY + activity.getId(), activity.getStock().toString());
    }

    @Override
    public List<FlashSaleActivity> listActive() {
        return list(new QueryWrapper<FlashSaleActivity>()
                .eq("status", 1)
                .orderByDesc("create_time"));
    }
}
