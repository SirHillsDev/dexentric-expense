package com.dexentric.expense.common.notification;

import com.dexentric.expense.user.Role;

import java.util.UUID;

/** Sends messages to approvers. The prototype uses a mock; no real email is sent. */
public interface NotificationService {

    void notifyApprover(UUID expenseId, Role approverRole);
}
