package com.zhida.interview.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhida.common.api.PageResult;
import com.zhida.common.api.R;
import com.zhida.common.exception.BizException;
import com.zhida.interview.dto.InterviewDtos.QuestionUpsertReq;
import com.zhida.interview.dto.InterviewDtos.QuestionVO;
import com.zhida.interview.entity.InterviewQuestion;
import com.zhida.interview.mapper.InterviewQuestionMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 管理端题库管理。 */
@Tag(name = "管理端-面试题库")
@RestController
@RequestMapping("/api/admin/questions")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class QuestionAdminController {

    private final InterviewQuestionMapper questionMapper;

    @Operation(summary = "分页查询题目（positionTag/type/difficulty 过滤）")
    @GetMapping
    public R<PageResult<QuestionVO>> page(@RequestParam(defaultValue = "1") long pageNum,
                                          @RequestParam(defaultValue = "10") long pageSize,
                                          @RequestParam(required = false) String positionTag,
                                          @RequestParam(required = false) String type,
                                          @RequestParam(required = false) Integer difficulty) {
        Page<InterviewQuestion> page = questionMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<InterviewQuestion>lambdaQuery()
                        .like(StringUtils.hasText(positionTag), InterviewQuestion::getPositionTag, positionTag)
                        .eq(StringUtils.hasText(type), InterviewQuestion::getType, type)
                        .eq(difficulty != null, InterviewQuestion::getDifficulty, difficulty)
                        .orderByDesc(InterviewQuestion::getId));
        List<QuestionVO> list = page.getRecords().stream().map(QuestionAdminController::toVO).toList();
        return R.ok(new PageResult<>(page.getTotal(), page.getPages(), page.getCurrent(), page.getSize(), list));
    }

    @Operation(summary = "新增题目")
    @PostMapping
    public R<QuestionVO> create(@Valid @RequestBody QuestionUpsertReq req) {
        InterviewQuestion q = new InterviewQuestion();
        apply(q, req);
        questionMapper.insert(q);
        return R.ok(toVO(q));
    }

    @Operation(summary = "修改题目")
    @PutMapping("/{id}")
    public R<QuestionVO> update(@PathVariable Long id, @Valid @RequestBody QuestionUpsertReq req) {
        InterviewQuestion q = questionMapper.selectById(id);
        if (q == null) {
            throw new BizException("题目不存在");
        }
        apply(q, req);
        questionMapper.updateById(q);
        return R.ok(toVO(q));
    }

    /** 删除为逻辑删（interview_question.deleted，@TableLogic 自动生效）。 */
    @Operation(summary = "删除题目（逻辑删）")
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        if (questionMapper.deleteById(id) == 0) {
            throw new BizException("题目不存在");
        }
        return R.ok();
    }

    private static QuestionVO toVO(InterviewQuestion q) {
        return new QuestionVO(q.getId(), q.getPositionTag(), q.getType(), q.getDifficulty(),
                q.getContent(), q.getAnswerPoints(), q.getCreateTime());
    }

    private void apply(InterviewQuestion q, QuestionUpsertReq req) {
        q.setContent(req.content());
        q.setPositionTag(req.positionTag());
        q.setType(req.type());
        q.setDifficulty(req.difficulty() == null ? 3 : req.difficulty());
        q.setAnswerPoints(req.answerPoints());
    }
}
