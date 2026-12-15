package com.linyi.pig.entity.vo.health;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HealthDecisionResultVo {
    private Long caseId;
    private String riskLevel;
    private String healthSummary;
    private List<String> attentionDirections;
    private List<String> recommendedActions;
    private List<String> monitoringItems;
    private List<String> veterinarianTriggers;
    private List<HealthKnowledgeSourceVo> sources;
    private boolean knowledgeRetrieved;
    private String modelName;
    private String disclaimer;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date generatedAt;
}
