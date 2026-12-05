package com.zhida.resume.service;

/**
 * HR 侧简历可见性判定：简历通过"投递"关联到职位，职位再归属于某个 HR。
 * 具体实现放在职位域（zhida-job），避免简历模块反向依赖职位模块。
 *
 * <p>取不到实现时由调用方按"不可见"处理，防止因缺少实现而默认放开。
 */
public interface ResumeVisibilityChecker {

    /** 当前登录 HR 是否有权查看该简历。 */
    boolean canCurrentHrAccess(Long resumeId);
}
