package com.zhida.job.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.job.entity.JobApplication;
import com.zhida.job.entity.JobPosition;
import com.zhida.job.mapper.JobApplicationMapper;
import com.zhida.job.mapper.JobPositionMapper;
import com.zhida.resume.service.ResumeVisibilityChecker;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * HR 简历可见性实现：该简历必须出现在当前 HR 自己职位下的某条投递记录里。
 * 只做一次"投递→职位"的反查，不引入额外表与缓存，避免出现新的越权口子。
 */
@Component
@RequiredArgsConstructor
public class HrResumeVisibilityChecker implements ResumeVisibilityChecker {

    private final JobApplicationMapper applicationMapper;
    private final JobPositionMapper positionMapper;

    @Override
    public boolean canCurrentHrAccess(Long resumeId) {
        if (resumeId == null) {
            return false;
        }
        List<JobApplication> applications = applicationMapper.selectList(
                Wrappers.<JobApplication>lambdaQuery().eq(JobApplication::getResumeId, resumeId));
        if (applications.isEmpty()) {
            return false;
        }
        List<Long> positionIds = applications.stream()
                .map(JobApplication::getPositionId)
                .distinct()
                .toList();
        Long hrId = SecurityUtils.currentId();
        return positionMapper.selectCount(Wrappers.<JobPosition>lambdaQuery()
                .in(JobPosition::getId, positionIds)
                .eq(JobPosition::getHrId, hrId)) > 0;
    }
}
