package lab.shop;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** The fix: two short transactions with the payment call between them. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "lab.payment.in-transaction=false")
class PaymentOutsideTransactionTest extends OrderFlowContract {

    @Test
    void aFailedChargeLeavesAFailedOrderBehind() {
        paymentsFail();
        long failedBefore = ordersWithStatus("PAYMENT_FAILED");

        order(5, 1);

        assertThat(ordersWithStatus("PAYMENT_FAILED")).isEqualTo(failedBefore + 1);
    }
}
