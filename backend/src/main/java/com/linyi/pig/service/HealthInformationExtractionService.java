package com.linyi.pig.service;

import com.linyi.pig.entity.vo.health.HealthStateVo;

import java.util.List;

public interface HealthInformationExtractionService {
    HealthStateVo extract(HealthStateVo currentState, String text);

    HealthStateVo extractAnswer(HealthStateVo currentState, String text,
                                List<String> pendingFields, List<String> pendingQuestions,
                                List<List<String>> pendingQuestionTargets);
}
