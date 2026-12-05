package com.zhida.job.service;

import com.zhida.framework.security.LoginUser;
import com.zhida.job.entity.JobApplication;
import com.zhida.job.mapper.JobApplicationMapper;
import com.zhida.job.mapper.JobPositionMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** HR 简历可见性：简历必须出现在"本人职位"的投递记录里才可查看（防横向越权）。 */
@ExtendWith(MockitoExtension.class)
class HrResumeVisibilityCheckerTest {

    @Mock
    private JobApplicationMapper applicationMapper;

    @Mock
    private JobPositionMapper positionMapper;

    @InjectMocks
    private HrResumeVisibilityChecker checker;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void loginAs(long hrId) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new LoginUser(hrId, "hr-" + hrId, "", "HR"), null, List.of()));
    }

    private JobApplication applicationOf(long positionId) {
        JobApplication application = new JobApplication();
        application.setPositionId(positionId);
        application.setResumeId(1L);
        return application;
    }

    @Test
    void resumeWithoutAnyApplicationIsInvisible() {
        loginAs(2L);
        when(applicationMapper.selectList(any())).thenReturn(List.of());

        assertFalse(checker.canCurrentHrAccess(1L));
    }

    @Test
    void resumeUnderOtherHrPositionIsInvisible() {
        loginAs(99L);
        when(applicationMapper.selectList(any())).thenReturn(List.of(applicationOf(1L)));
        when(positionMapper.selectCount(any())).thenReturn(0L);

        assertFalse(checker.canCurrentHrAccess(1L));
    }

    @Test
    void resumeUnderOwnPositionIsVisible() {
        loginAs(2L);
        when(applicationMapper.selectList(any())).thenReturn(List.of(applicationOf(1L)));
        when(positionMapper.selectCount(any())).thenReturn(1L);

        assertTrue(checker.canCurrentHrAccess(1L));
    }

    @Test
    void nullResumeIdIsRejected() {
        loginAs(2L);

        assertFalse(checker.canCurrentHrAccess(null));
    }
}
