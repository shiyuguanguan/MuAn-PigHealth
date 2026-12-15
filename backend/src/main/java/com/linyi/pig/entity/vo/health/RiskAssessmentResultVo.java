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
public class RiskAssessmentResultVo {
    private Long caseId;
    private String assessmentStatus;
    private String riskLevel;
    private List<String> reasons;
    private List<String> mainEvidence;
    private List<String> missingFields;
    private String message;
    private String ruleVersion;
    private String disclaimer;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date assessedAt;
}
