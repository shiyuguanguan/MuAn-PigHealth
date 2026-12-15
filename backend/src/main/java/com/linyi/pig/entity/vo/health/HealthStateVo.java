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
public class HealthStateVo {
    private String ageStage;
    private Integer totalCount;
    private Integer affectedCount;
    private Integer deathCount;
    private BigDecimal temperature;
    private String appetiteChange;
    private Boolean diarrhea;
    private Boolean vomiting;
    private Boolean respiratorySymptoms;
    private Boolean neurologicalSymptoms;
    private String duration;
    private String medicationHistory;
    private List<String> otherSymptoms;
}
