package com.s2.saga.order.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.List;

public record CreateOrderRequest(
        @NotBlank String customerId,
        @NotEmpty List<@Valid Item> items,
        @NotNull @Valid Address shippingAddress) {

    public record Item(
            @NotBlank String sku,
            @Positive int quantity,
            @NotNull @DecimalMin("0.01") BigDecimal unitPrice) {
    }

    public record Address(
            @NotBlank String line1,
            @NotBlank String city,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "must be a 6 digit pincode") String pincode) {
    }
}
