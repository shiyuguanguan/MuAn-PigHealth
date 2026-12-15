package com.linyi.pig.service;

import com.linyi.pig.entity.vo.health.RiskAssessmentResultVo;

public interface RiskAssessmentService {
    RiskAssessmentResultVo assess(Long caseId);
}
