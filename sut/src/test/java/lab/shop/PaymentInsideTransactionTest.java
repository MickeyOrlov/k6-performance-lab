package lab.shop;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** The planted bottleneck: one transaction around the payment call. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "lab.payment.in-transaction=true")
class PaymentInsideTransactionTest extends OrderFlowContract {

    @Test
    void aFailedChargeRollsTheWholeOrderBack() {
        paymentsFail();
        long failedBefore = ordersWithStatus("PAYMENT_FAILED");
        long pendingBefore = ordersWithStatus("PENDING");

        order(3, 1);

        assertThat(ordersWithStatus("PAYMENT_FAILED")).isEqualTo(failedBefore);
        assertThat(ordersWithStatus("PENDING")).isEqualTo(pendingBefore);
    }
}
