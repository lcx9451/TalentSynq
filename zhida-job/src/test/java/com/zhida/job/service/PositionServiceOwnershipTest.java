package com.zhida.job.service;

import com.zhida.common.exception.BizException;
import com.zhida.framework.security.LoginUser;
import com.zhida.job.entity.JobPosition;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/** 职位归属校验：HR 只能操作自己的职位（筛选池、简历、决策走的都是这条）。 */
@ExtendWith(MockitoExtension.class)
class PositionServiceOwnershipTest {

    @Mock
    private JobPositionMapper positionMapper;

    @InjectMocks
    private PositionService positionService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void loginAs(long hrId) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new LoginUser(hrId, "hr-" + hrId, "", "HR"), null, List.of()));
    }

    private JobPosition position(long hrId) {
        JobPosition position = new JobPosition();
        position.setId(1L);
        position.setHrId(hrId);
        position.setName("Java后端工程师");
        return position;
    }

    @Test
    void ownerCanOperateOwnPosition() {
        loginAs(2L);
        when(positionMapper.selectById(1L)).thenReturn(position(2L));

        assertEquals(1L, positionService.requireOwned(1L).getId());
    }

    @Test
    void otherHrGets403() {
        loginAs(99L);
        when(positionMapper.selectById(1L)).thenReturn(position(2L));

        BizException ex = assertThrows(BizException.class, () -> positionService.requireOwned(1L));
        assertEquals(403, ex.getCode());
    }

    @Test
    void missingPositionIsRejected() {
        loginAs(2L);
        when(positionMapper.selectById(404L)).thenReturn(null);

        BizException ex = assertThrows(BizException.class, () -> positionService.requireOwned(404L));
        assertEquals("职位不存在", ex.getMessage());
    }
}
