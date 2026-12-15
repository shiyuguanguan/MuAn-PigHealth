package com.linyi.pig.entity.vo.health;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HealthEventPayloadVo {
    private Integer affectedCount;
    private Integer deathCount;
    private BigDecimal temperature;
    private String feedIntakeChange;
    private Boolean vomiting;
    private String medication;
    private String symptomDescription;
    private String symptomDuration;
    private String additionalInfo;
    private Boolean diarrhea;
    private Boolean respiratorySymptoms;
    private Boolean neurologicalSymptoms;
    private List<String> otherSymptoms;
    private Integer followUpRound;
    private Boolean informationCollectionCompleted;
    private List<String> followUpAnswers;
    private RiskAssessmentResultVo riskAssessment;
    private HealthDecisionResultVo healthDecision;
    private String changeDescription;
    private Integer affectedCountChange;
    private Integer deathCountChange;
}
