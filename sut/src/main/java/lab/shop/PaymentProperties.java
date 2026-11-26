package lab.shop;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The payment provider and where the shop calls it.
 *
 * @param inTransaction study 01's bottleneck: call the provider while the order transaction (and
 *                      therefore a pooled database connection) is still open
 */
@ConfigurationProperties("lab.payment")
public record PaymentProperties(URI url, boolean inTransaction, Duration connectTimeout, Duration readTimeout) {
}
