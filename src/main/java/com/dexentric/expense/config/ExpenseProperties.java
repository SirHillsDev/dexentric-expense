package com.dexentric.expense.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * Binds the "expense.*" settings in application.yml.
 * approvalThreshold comes from the EXPENSE_APPROVAL_THRESHOLD environment variable.
 */
@ConfigurationProperties(prefix = "expense")
public record ExpenseProperties(BigDecimal approvalThreshold) {
}
