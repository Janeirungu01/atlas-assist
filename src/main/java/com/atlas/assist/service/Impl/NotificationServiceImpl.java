package com.atlas.assist.service.Impl;

import com.atlas.assist.model.SupportCase;
import com.atlas.assist.service.NotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class NotificationServiceImpl implements NotificationService {

    @Override
    public void notifyCaseCreated(SupportCase supportcase) {
        log.info("Notification dispatched for supportCaseId={}, tenantId={}, caseType={}",
                supportcase.getId(), supportcase.getTenantId(), supportcase.getCaseType());
    }

}
