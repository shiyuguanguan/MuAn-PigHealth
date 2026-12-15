package com.linyi.pig.service;

import com.linyi.pig.entity.vo.health.HealthCompletionAnswerVo;
import com.linyi.pig.entity.vo.health.HealthCompletionResultVo;
import com.linyi.pig.entity.vo.health.HealthConversationCompletionVo;

public interface HealthInformationCompletionService {
    HealthCompletionResultVo start(Long caseId);

    HealthCompletionResultVo answer(HealthCompletionAnswerVo answerVo);

    HealthCompletionResultVo completeConversation(HealthConversationCompletionVo completionVo);
}
