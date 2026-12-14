package dev.orderflow;

import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration
class BatchConfiguration {
    @Bean
    Job salesImport(JobRepository repository, Step validateAndStore) {
        return new JobBuilder("salesImport", repository).preventRestart().start(validateAndStore).build();
    }

    @Bean
    Step validateAndStore(JobRepository repository, PlatformTransactionManager tx,
                          FlatFileItemReader<CsvRow> csvReader, LedgerWriter ledgerWriter) {
        // A bounded upload always fits in a single transaction. Retry by uploading the file again.
        return new StepBuilder("validateAndStore", repository)
            .<CsvRow, CsvRow>chunk(ImportService.MAX_ROWS + 1, tx)
            .reader(csvReader).writer(ledgerWriter).build();
    }

    @Bean
    @StepScope
    FlatFileItemReader<CsvRow> csvReader(@Value("#{jobParameters['path']}") String path) {
        return new FlatFileItemReaderBuilder<CsvRow>().name("salesCsv")
            .resource(new FileSystemResource(path)).encoding("UTF-8").linesToSkip(1)
            .comments(new String[0]).lineMapper(CsvRow::parse).build();
    }

}
