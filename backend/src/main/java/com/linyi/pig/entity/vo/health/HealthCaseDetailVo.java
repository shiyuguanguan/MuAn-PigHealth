package com.linyi.pig.entity.vo.health;

import com.linyi.pig.entity.HealthCase;
import com.linyi.pig.entity.HealthEvent;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HealthCaseDetailVo {
    private HealthCase healthCase;
    private HealthEvent firstEvent;
    private HealthEventPayloadVo payload;
    private RiskAssessmentResultVo riskAssessment;
    private HealthDecisionResultVo healthDecision;
    private HealthEvent latestEvent;
    private List<HealthEventTimelineVo> timeline;
}
