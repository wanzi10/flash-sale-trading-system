package com.flashsale.service.impl;

import com.flashsale.entity.FlashSaleStock;
import com.flashsale.mapper.FlashSaleStockMapper;
import com.flashsale.service.IFlashSaleStockService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

/**
 * <p>
 * 秒杀优惠券表，与优惠券是一对一关系 服务实现类
 * </p>
 *
 * @author 江之源
 * @since 2022-01-04
 */
@Service
public class FlashSaleStockServiceImpl extends ServiceImpl<FlashSaleStockMapper, FlashSaleStock> implements IFlashSaleStockService {

}
