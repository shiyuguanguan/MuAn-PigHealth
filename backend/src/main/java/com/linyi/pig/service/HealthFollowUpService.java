package com.linyi.pig.service;

import com.linyi.pig.entity.vo.health.HealthCaseDetailVo;
import com.linyi.pig.entity.vo.health.HealthFollowUpCreateVo;

public interface HealthFollowUpService {
    HealthCaseDetailVo append(HealthFollowUpCreateVo createVo);
}
