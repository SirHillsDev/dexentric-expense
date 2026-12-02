package com.dexentric.expense.common.notification;

import com.dexentric.expense.user.Role;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Mock notifications: writes a log line instead of sending email. */
@Slf4j
@Service
public class LoggingNotificationService implements NotificationService {

    @Override
    public void notifyApprover(UUID expenseId, Role approverRole) {
        log.info("[MOCK NOTIFICATION] Expense {} needs review by {}", expenseId, approverRole);
    }
}
