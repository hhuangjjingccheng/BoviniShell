package com.jgl.bovinishell.model.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 领域校验结果值对象。
 * <p>
 * 封装领域实体验证状态与具体的错误信息，支持多错误收集与链式校验。
 */
public class ValidationResult {
    private final List<String> errors = new ArrayList<>();

    public ValidationResult() {
    }

    public static ValidationResult valid() {
        return new ValidationResult();
    }

    public static ValidationResult error(String errorMessage) {
        ValidationResult result = new ValidationResult();
        result.addError(errorMessage);
        return result;
    }

    public static ValidationResult error(List<String> errorMessages) {
        ValidationResult result = new ValidationResult();
        if (errorMessages != null) {
            for (String msg : errorMessages) {
                result.addError(msg);
            }
        }
        return result;
    }

    public void addError(String message) {
        if (message != null && !message.isBlank() && !errors.contains(message)) {
            errors.add(message);
        }
    }

    public boolean isValid() {
        return errors.isEmpty();
    }

    public boolean hasErrors() {
        return !errors.isEmpty();
    }

    public List<String> getErrors() {
        return Collections.unmodifiableList(errors);
    }

    public String getFirstError() {
        return errors.isEmpty() ? null : errors.get(0);
    }

    public String getCombinedErrors(String delimiter) {
        return String.join(delimiter != null ? delimiter : "; ", errors);
    }

    @Override
    public String toString() {
        return isValid() ? "ValidationResult[valid]" : "ValidationResult[invalid: " + getCombinedErrors("; ") + "]";
    }
}
