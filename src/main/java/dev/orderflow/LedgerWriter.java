package dev.orderflow;

import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@StepScope
class LedgerWriter implements ItemWriter<CsvRow> {
    private final Ledger ledger;
    private final String seller;
    private final String run;
    private final int pages;
    private final int retries;

    LedgerWriter(Ledger ledger,
                 @Value("#{jobParameters['seller']}") String seller,
                 @Value("#{jobParameters['run']}") String run,
                 @Value("#{jobParameters['pages']}") int pages,
                 @Value("#{jobParameters['retries']}") int retries) {
        this.ledger = ledger;
        this.seller = seller;
        this.run = run;
        this.pages = pages;
        this.retries = retries;
    }

    @Override
    public void write(Chunk<? extends CsvRow> chunk) throws Exception {
        ledger.write(seller, run, pages, retries, chunk.getItems());
    }
}
