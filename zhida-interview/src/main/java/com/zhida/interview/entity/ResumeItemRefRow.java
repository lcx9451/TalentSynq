package com.zhida.interview.entity;

import lombok.Data;

/**
 * 简历经历行的只读投影（面试模块用）。content 是 JSON：
 * WORK / PROJECT 里含 company/title/name/role/startDate/endDate/highlights。
 */
@Data
public class ResumeItemRefRow {

    private String type;

    private String content;

    private String orgName;

    private String roleName;
}
