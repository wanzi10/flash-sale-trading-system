package com.flashsale.utils;

public final class RedisConstants {

    public static final String LOGIN_CODE_KEY = "login:code:";
    public static final Long LOGIN_CODE_TTL = 2L;
    public static final String LOGIN_USER_KEY = "login:token:";
    public static final Long LOGIN_USER_TTL = 36000L;

    public static final String FLASH_STOCK_KEY = "flash:stock:";
    public static final String FLASH_BUYERS_KEY = "flash:buyers:";
    public static final String USER_SIGN_KEY = "sign:";

    private RedisConstants() {
    }
}
