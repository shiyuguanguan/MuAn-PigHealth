package com.linyi.pig.controller;

import com.linyi.pig.common.model.Result;
import com.linyi.pig.entity.HealthCase;
import com.linyi.pig.entity.vo.health.HealthCaseCreateVo;
import com.linyi.pig.entity.vo.health.HealthCaseDetailVo;
import com.linyi.pig.entity.vo.health.HealthConversationCompletionVo;
import com.linyi.pig.entity.vo.health.HealthCompletionAnswerVo;
import com.linyi.pig.entity.vo.health.HealthCompletionResultVo;
import com.linyi.pig.entity.vo.health.HealthDecisionResultVo;
import com.linyi.pig.entity.vo.health.HealthFollowUpCreateVo;
import com.linyi.pig.entity.vo.health.RiskAssessmentResultVo;
import com.linyi.pig.service.HealthCaseService;
import com.linyi.pig.service.HealthInformationCompletionService;
import com.linyi.pig.service.HealthDecisionService;
import com.linyi.pig.service.HealthFollowUpService;
import com.linyi.pig.service.RiskAssessmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "健康事件管理")
@RestController
@RequestMapping("/healthCase")
public class HealthCaseController {

    private final HealthCaseService healthCaseService;
    private final HealthInformationCompletionService healthInformationCompletionService;
    private final RiskAssessmentService riskAssessmentService;
    private final HealthDecisionService healthDecisionService;
    private final HealthFollowUpService healthFollowUpService;

    public HealthCaseController(HealthCaseService healthCaseService,
                                HealthInformationCompletionService healthInformationCompletionService,
                                RiskAssessmentService riskAssessmentService,
                                HealthDecisionService healthDecisionService,
                                HealthFollowUpService healthFollowUpService) {
        this.healthCaseService = healthCaseService;
        this.healthInformationCompletionService = healthInformationCompletionService;
        this.riskAssessmentService = riskAssessmentService;
        this.healthDecisionService = healthDecisionService;
        this.healthFollowUpService = healthFollowUpService;
    }

    @Operation(summary = "创建健康病例及初始健康事件")
    @PostMapping("/create")
    public Result<HealthCaseDetailVo> create(@RequestBody HealthCaseCreateVo createVo) {
        return Result.success("健康事件保存成功", healthCaseService.createInitialEvent(createVo));
    }

    @Operation(summary = "查询当前用户的健康病例详情")
    @GetMapping("/getInfo")
    public Result<HealthCaseDetailVo> getInfo(@RequestParam Long id) {
        return Result.success(healthCaseService.getMyCaseDetail(id));
    }

    @Operation(summary = "查询当前用户的健康病例列表")
    @GetMapping("/list")
    public Result<List<HealthCase>> list() {
        return Result.success(healthCaseService.listMyCases());
    }

    @Operation(summary = "开始智能健康信息补全")
    @PostMapping("/completion/start")
    public Result<HealthCompletionResultVo> startCompletion(@RequestParam Long id) {
        return Result.success(healthInformationCompletionService.start(id));
    }

    @Operation(summary = "提交健康信息补充回答")
    @PostMapping("/completion/answer")
    public Result<HealthCompletionResultVo> answerCompletion(@RequestBody HealthCompletionAnswerVo answerVo) {
        return Result.success(healthInformationCompletionService.answer(answerVo));
    }

    @Operation(summary = "智能兽医会话中的健康信息抽取与受控补问")
    @PostMapping("/completion/conversation")
    public Result<HealthCompletionResultVo> completeConversation(
            @RequestBody HealthConversationCompletionVo completionVo) {
        return Result.success(healthInformationCompletionService.completeConversation(completionVo));
    }

    @Operation(summary = "对当前用户的健康病例执行规则风险分级")
    @PostMapping("/risk/assess")
    public Result<RiskAssessmentResultVo> assessRisk(@RequestParam Long id) {
        return Result.success("风险研判已完成", riskAssessmentService.assess(id));
    }

    @Operation(summary = "基于已保存健康状态、风险结果和RAG生成辅助决策")
    @PostMapping("/decision/generate")
    public Result<HealthDecisionResultVo> generateDecision(@RequestParam Long id) {
        return Result.success("辅助决策已生成", healthDecisionService.generate(id));
    }

    @Operation(summary = "追加后续健康记录并重新执行风险和辅助决策")
    @PostMapping("/follow-up")
    public Result<HealthCaseDetailVo> appendFollowUp(@RequestBody HealthFollowUpCreateVo createVo) {
        return Result.success("后续健康记录已保存并完成重新研判", healthFollowUpService.append(createVo));
    }
}
