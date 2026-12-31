package com.flashsale.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.flashsale.dto.LoginFormDTO;
import com.flashsale.dto.Result;
import com.flashsale.entity.User;

import javax.servlet.http.HttpSession;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author 江之源
 * @since 2021-12-22
 */
public interface IUserService extends IService<User> {

    Result sendCode(String phone, HttpSession session);

    Result login(LoginFormDTO loginForm, HttpSession session);

    Result sign();

    Result signCount();

}
