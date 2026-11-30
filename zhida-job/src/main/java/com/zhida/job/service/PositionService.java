package com.zhida.job.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhida.common.api.PageResult;
import com.zhida.common.exception.BizException;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.job.dto.JobDtos;
import com.zhida.job.dto.JobDtos.PositionCreateReq;
import com.zhida.job.dto.JobDtos.PositionUpdateReq;
import com.zhida.job.dto.JobDtos.PositionVO;
import com.zhida.job.entity.JobPosition;
import com.zhida.job.mapper.JobPositionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** HR 职位管理：CRUD / 分页（仅本人可改删）。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PositionService {

    private final JobPositionMapper positionMapper;

    /** 创建职位（归属当前 HR）。 */
    @Transactional
    public PositionVO create(PositionCreateReq req) {
        JobPosition position = new JobPosition();
        position.setHrId(SecurityUtils.currentId());
        position.setName(req.name());
        position.setDept(req.dept());
        position.setJdDesc(req.jdDesc());
        position.setSalaryRange(req.salaryRange());
        position.setLocation(req.location());
        if (StringUtils.hasText(req.status())) {
            if (!JobPosition.STATUS_OPEN.equals(req.status()) && !JobPosition.STATUS_CLOSED.equals(req.status())) {
                throw new BizException("状态仅支持 OPEN/CLOSED");
            }
            position.setStatus(req.status());
        } else {
            position.setStatus(JobPosition.STATUS_OPEN);
        }
        position.setHardRules(req.hardRules() == null ? null : req.hardRules().toJson());
        position.setDeleted(0);
        positionMapper.insert(position);
        return PositionVO.of(position);
    }

    /** 更新职位（仅本人）。 */
    @Transactional
    public PositionVO update(Long id, PositionUpdateReq req) {
        JobPosition position = requireOwned(id);
        req.applyTo(position);
        positionMapper.updateById(position);
        return PositionVO.of(position);
    }

    /** 删除职位（仅本人，逻辑删除）。 */
    @Transactional
    public void delete(Long id) {
        JobPosition position = requireOwned(id);
        positionMapper.deleteById(position.getId());
        log.info("职位已删除: positionId={} hrId={}", id, position.getHrId());
    }

    /** 职位详情（仅本人）。 */
    public PositionVO detail(Long id) {
        return PositionVO.of(requireOwned(id));
    }

    /** HR 我的职位分页（keyword 匹配职位名/部门，status 过滤）。 */
    public PageResult<PositionVO> pageMine(long pageNum, long pageSize, String keyword, String status) {
        Page<JobPosition> page = positionMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<JobPosition>lambdaQuery()
                        .eq(JobPosition::getHrId, SecurityUtils.currentId())
                        .and(StringUtils.hasText(keyword), w -> w
                                .like(JobPosition::getName, keyword)
                                .or().like(JobPosition::getDept, keyword))
                        .eq(StringUtils.hasText(status), JobPosition::getStatus, status)
                        .orderByDesc(JobPosition::getId));
        return toPage(page);
    }

    /** 求职者公开职位分页（仅 OPEN）。 */
    public PageResult<JobDtos.CandidateJobVO> pageOpen(long pageNum, long pageSize, String keyword, String location) {
        Page<JobPosition> page = positionMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<JobPosition>lambdaQuery()
                        .eq(JobPosition::getStatus, JobPosition.STATUS_OPEN)
                        .and(StringUtils.hasText(keyword), w -> w
                                .like(JobPosition::getName, keyword)
                                .or().like(JobPosition::getDept, keyword)
                                .or().like(JobPosition::getJdDesc, keyword))
                        .like(StringUtils.hasText(location), JobPosition::getLocation, location)
                        .orderByDesc(JobPosition::getId));
        return new PageResult<>(page.getTotal(), page.getPages(), page.getCurrent(), page.getSize(),
                page.getRecords().stream().map(JobDtos.CandidateJobVO::of).toList());
    }

    /** 求职者职位详情（仅 OPEN 可见）。 */
    public JobDtos.CandidateJobVO openDetail(Long id) {
        JobPosition position = positionMapper.selectById(id);
        if (position == null || !JobPosition.STATUS_OPEN.equals(position.getStatus())) {
            throw new BizException("职位不存在或已关闭");
        }
        return JobDtos.CandidateJobVO.of(position);
    }

    /** 校验职位存在（供投递/上传等内部流程），不校验归属。 */
    public JobPosition requireExists(Long id) {
        JobPosition position = positionMapper.selectById(id);
        if (position == null) {
            throw new BizException("职位不存在");
        }
        return position;
    }

    /** 校验职位存在且 OPEN（投递前置条件）。 */
    public JobPosition requireOpen(Long id) {
        JobPosition position = requireExists(id);
        if (!JobPosition.STATUS_OPEN.equals(position.getStatus())) {
            throw new BizException("职位已关闭，无法投递");
        }
        return position;
    }

    /** 仅本人可操作（HR 改删自己的职位）。 */
    public JobPosition requireOwned(Long id) {
        JobPosition position = requireExists(id);
        if (!position.getHrId().equals(SecurityUtils.currentId())) {
            throw new BizException(403, "无权操作他人职位");
        }
        return position;
    }

    private PageResult<PositionVO> toPage(Page<JobPosition> page) {
        return new PageResult<>(page.getTotal(), page.getPages(), page.getCurrent(), page.getSize(),
                page.getRecords().stream().map(PositionVO::of).toList());
    }
}
