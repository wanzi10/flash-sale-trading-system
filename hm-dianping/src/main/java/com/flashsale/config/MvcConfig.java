package com.flashsale.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import javax.annotation.Resource;

@Configuration
public class MvcConfig implements WebMvcConfigurer {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Override
    public void addInterceptors(org.springframework.web.servlet.config.annotation.InterceptorRegistry registry) {
        // 先根据 token 恢复登录用户，再判断是否需要拦截
        registry.addInterceptor(new com.flashsale.utils.RefreshTokenInterceptor(stringRedisTemplate)).addPathPatterns("/**");
        // 添加登录拦截器，拦截未登录的请求
        registry.addInterceptor(new com.flashsale.utils.LoginInterceptor())
                .excludePathPatterns(
                        "/user/code",
                        "/user/login",
                        "/flash-sale/activities",
                        "/flash-sale/activities/**"
                );
    }
}
