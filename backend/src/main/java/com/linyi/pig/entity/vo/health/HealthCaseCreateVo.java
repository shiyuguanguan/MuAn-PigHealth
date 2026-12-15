package com.linyi.pig.entity.vo.health;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class HealthCaseCreateVo {
    private String caseName;
    private String penName;
    private String ageStage;
    private Integer totalCount;
    private Integer affectedCount;
    private Integer deathCount;
    private BigDecimal temperature;
    private String feedIntakeChange;
    private Boolean vomiting;
    private String medication;
    private String symptomDescription;
    private String symptomDuration;
    private String additionalInfo;
}
