package com.linyi.pig.service;

import com.linyi.pig.entity.vo.health.HealthDecisionResultVo;

public interface HealthDecisionService {
    HealthDecisionResultVo generate(Long caseId);
}
