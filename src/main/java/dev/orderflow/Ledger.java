package dev.orderflow;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.NOT_FOUND;

@Repository
class Ledger {
    record Issue(int line, String code) {}
    record Receipt(String id, String seller, int inserted, int duplicates, int rejected,
                   int pages, int retries, List<Issue> issues) {}

    private final JdbcTemplate db;
    private final ObjectMapper json;

    Ledger(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    // Called once in the Spring Batch chunk transaction. A receipt commits with its sales.
    void write(String seller, String id, int pages, int retries, List<? extends CsvRow> rows) throws Exception {
        db.queryForObject("SELECT id FROM import_guard WHERE id = 1 FOR UPDATE", Integer.class);
        var issues = new ArrayList<Issue>();
        int inserted = 0, duplicates = 0;
        for (CsvRow row : rows) {
            if (row.error() != null) {
                issues.add(new Issue(row.line(), row.error()));
                continue;
            }
            var sale = row.sale();
            var existing = db.query("""
                SELECT * FROM sale_line WHERE seller_id = ? AND order_id = ? AND line_id = ? FOR UPDATE
                """, (rs, i) -> new CsvRow.Sale(rs.getString("order_id"), rs.getString("line_id"),
                    rs.getString("sku"), rs.getInt("quantity"), rs.getLong("price_cents"),
                    rs.getLong("cost_cents"), rs.getLong("fee_cents"), rs.getString("currency"),
                    rs.getObject("sold_on", LocalDate.class)), seller, sale.order(), sale.item());
            if (existing.isEmpty()) {
                db.update("""
                    INSERT INTO sale_line (seller_id, order_id, line_id, sku, quantity,
                        price_cents, cost_cents, fee_cents, currency, sold_on)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, seller, sale.order(), sale.item(), sale.sku(), sale.quantity(),
                    sale.priceCents(), sale.costCents(), sale.feeCents(), sale.currency(), sale.date());
                inserted++;
            } else if (existing.get(0).equals(sale)) {
                duplicates++;
            } else {
                issues.add(new Issue(row.line(), "KEY_CONFLICT"));
            }
        }
        var receipt = new Receipt(id, seller, inserted, duplicates, issues.size(), pages, retries, issues);
        db.update("INSERT INTO import_receipt (id, seller_id, result_json) VALUES (?, ?, ?)",
            id, seller, json.writeValueAsString(receipt));
    }

    Receipt receipt(String seller, String id) {
        var found = db.queryForList("SELECT result_json FROM import_receipt WHERE seller_id = ? AND id = ?",
            String.class, seller, id);
        if (found.isEmpty()) throw new ResponseStatusException(NOT_FOUND, "Import not found");
        try {
            return json.readValue(found.get(0), Receipt.class);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Unreadable import receipt", error);
        }
    }
}
