package com.pedidos.api_pedidos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Exercises the real financial calculator with independent expected monetary values. */
class TabFinancialCalculatorTests {
    private final TabFinancialCalculator calculator = new TabFinancialCalculator();

    @ParameterizedTest(name = "TU03: base {0} resulta em taxa {1} e total {2}")
    @MethodSource("discountThresholds")
    @DisplayName("TU03-TU04: taxa e desconto respeitam os limites monetários")
    void calculatesThresholdValues(String subtotal, String expectedRate, String expectedTotal) {
        TabFinancialCalculator.Breakdown result = calculator.calculate(new BigDecimal(subtotal));

        assertMoney(expectedRate, result.discountRate());
        assertMoney(expectedTotal, result.totalValue());
    }

    static Stream<Arguments> discountThresholds() {
        return Stream.of(
                Arguments.of("190.46", "0.0000", "199.98"), // base arredondada: 199,98
                Arguments.of("190.47", "0.0000", "199.99"), // base arredondada: 199,99
                Arguments.of("190.48", "0.1000", "180.00"), // base arredondada: 200,00
                Arguments.of("190.49", "0.1000", "180.01"), // base arredondada: 200,01
                Arguments.of("285.70", "0.1000", "269.99"), // base arredondada: 299,99
                Arguments.of("285.72", "0.1500", "255.01"), // base arredondada: 300,01
                Arguments.of("285.71", "0.1500", "255.00")); // base arredondada: 300,00
    }

    @ParameterizedTest(name = "RN03: base {0} usa desconto {1}")
    @MethodSource("exactDiscountBases")
    @DisplayName("RN03: percentuais mudam exatamente nos limites de 200 e 300")
    void appliesExactDiscountBoundaries(String base, String expectedRate) {
        assertMoney(expectedRate, calculator.discountRateFor(new BigDecimal(base)));
    }

    static Stream<Arguments> exactDiscountBases() {
        return Stream.of(
                Arguments.of("199.99", "0.0000"),
                Arguments.of("200.00", "0.10"),
                Arguments.of("200.01", "0.10"),
                Arguments.of("299.99", "0.10"),
                Arguments.of("300.00", "0.15"),
                Arguments.of("300.01", "0.15"));
    }

    @ParameterizedTest(name = "TU17: subtotal {0} arredonda taxa para {1}")
    @MethodSource("feeRounding")
    @DisplayName("TU17: taxa de serviço é arredondada em duas casas com HALF_UP")
    void roundsServiceFeeHalfUp(String subtotal, String expectedFee) {
        TabFinancialCalculator.Breakdown result = calculator.calculate(new BigDecimal(subtotal));
        assertMoney(expectedFee, result.serviceFeeAmount());
    }

    static Stream<Arguments> feeRounding() {
        return Stream.of(Arguments.of("0.10", "0.01"), Arguments.of("0.30", "0.02"));
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual));
    }
}
