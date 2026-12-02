package com.dexentric.expense.expense;

import com.dexentric.expense.common.ValidEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Body of POST /api/expenses. Currency and category are strings checked against
 * their enums, so a bad value gets a clear message listing the allowed ones.
 */
public record CreateExpenseRequest(
        @NotBlank @Size(max = 500) String description,
        @NotNull @Positive BigDecimal amount,
        @NotNull @ValidEnum(enumClass = SupportedCurrency.class) String currency,
        @NotNull @ValidEnum(enumClass = ExpenseCategory.class) String category) {
}
