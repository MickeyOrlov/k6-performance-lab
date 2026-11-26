package lab.shop;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Places an order: reserve stock, charge the payment provider, mark the order paid.
 *
 * <p>{@code lab.payment.in-transaction} selects how the payment call relates to the database
 * transaction, and that is all study 01 changes:
 * <ul>
 *   <li>{@code true} (the planted bottleneck) — one transaction around everything, so the pooled
 *       connection stays checked out for the whole provider round trip;</li>
 *   <li>{@code false} (the fix) — reserve in one short transaction, call the provider with no
 *       connection held, then record the result in a second short transaction; a failed charge
 *       releases the reservation.</li>
 * </ul>
 */
@Service
public class OrderService {

    static final int MAX_ITEMS = 10;
    static final int MAX_QUANTITY = 10;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final PaymentClient payments;
    private final boolean paymentInTransaction;

    public OrderService(JdbcClient jdbc, TransactionTemplate tx, PaymentClient payments, PaymentProperties properties) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.payments = payments;
        this.paymentInTransaction = properties.inTransaction();
    }

    public record Item(long productId, int quantity) {
    }

    public record Order(long id, String status, int totalCents) {
    }

    public Order place(List<Item> items) {
        List<Item> lines = validated(items);
        if (paymentInTransaction) {
            return tx.execute(status -> {
                Order reserved = reserve(lines);
                String paymentId = payments.charge(reserved.id(), reserved.totalCents());
                return markPaid(reserved, paymentId);
            });
        }
        Order reserved = tx.execute(status -> reserve(lines));
        String paymentId;
        try {
            paymentId = payments.charge(reserved.id(), reserved.totalCents());
        } catch (RuntimeException e) {
            tx.executeWithoutResult(status -> release(reserved.id()));
            throw e;
        }
        return tx.execute(status -> markPaid(reserved, paymentId));
    }

    public Optional<Order> find(long id) {
        return jdbc.sql("SELECT id, status, total_cents FROM orders WHERE id = :id")
                .param("id", id)
                .query((rs, n) -> new Order(rs.getLong("id"), rs.getString("status"), rs.getInt("total_cents")))
                .optional();
    }

    private static List<Item> validated(List<Item> items) {
        if (items == null || items.isEmpty() || items.size() > MAX_ITEMS)
            throw new InvalidOrderException("an order has 1.." + MAX_ITEMS + " items");
        var seen = new HashSet<Long>();
        for (Item item : items) {
            if (item == null || item.quantity() < 1 || item.quantity() > MAX_QUANTITY)
                throw new InvalidOrderException("quantity must be 1.." + MAX_QUANTITY);
            if (!seen.add(item.productId()))
                throw new InvalidOrderException("product " + item.productId() + " is listed twice");
        }
        // one lock order for every transaction, so two orders for the same products cannot deadlock
        var sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparingLong(Item::productId));
        return sorted;
    }

    private Order reserve(List<Item> lines) {
        int total = 0;
        var prices = new ArrayList<Integer>(lines.size());
        for (Item line : lines) {
            Optional<Integer> price = jdbc.sql("""
                            UPDATE products SET stock = stock - :quantity
                            WHERE id = :id AND stock >= :quantity
                            RETURNING price_cents""")
                    .param("quantity", line.quantity())
                    .param("id", line.productId())
                    .query(Integer.class)
                    .optional();
            if (price.isEmpty()) {
                boolean exists = jdbc.sql("SELECT count(*) FROM products WHERE id = :id")
                        .param("id", line.productId()).query(Long.class).single() > 0;
                throw exists ? new OutOfStockException(line.productId())
                        : new NotFoundException("product " + line.productId() + " does not exist");
            }
            prices.add(price.get());
            total += price.get() * line.quantity();
        }
        long orderId = jdbc.sql("INSERT INTO orders (status, total_cents) VALUES ('PENDING', :total) RETURNING id")
                .param("total", total)
                .query(Long.class)
                .single();
        for (int i = 0; i < lines.size(); i++) {
            jdbc.sql("""
                            INSERT INTO order_items (order_id, product_id, quantity, price_cents)
                            VALUES (:order, :product, :quantity, :price)""")
                    .param("order", orderId)
                    .param("product", lines.get(i).productId())
                    .param("quantity", lines.get(i).quantity())
                    .param("price", prices.get(i))
                    .update();
        }
        return new Order(orderId, "PENDING", total);
    }

    private Order markPaid(Order reserved, String paymentId) {
        jdbc.sql("UPDATE orders SET status = 'PAID', payment_id = :payment WHERE id = :id")
                .param("payment", paymentId)
                .param("id", reserved.id())
                .update();
        return new Order(reserved.id(), "PAID", reserved.totalCents());
    }

    private void release(long orderId) {
        jdbc.sql("""
                        UPDATE products p SET stock = p.stock + i.quantity
                        FROM order_items i WHERE i.order_id = :id AND p.id = i.product_id""")
                .param("id", orderId)
                .update();
        jdbc.sql("UPDATE orders SET status = 'PAYMENT_FAILED' WHERE id = :id").param("id", orderId).update();
    }
}
