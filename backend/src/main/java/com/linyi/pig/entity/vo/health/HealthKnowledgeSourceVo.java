package com.linyi.pig.entity.vo.health;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HealthKnowledgeSourceVo {
    private String name;
    private String excerpt;
}
