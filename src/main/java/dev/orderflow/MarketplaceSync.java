package dev.orderflow;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.BAD_GATEWAY;

@Service
class MarketplaceSync {
    private static final int MAX_PAGES = 20;
    private final MarketplaceClient client;
    private final ImportService imports;

    MarketplaceSync(MarketplaceClient client, ImportService imports) {
        this.client = client;
        this.imports = imports;
    }

    Ledger.Receipt run(String seller) throws Exception {
        var seen = new HashSet<String>();
        var csv = new StringBuilder(CsvRow.HEADER).append('\n');
        String cursor = "";
        int retries = 0, rows = 0;
        do {
            if (!seen.add(cursor) || seen.size() > MAX_PAGES || !cursor.matches("[a-zA-Z0-9_-]{0,64}")) {
                throw new ResponseStatusException(BAD_GATEWAY, "Invalid marketplace cursor");
            }
            MarketplaceClient.Page page;
            int attempt = 1;
            while (true) {
                try {
                    page = client.get(seller, cursor, attempt);
                    break;
                } catch (MarketplaceClient.UpstreamFailure failure) {
                    if ((failure.status != 429 && failure.status < 500) || attempt >= 3) {
                        throw new ResponseStatusException(BAD_GATEWAY, "Marketplace unavailable");
                    }
                    try {
                        Thread.sleep(100L << (attempt - 1));
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new ResponseStatusException(BAD_GATEWAY, "Sync interrupted");
                    }
                    attempt++;
                    retries++;
                }
            }
            if (page == null || page.rows() == null || page.rows().isEmpty()) {
                throw new ResponseStatusException(BAD_GATEWAY, "Empty marketplace page");
            }
            for (var row : page.rows()) {
                if (row == null || row.length() > 512 || row.contains("\n") || row.contains("\r")
                        || ++rows > ImportService.MAX_ROWS) {
                    throw new ResponseStatusException(BAD_GATEWAY, "Invalid marketplace row");
                }
                csv.append(row).append('\n');
            }
            cursor = page.nextCursor();
        } while (cursor != null);
        return imports.run(seller, csv.toString().getBytes(StandardCharsets.UTF_8), seen.size(), retries);
    }
}
