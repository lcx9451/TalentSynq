package com.zhida.interview.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.common.api.R;
import com.zhida.interview.entity.InterviewQuestion;
import com.zhida.interview.mapper.InterviewQuestionMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 求职者题库查询（仅暴露岗位方向）。 */
@Tag(name = "求职者-面试方向")
@RestController
@RequestMapping("/api/candidate/questions")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CANDIDATE')")
public class QuestionCandidateController {

    private final InterviewQuestionMapper questionMapper;

    @Operation(summary = "去重的岗位方向列表（供前端选择面试方向）")
    @GetMapping("/tags")
    public R<List<String>> tags() {
        List<String> tags = questionMapper.selectList(Wrappers.<InterviewQuestion>lambdaQuery()
                        .select(InterviewQuestion::getPositionTag)
                        .orderByAsc(InterviewQuestion::getPositionTag)).stream()
                .map(InterviewQuestion::getPositionTag)
                .distinct()
                .toList();
        return R.ok(tags);
    }
}
