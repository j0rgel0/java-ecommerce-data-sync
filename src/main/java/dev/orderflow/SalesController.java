package dev.orderflow;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/sellers/{seller}")
class SalesController {
    private final ImportService imports;
    private final Ledger ledger;
    private final Reports reports;
    private final MarketplaceSync sync;

    SalesController(ImportService imports, Ledger ledger, Reports reports, MarketplaceSync sync) {
        this.imports = imports;
        this.ledger = ledger;
        this.reports = reports;
        this.sync = sync;
    }

    @ModelAttribute
    void checkSeller(@PathVariable String seller) {
        if (!CsvRow.ID.matcher(seller).matches()) {
            throw new ResponseStatusException(BAD_REQUEST, "Use an uppercase seller identifier");
        }
    }

    @PostMapping(path = "/imports", consumes = "text/csv")
    @ResponseStatus(CREATED)
    Ledger.Receipt upload(@PathVariable String seller, HttpServletRequest request) throws Exception {
        return imports.run(seller, request.getInputStream().readNBytes(ImportService.MAX_BYTES + 1), 0, 0);
    }

    @GetMapping("/imports/{id}")
    Ledger.Receipt receipt(@PathVariable String seller, @PathVariable String id) {
        return ledger.receipt(seller, id);
    }

    @PostMapping("/sync")
    @ResponseStatus(CREATED)
    Ledger.Receipt sync(@PathVariable String seller) throws Exception {
        return sync.run(seller);
    }

    @GetMapping("/report")
    Reports.Report report(@PathVariable String seller, @RequestParam(defaultValue = "USD") String currency) {
        if (!CsvRow.CURRENCIES.contains(currency)) {
            throw new ResponseStatusException(BAD_REQUEST, "Currency must be USD or MXN");
        }
        return reports.forSeller(seller, currency);
    }
}
