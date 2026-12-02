package com.dexentric.expense;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point. @SpringBootApplication turns on component scanning for this
 * package and all sub-packages (config, security, user, expense, ...).
 * @ConfigurationPropertiesScan registers the expense.* settings class (config/ExpenseProperties).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class ExpenseReqApplication {

    public static void main(String[] args) {
        SpringApplication.run(ExpenseReqApplication.class, args);
    }

}
