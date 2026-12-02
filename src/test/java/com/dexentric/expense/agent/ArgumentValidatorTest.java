package com.dexentric.expense.agent;

import com.dexentric.expense.agent.ToolSpec.Field;
import com.dexentric.expense.common.exception.BadRequestException;
import com.dexentric.expense.user.Role;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArgumentValidatorTest {

    private final ArgumentValidator validator = new ArgumentValidator();
    private final ToolSpec tool = new ToolSpec("test_tool", "test",
            List.of(
                    Field.id("expense_id", "id"),
                    Field.amount("amount", "amount"),
                    Field.text("comment", "comment", true, 10)),
            Set.of(Role.EMPLOYEE),
            (actor, args) -> null);

    @Test
    void rejectsUnknownArgument() {
        assertThatThrownBy(() -> validator.validate(tool, Map.of(
                "expense_id", UUID.randomUUID().toString(), "comment", "ok", "hack", "x")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("unknown argument 'hack'");
    }

    @Test
    void rejectsMissingRequiredArgument() {
        assertThatThrownBy(() -> validator.validate(tool, Map.of("comment", "ok")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("missing required argument 'expense_id'");
    }

    @Test
    void rejectsStringWhereNumberExpected() {
        assertThatThrownBy(() -> validator.validate(tool, Map.of(
                "expense_id", UUID.randomUUID().toString(), "amount", "500", "comment", "ok")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("'amount' must be a number");
    }

    @Test
    void rejectsZeroOrNegativeAmount() {
        assertThatThrownBy(() -> validator.validate(tool, Map.of(
                "expense_id", UUID.randomUUID().toString(), "amount", 0, "comment", "ok")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("greater than zero");
    }

    @Test
    void rejectsMalformedUuid() {
        assertThatThrownBy(() -> validator.validate(tool, Map.of("expense_id", "not-a-uuid", "comment", "ok")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("must be a UUID");
    }

    @Test
    void collectsAllProblemsInOneError() {
        assertThatThrownBy(() -> validator.validate(tool, Map.of("hack", 1)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("unknown argument 'hack'")
                .hasMessageContaining("missing required argument 'expense_id'")
                .hasMessageContaining("missing required argument 'comment'");
    }

    @Test
    void convertsValidArgumentsToTypedValues() {
        UUID id = UUID.randomUUID();
        Map<String, Object> typed = validator.validate(tool, Map.of(
                "expense_id", id.toString(), "amount", 499.5, "comment", "ok"));

        assertThat(typed.get("expense_id")).isEqualTo(id);
        assertThat(typed.get("amount")).isEqualTo(new BigDecimal("499.5"));
        assertThat(typed.get("comment")).isEqualTo("ok");
    }
}
