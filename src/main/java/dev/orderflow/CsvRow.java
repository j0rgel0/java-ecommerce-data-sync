package dev.orderflow;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.regex.Pattern;

/** A constrained sales export. Each physical line is one record, including malformed rows. */
record CsvRow(int line, Sale sale, String error) {
    static final String HEADER = "order_id,line_id,sku,quantity,unit_price,unit_cost,fee,currency,sold_on";
    static final Pattern ID = Pattern.compile("[A-Z0-9][A-Z0-9_-]{0,31}");
    static final Set<String> CURRENCIES = Set.of("USD", "MXN");
    private static final Pattern MONEY = Pattern.compile("[0-9]{1,6}(\\.[0-9]{1,2})?");

    record Sale(String order, String item, String sku, int quantity, long priceCents,
                long costCents, long feeCents, String currency, LocalDate date) {}

    private static long cents(String value) {
        return new BigDecimal(value).movePointRight(2).longValueExact();
    }

    static CsvRow parse(String raw, int line) {
        // No field in this contract can contain a comma, embedded quote or newline.
        String[] c = raw.split(",", -1);
        for (int i = 0; i < c.length; i++) {
            String cell = c[i].strip();
            if (cell.length() >= 2 && cell.startsWith("\"") && cell.endsWith("\"")) {
                cell = cell.substring(1, cell.length() - 1);
            }
            if (cell.contains("\"")) return new CsvRow(line, null, "MALFORMED_CSV");
            c[i] = cell;
        }
        if (c.length != 9) return new CsvRow(line, null, "COLUMN_COUNT");
        for (int i = 0; i < 3; i++) {
            if (!ID.matcher(c[i]).matches()) return new CsvRow(line, null, "IDENTIFIER");
        }
        if (!c[3].matches("[1-9][0-9]{0,4}") || Integer.parseInt(c[3]) > 10000) {
            return new CsvRow(line, null, "QUANTITY");
        }
        for (int i = 4; i <= 6; i++) {
            if (!MONEY.matcher(c[i]).matches()) return new CsvRow(line, null, "MONEY");
        }
        if (!CURRENCIES.contains(c[7])) return new CsvRow(line, null, "CURRENCY");
        try {
            var date = LocalDate.parse(c[8]);
            if (date.getYear() < 1000 || date.getYear() > 9999) return new CsvRow(line, null, "DATE");
            return new CsvRow(line, new Sale(c[0], c[1], c[2], Integer.parseInt(c[3]),
                cents(c[4]), cents(c[5]), cents(c[6]), c[7], date), null);
        } catch (DateTimeParseException e) {
            return new CsvRow(line, null, "DATE");
        }
    }
}
