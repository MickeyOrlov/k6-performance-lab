package lab.shop;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Read-only catalogue: one indexed lookup per request, the "cheap" traffic of every study. */
@RestController
public class CatalogController {

    private final JdbcClient jdbc;

    public CatalogController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Product(long id, String name, int priceCents, int stock) {
    }

    @GetMapping("/products/{id}")
    public Product product(@PathVariable long id) {
        return jdbc.sql("SELECT id, name, price_cents, stock FROM products WHERE id = :id")
                .param("id", id)
                .query((rs, n) -> new Product(rs.getLong("id"), rs.getString("name"),
                        rs.getInt("price_cents"), rs.getInt("stock")))
                .optional()
                .orElseThrow(() -> new NotFoundException("product " + id + " does not exist"));
    }
}
