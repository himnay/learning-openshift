package com.org.openshift.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Year;

/** The size limits match the columns in V1__create_books_table.sql, so a value that is too long is a 400, not a database error. */
public record BookRequest(
        @NotBlank(message = "title is required") @Size(max = 255, message = "title is too long") String title,
        @NotBlank(message = "author is required") @Size(max = 255, message = "author is too long") String author,
        @NotBlank(message = "isbn is required") @Size(max = 32, message = "isbn is too long") String isbn,
        @NotNull(message = "price is required") @DecimalMin(value = "0.0", inclusive = true, message = "price must be >= 0") @Digits(integer = 8, fraction = 2, message = "price must have at most 8 integer and 2 fraction digits") BigDecimal price,
        @Min(value = 1450, message = "publishedYear looks too old") @Max(value = 2100, message = "publishedYear looks too far in the future") Integer publishedYear) {

    public BookRequest {
        if (publishedYear == null) {
            publishedYear = Year.now().getValue();
        }
    }
}
