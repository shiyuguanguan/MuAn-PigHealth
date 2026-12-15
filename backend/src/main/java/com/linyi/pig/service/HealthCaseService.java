package com.linyi.pig.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.linyi.pig.entity.HealthCase;
import com.linyi.pig.entity.vo.health.HealthCaseCreateVo;
import com.linyi.pig.entity.vo.health.HealthCaseDetailVo;

import java.util.List;

public interface HealthCaseService extends IService<HealthCase> {
    HealthCaseDetailVo createInitialEvent(HealthCaseCreateVo createVo);

    HealthCaseDetailVo getMyCaseDetail(Long caseId);

    List<HealthCase> listMyCases();
}
