package com.linyi.pig.entity.vo.health;

import com.linyi.pig.entity.HealthEvent;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HealthEventTimelineVo {
    private HealthEvent event;
    private HealthEventPayloadVo payload;
}
