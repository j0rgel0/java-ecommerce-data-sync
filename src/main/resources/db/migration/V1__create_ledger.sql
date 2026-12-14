CREATE TABLE sale_line (
    seller_id VARCHAR(32) NOT NULL,
    order_id VARCHAR(32) NOT NULL,
    line_id VARCHAR(32) NOT NULL,
    sku VARCHAR(32) NOT NULL,
    quantity INT NOT NULL,
    price_cents BIGINT NOT NULL,
    cost_cents BIGINT NOT NULL,
    fee_cents BIGINT NOT NULL,
    currency CHAR(3) NOT NULL,
    sold_on DATE NOT NULL,
    PRIMARY KEY (seller_id, order_id, line_id),
    CONSTRAINT valid_quantity CHECK (quantity BETWEEN 1 AND 10000),
    CONSTRAINT positive_amounts CHECK (price_cents >= 0 AND cost_cents >= 0 AND fee_cents >= 0)
);

CREATE INDEX report_by_seller ON sale_line (seller_id, currency, sold_on);

CREATE TABLE import_receipt (
    id CHAR(36) PRIMARY KEY,
    seller_id VARCHAR(32) NOT NULL,
    result_json TEXT NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);

-- Serialize only the write phase of these small demo imports, even across JVMs.
CREATE TABLE import_guard (id INT PRIMARY KEY);
INSERT INTO import_guard (id) VALUES (1);
