package com.linyi.pig.entity.vo.health;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HealthCompletionResultVo {
    private Long caseId;
    private HealthStateVo healthState;
    private List<String> missingFields;
    private List<String> questions;
    private List<List<String>> questionTargets;
    private String questionText;
    private Integer followUpRound;
    private Integer maxFollowUpRounds;
    private Boolean completed;
}
