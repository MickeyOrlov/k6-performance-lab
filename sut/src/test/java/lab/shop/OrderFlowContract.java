package lab.shop;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * What the order flow guarantees in both modes of the study-01 flag. Subclasses pick the mode;
 * only where the payment call sits relative to the transaction differs between them.
 */
abstract class OrderFlowContract {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.7-alpine");

    // loopback bind: a wildcard listener can lose its connections to another process on macOS
    static final WireMockServer PAYMENTS =
            new WireMockServer(WireMockConfiguration.options().dynamicPort().bindAddress("127.0.0.1"));

    static {
        POSTGRES.start();
        PAYMENTS.start();
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("lab.payment.url", PAYMENTS::baseUrl);
    }

    @Autowired
    TestRestTemplate http;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void paymentsSucceed() {
        PAYMENTS.resetAll();
        PAYMENTS.stubFor(post(urlEqualTo("/payments")).willReturn(okJson("{\"id\":\"pay-1\"}")));
    }

    static void paymentsFail() {
        PAYMENTS.stubFor(post(urlEqualTo("/payments")).willReturn(aResponse().withStatus(500)));
    }

    @SuppressWarnings("rawtypes")
    ResponseEntity<Map> order(long productId, int quantity) {
        return http.postForEntity("/orders",
                Map.of("items", List.of(Map.of("productId", productId, "quantity", quantity))), Map.class);
    }

    int stock(long productId) {
        return jdbc.sql("SELECT stock FROM products WHERE id = :id").param("id", productId)
                .query(Integer.class).single();
    }

    long ordersWithStatus(String status) {
        return jdbc.sql("SELECT count(*) FROM orders WHERE status = :s").param("s", status)
                .query(Long.class).single();
    }

    @Test
    void aPaidOrderTakesItsItemsFromStock() {
        int before = stock(7);

        var response = order(7, 2);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).containsEntry("status", "PAID");
        assertThat(stock(7)).isEqualTo(before - 2);
        long id = ((Number) response.getBody().get("id")).longValue();
        assertThat(http.getForEntity("/orders/" + id, Map.class).getBody()).containsEntry("status", "PAID");
    }

    @Test
    void aFailedChargeGivesTheStockBack() {
        paymentsFail();
        int before = stock(11);

        assertThat(order(11, 1).getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(stock(11)).isEqualTo(before);
    }

    @Test
    void anUnknownProductIsNotFoundAndAnInvalidOrderIsRejected() {
        assertThat(http.getForEntity("/products/999999", Map.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(order(999999, 1).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(order(1, 0).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
