package com.zhida.server.init;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.framework.llm.entity.LlmConfig;
import com.zhida.framework.llm.mapper.LlmConfigMapper;
import com.zhida.interview.entity.InterviewQuestion;
import com.zhida.interview.mapper.InterviewQuestionMapper;
import com.zhida.job.entity.JobPosition;
import com.zhida.job.mapper.JobPositionMapper;
import com.zhida.system.entity.SysUser;
import com.zhida.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 演示数据初始化（幂等）：仅当 sys_user 为空时执行。
 * 测试账号：candidate/123456、hr/123456、admin/123456
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DemoDataInitializer implements ApplicationRunner {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final InterviewQuestionMapper questionMapper;
    private final LlmConfigMapper llmConfigMapper;
    private final JobPositionMapper positionMapper;

    @Override
    public void run(ApplicationArguments args) {
        if (userMapper.selectCount(null) > 0) {
            log.info("已存在用户数据，跳过演示数据初始化");
            return;
        }
        String pwd = passwordEncoder.encode("123456");
        userMapper.insert(user("candidate", "张三", "CANDIDATE", pwd, "13800138000", "zhangsan@example.com"));
        userMapper.insert(user("hr", "李HR", "HR", pwd, "13900139000", "hr@zhida.ai"));
        userMapper.insert(user("admin", "管理员", "ADMIN", pwd, "13700137000", "admin@zhida.ai"));
        log.info("演示账号已创建: candidate/hr/admin，密码均为 123456");

        if (positionMapper.selectCount(null) == 0) {
            SysUser hr = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery().eq(SysUser::getUsername, "hr"));
            if (hr != null) {
                JobPosition position = new JobPosition();
                position.setHrId(hr.getId());
                position.setName("Java后端工程师");
                position.setDept("研发部");
                position.setJdDesc("负责订单与交易系统开发，要求扎实的 Java 基础、常用框架与高并发经验，有微服务落地经验者优先。");
                position.setSalaryRange("20k-35k");
                position.setLocation("武汉");
                position.setStatus("OPEN");
                position.setHardRules("{\"minEducation\":\"本科\",\"minYears\":3,\"mustSkills\":[\"Java\",\"Spring Boot\",\"MySQL\"],\"plusSkills\":[\"Redis\",\"RabbitMQ\"]}");
                positionMapper.insert(position);
                log.info("演示职位已创建: Java后端工程师（HR: hr）");
            }
        }

        if (questionMapper.selectCount(null) == 0) {
            List<InterviewQuestion> questions = List.of(
                    q("Java后端", "TECH", 3, "请讲讲 HashMap 的底层实现，JDK 8 之后做了哪些优化？",
                            "数组+链表+红黑树；尾插法；扩容阈值；树化条件8/6"),
                    q("Java后端", "TECH", 4, "Redis 缓存穿透、击穿、雪崩分别是什么？你会如何应对？",
                            "穿透=不存在数据→布隆过滤器/空值缓存；击穿=热点过期→互斥锁/逻辑过期；雪崩=批量过期→错峰TTL"),
                    q("Java后端", "TECH", 4, "MySQL 什么情况下索引会失效？请至少举出四种场景。",
                            "最左前缀违反；函数/运算；隐式类型转换；like '%x'；or 连接非索引列"),
                    q("Java后端", "PROJECT", 3, "介绍一个你最有成就感的项目，你在其中承担的角色和解决的最大难题。",
                            "STAR法则；量化结果；个人贡献清晰"),
                    q("Java后端", "PROJECT", 4, "如果让你把一个单体订单系统改造为微服务，你会如何拆分？会遇到什么问题？",
                            "按业务能力拆分；分布式事务；数据一致性；链路追踪"),
                    q("Java后端", "BEHAVIOR", 2, "讲一次你和同事发生技术分歧的经历，最后怎么解决的？",
                            "冲突处理；数据说话；结果导向"),
                    q("Java后端", "SCENARIO", 4, "线上服务突然出现大量超时，你的排查思路是什么？",
                            "先看监控定界；日志/线程dump；依赖服务排查；降级止损优先"),
                    q("前端", "TECH", 3, "Vue3 的响应式系统相比 Vue2 有什么变化？",
                            "Proxy 替代 defineProperty；可监听新增删除属性；ref/reactive"),
                    q("通用", "BEHAVIOR", 2, "你为什么选择我们公司/这个岗位？",
                            "动机真实性；岗位理解；职业规划一致性")
            );
            questions.forEach(questionMapper::insert);
            log.info("演示题库已创建: {} 道题", questions.size());
        }

        if (llmConfigMapper.selectCount(null) == 0) {
            LlmConfig config = new LlmConfig();
            config.setProvider("deepseek");
            config.setBaseUrl("https://api.deepseek.com");
            config.setApiKey("");
            config.setModel("deepseek-chat");
            config.setTemperature(new java.math.BigDecimal("0.7"));
            config.setMock(1);
            config.setEnabled(0);
            llmConfigMapper.insert(config);
            log.info("LLM 默认配置已创建（当前运行于 Mock 模式）");
        }
    }

    private SysUser user(String username, String realName, String role, String pwd, String phone, String email) {
        SysUser u = new SysUser();
        u.setUsername(username);
        u.setRealName(realName);
        u.setRole(role);
        u.setPassword(pwd);
        u.setPhone(phone);
        u.setEmail(email);
        u.setStatus(0);
        return u;
    }

    private InterviewQuestion q(String tag, String type, int difficulty, String content, String points) {
        InterviewQuestion question = new InterviewQuestion();
        question.setPositionTag(tag);
        question.setType(type);
        question.setDifficulty(difficulty);
        question.setContent(content);
        question.setAnswerPoints(points);
        return question;
    }
}
