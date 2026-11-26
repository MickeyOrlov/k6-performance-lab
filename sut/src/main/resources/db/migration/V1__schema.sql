CREATE TABLE products (
    id          BIGINT PRIMARY KEY,
    name        TEXT    NOT NULL,
    price_cents INTEGER NOT NULL CHECK (price_cents > 0),
    stock       INTEGER NOT NULL CHECK (stock >= 0)
);

CREATE TABLE orders (
    id          BIGSERIAL PRIMARY KEY,
    status      TEXT        NOT NULL,
    total_cents INTEGER     NOT NULL,
    payment_id  TEXT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE order_items (
    order_id    BIGINT  NOT NULL REFERENCES orders (id),
    product_id  BIGINT  NOT NULL REFERENCES products (id),
    quantity    INTEGER NOT NULL CHECK (quantity > 0),
    price_cents INTEGER NOT NULL,
    PRIMARY KEY (order_id, product_id)
);

-- A catalogue big enough that random picks rarely collide on one row: row-lock contention is a
-- later study, not a side effect of this one. Stock is large so no run sells out.
INSERT INTO products (id, name, price_cents, stock)
SELECT n, 'Product ' || n, 100 + (n * 37) % 9900, 1000000000
FROM generate_series(1, 1000) AS n;
