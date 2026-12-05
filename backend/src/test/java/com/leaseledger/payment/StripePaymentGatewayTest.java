package com.leaseledger.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class StripePaymentGatewayTest {

    @Test
    void refusesALiveKeySoTheProjectCanNeverTakeRealMoney() {
        assertThatThrownBy(() -> new StripePaymentGateway(new PaymentProperties("sk_live_abc", "whsec_x", "http://x")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test-mode");
    }

    @Test
    void acceptsATestKey() {
        assertThat(new StripePaymentGateway(new PaymentProperties("sk_test_abc", "whsec_x", "http://x")).name())
                .isEqualTo("STRIPE");
    }

    @Test
    void amountsAreConvertedToFilsExactly() {
        assertThat(PaymentService.toMinorUnits(new BigDecimal("25500.00"))).isEqualTo(2_550_000);
        assertThat(PaymentService.toMinorUnits(new BigDecimal("16666.70"))).isEqualTo(1_666_670);
        assertThatThrownBy(() -> PaymentService.toMinorUnits(new BigDecimal("10.005")))
                .isInstanceOf(ArithmeticException.class); // never silently rounds money
    }
}
