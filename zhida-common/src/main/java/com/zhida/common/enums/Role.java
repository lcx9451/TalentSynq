package com.zhida.common.enums;

/** 系统角色。 */
public enum Role {
    CANDIDATE, HR, ADMIN;

    /** 是否允许自行注册（管理员不允许注册） */
    public static boolean registerable(String value) {
        return "CANDIDATE".equals(value) || "HR".equals(value);
    }
}
