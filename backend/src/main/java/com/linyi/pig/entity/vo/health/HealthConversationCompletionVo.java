package com.linyi.pig.entity.vo.health;

import lombok.Data;

import java.util.List;

@Data
public class HealthConversationCompletionVo {
    private String text;
    private HealthStateVo healthState;
    private Integer followUpRound;
    private Boolean answer;
    private List<String> pendingFields;
    private List<String> pendingQuestions;
    private List<List<String>> pendingQuestionTargets;
}
