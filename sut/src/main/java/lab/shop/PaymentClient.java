package lab.shop;

import java.net.http.HttpClient;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Charges an order at the external payment provider (WireMock with a fixed delay in the lab). */
@Component
public class PaymentClient {

    private final RestClient client;

    public PaymentClient(PaymentProperties properties) {
        HttpClient http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(properties.readTimeout());
        this.client = RestClient.builder().baseUrl(properties.url().toString()).requestFactory(factory).build();
    }

    /** Returns the provider's payment id; throws {@link PaymentFailedException} on any failure. */
    public String charge(long orderId, int amountCents) {
        try {
            Payment payment = client.post().uri("/payments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new Charge(orderId, amountCents))
                    .retrieve()
                    .body(Payment.class);
            if (payment == null || payment.id() == null || payment.id().isBlank())
                throw new PaymentFailedException("payment provider returned no payment id");
            return payment.id();
        } catch (RestClientException e) {
            throw new PaymentFailedException("payment provider call failed: " + e.getClass().getSimpleName());
        }
    }

    record Charge(long orderId, int amountCents) {
    }

    record Payment(String id) {
    }
}
