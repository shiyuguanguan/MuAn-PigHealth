package com.linyi.pig.entity.vo.health;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class HealthFollowUpCreateVo {
    private Long caseId;
    private String changeDescription;
}
