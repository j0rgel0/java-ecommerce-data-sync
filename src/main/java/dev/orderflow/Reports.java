package dev.orderflow;

import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class Reports {
    record Product(String sku, long units, long grossCents, long costCents, long feeCents, long profitCents) {}
    record Day(LocalDate date, long grossCents, long profitCents) {}
    record Report(String seller, String currency, long units, long grossCents, long costCents,
                  long feeCents, long profitCents, List<Product> products, List<Day> daily) {}

    private final JdbcTemplate db;

    Reports(JdbcTemplate db) { this.db = db; }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Report forSeller(String seller, String currency) {
        var products = db.query("""
            SELECT sku, SUM(quantity) AS units, SUM(quantity * price_cents) AS gross,
                   SUM(quantity * cost_cents) AS costs, SUM(fee_cents) AS fees
            FROM sale_line WHERE seller_id = ? AND currency = ?
            GROUP BY sku ORDER BY gross DESC, sku
            """, (rs, i) -> {
                long gross = rs.getLong("gross"), costs = rs.getLong("costs"), fees = rs.getLong("fees");
                return new Product(rs.getString("sku"), rs.getLong("units"), gross, costs, fees, gross - costs - fees);
            }, seller, currency);
        var days = db.query("""
            SELECT sold_on, SUM(quantity * price_cents) AS gross,
                   SUM(quantity * (price_cents - cost_cents) - fee_cents) AS contribution
            FROM sale_line WHERE seller_id = ? AND currency = ?
            GROUP BY sold_on ORDER BY sold_on
            """, (rs, i) -> new Day(rs.getObject("sold_on", LocalDate.class),
                    rs.getLong("gross"), rs.getLong("contribution")), seller, currency);
        long units = 0, gross = 0, costs = 0, fees = 0;
        for (var product : products) {
            units += product.units();
            gross += product.grossCents();
            costs += product.costCents();
            fees += product.feeCents();
        }
        return new Report(seller, currency, units, gross, costs, fees, gross - costs - fees, products, days);
    }
}
